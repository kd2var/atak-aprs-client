package org.takx.aprs.plugin;

import android.content.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import com.atak.plugins.impl.PluginContextProvider;
import com.atakmap.android.chat.ChatManagerMapComponent;
import com.atakmap.android.cot.CotMapComponent;
import com.atakmap.android.ipc.AtakBroadcast;
import com.atakmap.android.maps.*;
import com.kd2var.atak.aprsclient.R;
import gov.tak.api.plugin.*;
import gov.tak.api.ui.*;
import gov.tak.platform.marshal.MarshalManager;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import org.takx.aprs.core.AprsMessage;

public class AtakClient implements IPlugin {
    final Context plugin;
    final IHostUIService host;
    final ToolbarItem toolbar;
    final Handler main=new Handler(Looper.getMainLooper());
    final MapView map=MapView.getMapView();
    final Context context=map.getContext();
    final SharedPreferences prefs=context.getSharedPreferences("kd2var.aprsclient",Context.MODE_PRIVATE);
    final Navigation gps=new Navigation();
    final AprsConnectorHandler connector=new AprsConnectorHandler();
    final Set<String> sentIds=new LinkedHashSet<>();
    ScheduledExecutorService work;
    volatile PluginSession session;
    AprsGeoChatBridge chat;
    StationMap markers;
    MapControls controls;
    static final String BULLETINS="kd2var.aprsclient.bulletins";
    static final int NOTICE=570124;

    String key(MessageService.Entry entry){return entry.sender()+"/"+entry.recipient()+"/"+entry.number()+"/"+entry.time().toEpochMilli();}
    void read(String uid){
        if(!ready||!chat.owns(uid))return;
        String name=uid.substring(ChatRoute.PREFIX.length());
        var contact=com.atakmap.android.contact.Contacts.getInstance().getContactByUuid(uid);
        if(contact!=null&&contact.getUnreadCount()!=0){
            contact.setUnreadCount(0);
            com.atakmap.android.contact.Contacts.getInstance().updateTotalUnreadCount();
        }
        if(name.startsWith(ChatRoute.GROUP)){
            String group=name.substring(ChatRoute.GROUP.length());
            session.readGroups(session.broadcasts().history().stream().filter(e->e.unread()&&group.equals(e.group())).collect(java.util.stream.Collectors.toList()));
        }else session.readPersonal(session.messages().history().stream().filter(e->e.unread()&&name.equals(e.peer().toString())).collect(java.util.stream.Collectors.toList()));
    }
    String visibleChat(){
        if(context instanceof androidx.fragment.app.FragmentActivity activity && activity.hasWindowFocus())
            return visibleChat(activity.getSupportFragmentManager());
        return null;
    }
    String visibleChat(androidx.fragment.app.FragmentManager fm){
        for(var frag:fm.getFragments()){
            if(!frag.isAdded()||!frag.isVisible()||!frag.isResumed())continue;
            if(frag instanceof com.atakmap.android.chat.ConversationFragment conversation)
                return conversation.getTargetUID();
            String nested=visibleChat(frag.getChildFragmentManager());
            if(nested!=null)return nested;
        }
        return null;
    }
    void incoming(AprsNotifications.Alert alert){
        boolean personal=alert.category()==AprsNotifications.Category.PERSONAL;
        if(personal){
            var settings=session.beaconSettings();
            if(settings.callsign().isEmpty()||!settings.content().source().toString().equals(alert.address()))return;
        }
        boolean notify=prefs.getBoolean(alert.category().name(),personal);
        if(alert.category()==AprsNotifications.Category.BULLETIN){
            if(!notify)return;
            var manager=context.getSystemService(android.app.NotificationManager.class);
            manager.createNotificationChannel(new android.app.NotificationChannel(BULLETINS,"APRS bulletins",android.app.NotificationManager.IMPORTANCE_DEFAULT));
            manager.notify(BULLETINS,NOTICE,new android.app.Notification.Builder(context,BULLETINS)
                    .setSmallIcon(android.R.drawable.ic_dialog_info).setContentTitle(alert.address()+" · "+alert.sender())
                    .setContentText(alert.text()).setOnlyAlertOnce(true).setAutoCancel(true).build());
            return;
        }
        String target=personal?alert.sender():ChatRoute.GROUP+alert.address();
        String uid=ChatRoute.PREFIX+target;
        boolean visible=uid.equals(visibleChat());
        chat.receiveAprsMessage(target,personal?alert.text():alert.sender()+" · "+alert.text(),notify,visible);
        if(visible)read(uid);
    }
    void diagnostics(){
        var m=session.monitor();
        m.ax25=prefs.getBoolean("ax25",false);m.kiss=prefs.getBoolean("kiss",false);
        m.tcp=prefs.getBoolean("tcp",false);m.bluetooth=prefs.getBoolean("bt",false);m.agw=prefs.getBoolean("agw",false);
        session.tx.limit(prefs.getInt("positions",200));session.rx.limit(prefs.getInt("positions",200));
    }
    ClientPane ui;
    Pane pane;
    volatile SmartBeaconing smart=SmartBeaconing.DEFAULT;
    volatile MobileBeacon.Mode mode=MobileBeacon.Mode.MANUAL;
    volatile String selected;
    volatile boolean loaded;
    volatile boolean ready;
    long lastRefresh;
    private final MapEventDispatcher.MapEventDispatchListener selection=event->{
        if(event.getItem() instanceof PointMapItem p)selected=p.getUID();
    };
    private final BroadcastReceiver replies=new BroadcastReceiver(){
        public void onReceive(Context ctx,Intent intent){
            if(!ready || !ChatRoute.ACTION.equals(intent.getAction()))return;
            Bundle msg=intent.getBundleExtra(ChatManagerMapComponent.PLUGIN_SEND_MESSAGE_EXTRA);
            if(msg==null)return;
            String uid=ChatRoute.target(msg.getString("conversationId"),msg.getStringArray("destinations")), text=msg.getString("message"), id=msg.getString("messageId");
            if(!chat.owns(uid)||text==null||text.trim().isEmpty())return;
            String sender=msg.getString("senderUid");
            if(sender!=null&&(map.getSelfMarker()==null||!sender.equals(map.getSelfMarker().getUID())))return;
            if(id!=null&&sentIds.contains(id))return;
            if(sentIds.size()>512)sentIds.remove(sentIds.iterator().next());
            try{
                String name=uid.substring(ChatRoute.PREFIX.length());
                if(name.startsWith(ChatRoute.GROUP)){
                    String group=name.substring(ChatRoute.GROUP.length());
                    if(!Boolean.TRUE.equals(session.broadcasts().groups().get(group)))throw new IllegalStateException("Group is not subscribed");
                    session.sendGroup(group,text).whenComplete((v,e)->notice(e==null?v:e.getMessage()));
                }else{
                    var entry=session.queueMessage(ChatRoute.resolve(intent.getAction(),uid,uid),text);
                    if(id!=null)prefs.edit().putString(key(entry),id).apply();
                }
                if(id!=null)sentIds.add(id);
            }
            catch(Exception e){notice(e.getMessage());}
        }
    };
    public AtakClient(IServiceController services){
        plugin=services.getService(PluginContextProvider.class).getPluginContext();
        plugin.setTheme(R.style.ATAKPluginTheme);
        host=services.getService(IHostUIService.class);
        toolbar=new ToolbarItem.Builder(plugin.getString(R.string.app_name),
            MarshalManager.marshal(plugin.getDrawable(R.drawable.plugin_icon),android.graphics.drawable.Drawable.class,
                gov.tak.api.commons.graphics.Bitmap.class)).setIdentifier("com.kd2var.atak.aprsclient")
            .setListener(new ToolbarItemAdapter(){public void onClick(ToolbarItem item){show();}}).build();
    }
    public void onStart(){
        if(loaded)return;
        loaded=true;
        chat=new AprsGeoChatBridge(plugin);
        markers=new StationMap(map,plugin);
        session=new PluginSession(new java.io.File(context.getFilesDir(),"kd2var-aprs-client").toPath(),Clock.systemUTC());
        var current=session;
        var stationMap=markers;
        current.elapsed=SystemClock::elapsedRealtime;
        current.devices=(profile,receiver)->new DeviceKiss(context,profile,prefs.getString(profile.mode().name(),""),
                prefs.getInt("baud",9600),receiver);
        current.notifications.listener=a->main.post(()->PluginSession.packetCallback("APRS notification", ()->{
            if(!loaded||session!=current)return;
            incoming(a);
        }));
        var filter=new AtakBroadcast.DocumentedIntentFilter();
        filter.addAction(ChatRoute.ACTION,"APRS Client GeoChat reply");
        AtakBroadcast.getInstance().registerReceiver(replies,filter);
        CotMapComponent.getInstance().getContactConnectorMgr().addContactHandler(connector);
        map.getMapEventDispatcher().addMapEventListener(MapEvent.ITEM_CLICK,selection);
        host.addToolbarItem(toolbar);
        connector.opened=this::read;
        try{controls=new MapControls(this);}
        catch(RuntimeException failure){android.util.Log.w("APRSClient","Map controls unavailable",failure);}
        current.markerChanged=()->main.post(()->{
            if(ready&&session==current)PluginSession.packetCallback("Position marker",()->markers.update(current,current.snapshots()));
        });
        work=Executors.newScheduledThreadPool(2);
        work.execute(()->{
            try{
                java.nio.file.Files.createDirectories(current.uiFile("settings").getParent());
                current.start();
                if(!loaded||session!=current)return;
                mode=MobileBeacon.Mode.valueOf(prefs.getString("mode","MANUAL"));
                diagnostics();
                double slope=SmartBeaconing.migratedSlope(prefs.contains("slopeMph")?Double.valueOf(prefs.getString("slopeMph","240")):null,
                        prefs.contains("slope")?prefs.getFloat("slope",26):null);
                if(!prefs.contains("slopeMph"))prefs.edit().putString("slopeMph",Double.toString(slope)).apply();
                smart=new SmartBeaconing(prefs.getFloat("slow",5),prefs.getFloat("fast",60),
                    prefs.getInt("slowSec",900),prefs.getInt("fastSec",120),prefs.getFloat("angle",10),
                    slope,prefs.getInt("turn",15));
                ready=true;
                try{stationMap.register();}catch(Exception e){android.util.Log.w("APRSClient","Symbol registration failed",e);}
            }catch(Exception e){notice("APRS startup failed · "+e.getMessage());}
        });
        work.scheduleWithFixedDelay(()->{
            if(!ready||session!=current)return;
            try{
                navigate(false);
                long now=SystemClock.elapsedRealtime();
                boolean full=now-lastRefresh>=2000;
                if(full)lastRefresh=now;
                var stations=full?current.snapshots():null;
                main.post(()->{
                    if(!ready||session!=current)return;
                    try{
                        if(ui!=null)ui.refreshTimes(!full && host.isPaneVisible(pane));
                        if(!full)return;
                        if(controls!=null)controls.refresh();
                        if(current.unreadMessages()>0)read(visibleChat());
                        markers.update(current,stations);
                        if(ui!=null&&host.isPaneVisible(pane))ui.refresh();
                    }catch(RuntimeException e){android.util.Log.w("APRSClient","Refresh failed",e);}
                });
            }catch(RuntimeException e){android.util.Log.w("APRSClient","Navigation unavailable",e);}
        },0,1,TimeUnit.SECONDS);
    }
    void navigate(boolean manual){
        var s=session;
        String previous=gps.provider;
        var fix=gps.read(context);
        // Read mode and profile together with the matching session settings.
        synchronized(s){
            if(!Objects.equals(previous,gps.provider))s.navigate(null,mode,smart,false);
            s.navigate(fix,mode,smart,manual);
        }
    }
    void notice(String text){
        main.post(()->{if(loaded)Toast.makeText(context,text==null?"APRS action unavailable":text,Toast.LENGTH_SHORT).show();});
    }
    void openChat(String call)throws Exception{
        var peer=AprsMessage.stationAddress(call);
        var person=chat.getOrCreateAprsContact(peer.toString());
        session.messages().openConversation(peer);
        openContact(person);
    }
    void openContact(com.atakmap.android.contact.IndividualContact person){
        connector.handleContact(AprsChatConnector.PLUGIN_CONNECTOR.getConnectionType(),person.getUid(),ChatRoute.ACTION);
    }
    void show(){
        if(!ready){notice("Loading APRS history");return;}
        paneUi();
        if(!host.isPaneVisible(pane))host.showPane(pane,null);
        ui.refresh();
    }
    ClientPane paneUi(){
        if(ui==null){
            ui=new ClientPane(this);
            pane=new PaneBuilder(ui.root).setMetaValue(Pane.RELATIVE_LOCATION,Pane.Location.Default)
                .setMetaValue(Pane.PREFERRED_WIDTH_RATIO,0.5D).setMetaValue(Pane.PREFERRED_HEIGHT_RATIO,0.5D).build();
        }
        return ui;
    }
    public void onStop(){
        if(!loaded)return;
        ready=false;loaded=false;
        session.stopAsync();
        work.shutdownNow();
        main.removeCallbacksAndMessages(null);
        AtakBroadcast.getInstance().unregisterReceiver(replies);
        map.getMapEventDispatcher().removeMapEventListener(MapEvent.ITEM_CLICK,selection);
        CotMapComponent.getInstance().getContactConnectorMgr().removeContactHandler(connector);
        if(ui!=null)ui.close();
        if(pane!=null&&host.isPaneVisible(pane))host.closePane(pane);
        host.removeToolbarItem(toolbar);
        if(controls!=null){controls.close();controls=null;}
        context.getSystemService(android.app.NotificationManager.class).cancel(BULLETINS,NOTICE);
        chat.close();markers.removeMissing(Collections.emptyMap());
        ui=null;pane=null;
    }
}
