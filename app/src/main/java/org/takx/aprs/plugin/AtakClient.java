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
            try{session.queueMessage(ChatRoute.resolve(intent.getAction(),uid,uid),text);if(id!=null)sentIds.add(id);}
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
        current.elapsed=SystemClock::elapsedRealtime;
        current.devices=(profile,receiver)->new DeviceKiss(context,profile,prefs.getString(profile.mode().name(),""),
                prefs.getInt("baud",9600),receiver);
        current.notifications.listener=a->main.post(()->PluginSession.packetCallback("APRS notification", ()->{
            if(!loaded||session!=current)return;
            if(a.category()==AprsNotifications.Category.PERSONAL)
                chat.receiveAprsMessage(a.sender(),a.address(),a.text());
            else if(prefs.getBoolean(a.category().name(),true))notice(a.address()+" · "+a.sender()+"  "+a.text());
        }));
        var filter=new AtakBroadcast.DocumentedIntentFilter();
        filter.addAction(ChatRoute.ACTION,"APRS Client GeoChat reply");
        AtakBroadcast.getInstance().registerReceiver(replies,filter);
        CotMapComponent.getInstance().getContactConnectorMgr().addContactHandler(connector);
        map.getMapEventDispatcher().addMapEventListener(MapEvent.ITEM_CLICK,selection);
        host.addToolbarItem(toolbar);
        work=Executors.newSingleThreadScheduledExecutor();
        work.execute(()->{
            try{
                java.nio.file.Files.createDirectories(current.uiFile("settings").getParent());
                current.start();
                if(!loaded||session!=current)return;
                mode=MobileBeacon.Mode.valueOf(prefs.getString("mode","MANUAL"));
                smart=new SmartBeaconing(prefs.getFloat("slow",5),prefs.getFloat("fast",60),
                    prefs.getInt("slowSec",1800),prefs.getInt("fastSec",120),prefs.getFloat("angle",28),
                    prefs.getFloat("slope",26),prefs.getInt("turn",30));
                ready=true;
            }catch(Exception e){notice("APRS startup failed · "+e.getMessage());}
        });
        work.scheduleWithFixedDelay(()->{
            if(!ready||session!=current)return;
            try{
                navigate(false);
                long now=SystemClock.elapsedRealtime();
                if(now-lastRefresh<2000)return;
                lastRefresh=now;
                var stations=current.snapshots();
                main.post(()->{
                    if(!ready||session!=current)return;
                    try{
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
        if(!previous.equals(gps.provider))s.navigate(null,mode,smart,false);
        s.navigate(fix,mode,smart,manual);
    }
    void notice(String text){
        main.post(()->{if(loaded)Toast.makeText(context,text==null?"APRS action unavailable":text,Toast.LENGTH_SHORT).show();});
    }
    void openChat(String call)throws Exception{
        var peer=AprsMessage.stationAddress(call);
        var person=chat.getOrCreateAprsContact(peer.toString());
        session.messages().openConversation(peer);
        session.readPersonal(session.messages().history().stream().filter(e->e.peer().equals(peer)).collect(java.util.stream.Collectors.toList()));
        connector.handleContact(AprsChatConnector.PLUGIN_CONNECTOR.getConnectionType(),person.getUid(),ChatRoute.ACTION);
    }
    void show(){
        if(!ready){notice("Loading APRS history");return;}
        if(ui==null){
            ui=new ClientPane(this);
            pane=new PaneBuilder(ui.root).setMetaValue(Pane.RELATIVE_LOCATION,Pane.Location.Default)
                .setMetaValue(Pane.PREFERRED_WIDTH_RATIO,0.5D).setMetaValue(Pane.PREFERRED_HEIGHT_RATIO,0.5D).build();
        }
        if(!host.isPaneVisible(pane))host.showPane(pane,null);
        ui.refresh();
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
        chat.close();markers.removeMissing(Collections.emptyMap());
        ui=null;pane=null;
    }
}
