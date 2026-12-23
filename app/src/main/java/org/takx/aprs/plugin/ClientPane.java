package org.takx.aprs.plugin;

import android.app.AlertDialog;
import android.app.PendingIntent;
import android.bluetooth.*;
import android.bluetooth.le.*;
import android.content.*;
import android.graphics.Color;
import android.hardware.usb.*;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import com.atakmap.android.maps.PointMapItem;
import com.atakmap.android.menu.MapMenuReceiver;
import com.atakmap.coremap.maps.coords.GeoPoint;
import org.takx.aprs.core.*;
import org.takx.aprs.core.AprsDecoder.Symbol;
import org.takx.aprs.core.PositionBeacon.Coordinates;
import org.takx.aprs.station.StationRepository.Station;

final class ClientPane {
    final AtakClient a;
    final PluginSession s;
    final Context ctx;
    final SharedPreferences prefs;
    final ScrollView root;
    final LinearLayout body,stations;
    final TextView rf,net,beacon,counts;
    final Set<AlertDialog> dialogs=new HashSet<>();
    final DateTimeFormatter date=DateTimeFormatter.ofPattern("MMM d HH:mm:ss").withZone(ZoneId.systemDefault());
    static final String GRAY="com.nw5w.graywolf";
    static final String USB_PERMISSION="com.kd2var.atak.aprsclient.USB_PERMISSION";
    Runnable stopScan=()->{};
    interface Action {void run() throws Exception;}
    void run(Action f){
        if(!a.ready||s!=a.session)return;
        try{f.run();}catch(Exception e){a.notice(e.getMessage());}
    }
    void result(CompletableFuture<String> f){f.whenComplete((v,e)->a.notice(e==null?v:e.getMessage()));}
    String when(Instant i){return i==null?"—":date.format(i);}
    int dp(int n){return Math.round(n*ctx.getResources().getDisplayMetrics().density);}
    LinearLayout column(){
        var box=new LinearLayout(ctx);box.setOrientation(LinearLayout.VERTICAL);box.setPadding(dp(9),dp(5),dp(9),dp(5));return box;
    }
    LinearLayout row(LinearLayout box){var r=new LinearLayout(ctx);r.setGravity(Gravity.CENTER_VERTICAL);box.addView(r);return r;}
    TextView label(LinearLayout box,String text){
        var v=new TextView(ctx);v.setText(text);v.setTextSize(15);v.setPadding(dp(4),dp(5),dp(4),dp(5));v.setTextIsSelectable(true);box.addView(v);return v;
    }
    Button button(LinearLayout box,String name,Action action){
        Button b=new Button(ctx);b.setText(name);b.setAllCaps(false);b.setTextSize(14);
        b.setMinWidth(0);b.setMinimumWidth(0);b.setMinHeight(dp(46));
        b.setOnClickListener(v->run(action));
        if(box.getOrientation()==LinearLayout.HORIZONTAL)box.addView(b,new LinearLayout.LayoutParams(0,-2,1));
        else box.addView(b,new LinearLayout.LayoutParams(-1,-2));
        return b;
    }
    class Form {
        final LinearLayout box=column();
        final String title;
        AlertDialog dialog;
        Form(String title){this.title=title;}
        EditText input(String name,Object initial){
            label(box,name);EditText v=new EditText(ctx);v.setSingleLine(true);v.setText(Objects.toString(initial,""));box.addView(v);return v;
        }
        CheckBox check(String name,boolean initial){
            CheckBox v=new CheckBox(ctx);v.setText(name);v.setChecked(initial);box.addView(v);return v;
        }
        Spinner pick(String label,Object[] choices,Object initial){
            label(box,label);
            Spinner menu=new Spinner(ctx);
            var adapter=new ArrayAdapter<>(ctx,android.R.layout.simple_spinner_dropdown_item,choices);
            menu.setAdapter(adapter);menu.setSelection(Math.max(0,Arrays.asList(choices).indexOf(initial)));box.addView(menu);return menu;
        }
        void show(){show(null,null);}
        void show(String confirm,Action action){
            ScrollView scroll=new ScrollView(ctx);scroll.addView(box);
            var builder=new AlertDialog.Builder(ctx).setTitle(title).setView(scroll).setNegativeButton("Close",null);
            if(confirm!=null)builder.setPositiveButton(confirm,null);
            dialog=builder.create();dialogs.add(dialog);
            dialog.setOnDismissListener(d->dialogs.remove(dialog));
            dialog.show();
            if(action!=null)dialog.getButton(-1).setOnClickListener(v->run(()->{action.run();dialog.dismiss();refresh();}));
        }
    }
    static String val(EditText v){return v.getText().toString().trim();}
    static int number(EditText v){return Integer.parseInt(val(v));}
    static double decimal(EditText v){return Double.parseDouble(val(v));}
    void info(String title,String text){var f=new Form(title);label(f.box,text);f.show();}
    ClientPane(AtakClient owner){
        a=owner;s=a.session;ctx=a.context;prefs=a.prefs;
        root=new ScrollView(ctx);body=column();root.addView(body);
        var title=label(body,"APRS CLIENT");title.setTextSize(20);title.setTextColor(Color.rgb(102,212,244));
        rf=label(body,"");var r=row(body);
        button(r,"Start RF",this::startRf);button(r,"Stop",s::disconnectRf);button(r,"Configure",this::configureRf);
        net=label(body,"");r=row(body);
        button(r,"Start IS",s::connectInternet);button(r,"Stop",s::disconnectInternet);button(r,"Configure",this::internet);
        beacon=label(body,"");r=row(body);
        button(r,"Send Beacon Now",()->a.navigate(true));button(r,"Beacon settings",this::beacons);
        button(body,"Publish Selected Point as APRS Object",this::publishSelected);
        r=row(body);button(r,"Objects",this::objects);button(r,"Messages",this::messages);button(r,"Groups",this::groups);
        r=row(body);button(r,"Bulletins",this::bulletins);button(r,"Packets",this::monitor);button(r,"Settings",this::settings);
        counts=label(body,"");
        stations=column();body.addView(stations);
        refresh();
    }
    List<StationSettings.Row> previous;
    int limit=60;
    void refresh(){
        rf.setText("RF · "+s.transportName()+" · "+s.status());
        net.setText("APRS-IS · "+s.internetStatus());
        beacon.setText(a.mode+" · "+a.gps.status+"\n"+s.beaconState().message());
        var list=s.stationSettings().rows(s.snapshots(),s.currentFix==null?null:s.currentFix.position());
        counts.setText(list.size()+" stations · "+s.unreadMessages()+" unread messages · "+s.unreadBulletins()+" bulletins");
        if(list.equals(previous))return;
        previous=list;stations.removeAllViews();
        int count=0;
        for(var entry:list){
            if(++count>limit){button(stations,"More stations",()->{limit+=60;previous=null;refresh();});break;}
            var st=entry.station();
            var line=row(stations);
            if(st.position()!=null)try{
                var icon=new ImageView(ctx);icon.setImageBitmap(a.markers.bitmap(st.position().symbol()));line.addView(icon,dp(34),dp(34));
            }catch(Exception ignored){}
            button(line,st.address()+(st.stale()?" · stale":"")+" · "+s.receivedVia(st.address())+"\n"+when(st.lastHeard()),()->station(st));
        }
    }
    void station(Station st){
        var f=new Form("APRS Info · "+st.address());var pos=st.position();
        if(pos!=null){
            label(f.box,pos.latitude()+", "+pos.longitude()+"\n"+st.motion()+"\nPosition · "+when(st.lastPositionAt()));
            button(f.box,"Center on map",()->a.map.getMapController().panTo(new GeoPoint(pos.latitude(),pos.longitude()),true));
        }
        button(f.box,"Message via APRS GeoChat",()->a.openChat(st.address().toString()));
        String voice=VoiceFrequency.read(st.comment());
        label(f.box,"Heard "+when(st.lastHeard())+" · "+s.receivedVia(st.address())+"\nFirst "+when(st.firstHeard())+
                "\n"+Objects.toString(st.comment(),"")+(voice.isEmpty()?"":"\nVoice · "+voice+" MHz")+"\nPath · "+st.path());
        if(!st.weather().isEmpty())label(f.box,"Weather · "+st.weather());
        if(st.micE()!=null)label(f.box,"Mic-E · "+st.micE()+" "+st.micETelemetry());
        label(f.box,"History");
        for(var p:st.history())label(f.box,when(p.receivedAt())+"  "+p.information());
        f.show();
    }
    void settings(){
        var f=new Form("Display and notifications");var o=s.stationSettings();
        var sort=f.pick("Sort",StationSettings.Sort.values(),o.sort());
        var units=f.pick("Units",StationSettings.Units.values(),o.units());
        var stale=f.input("Stale after minutes",o.staleMinutes());var retention=f.input("Retain minutes",o.retentionMinutes());
        var hide=f.check("Hide stale map markers",o.hideStaleMap());var show=f.check("Include stale stations in list",o.showStaleList());
        label(f.box,"Personal messages use ATAK GeoChat alerts.");
        var group=f.check("Group alerts",prefs.getBoolean("GROUP",true));var bln=f.check("Bulletin alerts",prefs.getBoolean("BULLETIN",true));
        var retry=f.input("RF retry limit",s.messages().retry().limit());var delay=f.input("Retry seconds",s.messages().retry().seconds());
        f.show("Save",()->{
            var next=new StationSettings(number(stale),number(retention),hide.isChecked(),show.isChecked(),
                    (StationSettings.Sort)sort.getSelectedItem(),(StationSettings.Units)units.getSelectedItem());
            s.messages().configure(new MessageService.Retry(number(retry),number(delay)));
            s.configureStations(next);
            prefs.edit().putBoolean("GROUP",group.isChecked()).putBoolean("BULLETIN",bln.isChecked()).apply();
        });
    }

    void startRf(){
        var mode=s.rfSettings().mode();
        if(mode==RfSettings.Mode.USB){
            var m=ctx.getSystemService(UsbManager.class);
            var device=m.getDeviceList().get(prefs.getString("USB",""));
            if(device==null)throw new IllegalStateException("Select a connected USB device");
            if(!m.hasPermission(device)){
                m.requestPermission(device,PendingIntent.getBroadcast(ctx,42171,
                        new Intent(USB_PERMISSION).setPackage(ctx.getPackageName()),PendingIntent.FLAG_IMMUTABLE));
                a.notice("Allow USB access, then press Start RF again");return;
            }
        }
        s.connectRf();
    }
    void configureRf(){
        var f=new Form("RF transport");var v=s.rfSettings();
        var mode=f.pick("One RF connection",RfSettings.Mode.values(),v.mode());
        var host=f.input("Dire Wolf / TNC host",v.mode()==RfSettings.Mode.AGWPE?s.settings().host():v.host());
        var port=f.input("TCP port · AGWPE 8000, KISS 8001",v.mode()==RfSettings.Mode.AGWPE?s.settings().port():v.port());
        var channel=f.input("KISS radio port (0–15)",v.radioPort());
        button(f.box,"Graywolf · localhost preset",()->{
            mode.setSelection(RfSettings.Mode.KISS_TCP.ordinal());host.setText("127.0.0.1");port.setText("8001");channel.setText("0");
        });
        var launcher=ctx.getPackageManager().getLaunchIntentForPackage(GRAY);
        label(f.box,launcher==null?"Graywolf not installed or hidden by Android":"Graywolf detected · modem state unknown");
        button(f.box,"Open Graywolf",()->{
            if(launcher==null)throw new IllegalStateException("Graywolf launcher unavailable");
            ctx.startActivity(launcher);
        });
        button(f.box,"Graywolf releases",()->ctx.startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse("https://github.com/chrissnell/graywolf/releases"))));
        label(f.box,"Start RF checks the server. Connected means TCP is open. Check Packets for actual traffic.");
        var classic=f.input("Classic SPP device",prefs.getString("BLUETOOTH_KISS",""));
        button(f.box,"Paired Bluetooth radios",()->{
            var pick=new Form("Paired radios");
            for(var device:ctx.getSystemService(BluetoothManager.class).getAdapter().getBondedDevices()){
                String mac=device.getAddress();
                button(pick.box,device.getName()+" · "+mac,()->{classic.setText(mac);mode.setSelection(2);pick.dialog.dismiss();});
            }
            pick.show();
        });
        var ble=f.input("APRS.fi BLE KISS device",prefs.getString("BLE",""));
        button(f.box,"Scan BLE KISS devices",()->scan(ble,mode));
        var usb=f.input("USB device · CDC ACM",prefs.getString("USB",""));
        button(f.box,"Connected USB devices",()->{
            var pick=new Form("Select USB TNC");
            for(var device:ctx.getSystemService(UsbManager.class).getDeviceList().values()){
                button(pick.box,device.getProductName()+" "+device.getDeviceName(),()->{
                    usb.setText(device.getDeviceName());mode.setSelection(4);pick.dialog.dismiss();
                });
            }
            pick.show();
        });
        var baud=f.input("USB baud · 8N1",prefs.getInt("baud",9600));
        f.show("Save stopped",()->{
            var type=(RfSettings.Mode)mode.getSelectedItem();
            int speed=number(baud);
            var profile=new RfSettings(type,val(host),number(port),number(channel),false,false,5,5000);
            var ag=new ConnectionSettings(val(host),number(port),false,false,5);
            s.disconnectRf();s.configureRf(profile,ag,true);
            prefs.edit().putString("BLUETOOTH_KISS",val(classic)).putString("BLE",val(ble)).putString("USB",val(usb)).putInt("baud",speed).apply();
        });
    }
    void scan(EditText field,Spinner mode){
        stopScan.run();
        var scanner=ctx.getSystemService(BluetoothManager.class).getAdapter().getBluetoothLeScanner();
        if(scanner==null)throw new IllegalStateException("Enable Bluetooth and authorize ATAK nearby devices");
        var picker=new Form("BLE KISS · 12 s scan");var found=new HashSet<String>();
        ScanCallback cb=new ScanCallback(){
            public void onScanResult(int type,ScanResult result){
                var dev=result.getDevice();
                if(!found.add(dev.getAddress())||!picker.dialog.isShowing())return;
                String name;
                try { name=dev.getName(); }
                catch(SecurityException denied){picker.dialog.dismiss();a.notice("Bluetooth permission denied");return;}
                button(picker.box,name+" "+dev.getAddress(),()->{
                    field.setText(dev.getAddress());mode.setSelection(3);picker.dialog.dismiss();
                });
            }
            public void onScanFailed(int code){a.notice("BLE scan failed · "+code);}
        };
        picker.show();
        Runnable stop=()->{try{scanner.stopScan(cb);}catch(RuntimeException ignored){}};
        stopScan=stop;picker.dialog.setOnDismissListener(d->{dialogs.remove(picker.dialog);stop.run();});
        scanner.startScan(List.of(new ScanFilter.Builder().setServiceUuid(ParcelUuid.fromString("00000001-ba2a-46c9-ae49-01b0961f68bb")).build()),
                new ScanSettings.Builder().build(),cb);
        a.main.postDelayed(stop,12000);
    }
    void internet(){
        var f=new Form("APRS-IS");var o=s.internetSettings();
        var host=f.input("Server",o.host());var port=f.input("Port",o.port());
        var range=f.input("Radius · km",o.radiusKm());
        var lat=f.input("Optional filter latitude",o.fallback()==null?"":o.fallback().latitude());
        var lon=f.input("Optional filter longitude",o.fallback()==null?"":o.fallback().longitude());
        var tx=f.check("Allow verified beacon and object publication",o.transmit());
        var code=f.input("Passcode · private storage",o.passcode());code.setTransformationMethod(android.text.method.PasswordTransformationMethod.getInstance());
        label(f.box,"Receive only by default. Messages, ACKs, groups and bulletins use RF only.");
        f.show("Save stopped",()->{
            var v=new AprsIsSettings(true,false,tx.isChecked(),val(host),number(port),val(code),decimal(range),
                    val(lat).isEmpty()&&val(lon).isEmpty()?null:new Coordinates(decimal(lat),decimal(lon)));
            s.disconnectInternet();s.configureInternet(v);
        });
    }
    Symbol symbol(String value){
        if(value.length()!=2)throw new IllegalArgumentException("Use table or overlay plus symbol");
        char t=value.charAt(0),code=value.charAt(1);
        return new Symbol(t=='/'?'/':'\\',code,t=='/'||t=='\\'?null:t,t);
    }
    String code(Symbol symbol){return ""+symbol.wireTable()+symbol.code();}
    void symbols(Form f,EditText field){
        button(f.box,"Select APRS symbol",()->{
            var chooser=new Form("Primary and alternate tables");
            for(char table:new char[]{'/','\\'}){
                label(chooser.box,table=='/'?"Primary /":"Alternate \\");
                var grid=new GridLayout(ctx);grid.setColumnCount(6);chooser.box.addView(grid);
                for(char key='!';key<='~';key++){
                    String text=""+table+key;
                    var tile=new ImageButton(ctx);tile.setContentDescription(text);
                    tile.setImageBitmap(a.markers.bitmap(symbol(text)));
                    tile.setOnClickListener(v->{field.setText(text);chooser.dialog.dismiss();});
                    grid.addView(tile,new ViewGroup.LayoutParams(dp(42),dp(42)));
                }
            }
            chooser.show();
        });
    }
    void beacons(){
        var f=new Form("APRS beacon and identity");var b=s.beaconSettings();var profile=a.smart;
        var call=f.input("Independent APRS callsign",b.callsign());var ssid=f.input("SSID 0–15",b.ssid());
        var dest=f.input("Destination",b.destination());var path=f.input("Digipeater path",b.path());
        var sym=f.input("Table or overlay + symbol",code(b.symbol()));symbols(f,sym);
        var mhz=f.input("Monitored voice MHz · optional",prefs.getString("voice",""));
        var comment=f.input("Comment · 43 characters including frequency",prefs.getString("comment",b.comment()));
        var mode=f.pick("Beacon mode",MobileBeacon.Mode.values(),a.mode);
        var fixed=f.input("Fixed interval · seconds",b.intervalSeconds());
        label(f.box,"SmartBeaconing");
        var slow=f.input("Slow mph",profile.slow());var fast=f.input("Fast mph",profile.fast());
        var slowSec=f.input("Slow interval · seconds",profile.slowSeconds());var fastSec=f.input("Fast interval · seconds",profile.fastSeconds());
        var angle=f.input("Minimum turn · degrees",profile.minTurn());var slope=f.input("Turn slope ×10",profile.slope());
        var turn=f.input("Minimum turn time · seconds",profile.minTurnSeconds());
        f.show("Save",()->{
            var settings=new SmartBeaconing(decimal(slow),decimal(fast),number(slowSec),number(fastSec),decimal(angle),decimal(slope),number(turn));
            var nextMode=(MobileBeacon.Mode)mode.getSelectedItem();
            var picked=symbol(sym.getText().toString());
            String original=comment.getText().toString();
            var next=new BeaconSettings(val(call),number(ssid),nextMode!=MobileBeacon.Mode.MANUAL,number(fixed),
                    picked.table(),picked.code(),picked.overlay(),VoiceFrequency.encode(val(mhz),original),val(dest),val(path));
            if(!next.callsign().equals(b.callsign())||next.ssid()!=b.ssid()){
                s.disconnectRf();s.disconnectInternet();
            }
            s.configureBeacon(next);a.smart=settings;a.mode=nextMode;
            prefs.edit().putString("mode",nextMode.name()).putString("voice",val(mhz)).putString("comment",original)
                .putFloat("slow",(float)settings.slow()).putFloat("fast",(float)settings.fast())
                .putInt("slowSec",settings.slowSeconds()).putInt("fastSec",settings.fastSeconds())
                .putFloat("angle",(float)settings.minTurn()).putFloat("slope",(float)settings.slope())
                .putInt("turn",settings.minTurnSeconds()).apply();
        });
    }
    void messages(){
        var f=new Form("APRS GeoChat and delivery");
        var peer=f.input("APRS callsign with SSID","");
        button(f.box,"Open APRS GeoChat",()->a.openChat(val(peer)));
        button(f.box,"Services and ANSRVR",this::services);
        for(var address:s.messages().conversations())button(f.box,"Chat · "+address,()->a.openChat(address.toString()));
        var history=s.messages().history();
        for(int i=history.size()-1;i>=0;i--){
            var e=history.get(i);if(!e.outgoing())continue;
            label(f.box,when(e.time())+" · "+ChatRoute.delivery(e)+"\nAttempts "+e.attempts());
            if(e.canCancel())button(f.box,"Cancel retries",()->{s.messages().cancel(e);f.dialog.dismiss();messages();});
            if(e.canRetry())button(f.box,"Retry over RF",()->{s.retryMessage(e);f.dialog.dismiss();});
        }
        f.show();
    }
    void services(){
        var catalog=new Form("APRS services · RF only");
        for(var service:ServiceCatalog.SERVICES)button(catalog.box,service.toString(),()->{
            var f=new Form(service.toString());label(f.box,service.help());
            var cmd=f.input("Command or message","");
            for(String example:service.examples())button(f.box,example,()->cmd.setText(example));
            button(f.box,"Open replies in GeoChat",()->a.openChat(service.destination()));
            f.show("Send over RF",()->s.queueMessage(AprsMessage.stationAddress(service.destination()),val(cmd)));
        });
        catalog.show();
    }
    void groups(){
        var f=new Form("APRS groups · RF only");
        var name=f.input("New group","");
        button(f.box,"Add group",()->{result(s.groupSettings(null,val(name),true));f.dialog.dismiss();});
        for(var e:s.broadcasts().groups().entrySet()){
            String group=e.getKey();
            button(f.box,group+(e.getValue()?"":" · muted"),()->{
                var g=new Form(group+" · RF group");
                var history=s.broadcasts().history().stream().filter(m->group.equals(m.group())).collect(java.util.stream.Collectors.toList());
                for(var m:history)label(g.box,when(m.time())+" · "+m.sender()+"\n"+m.text());
                var body=g.input("Group message","");
                button(g.box,"Send over RF",()->{result(s.sendGroup(group,val(body)));g.dialog.dismiss();});
                button(g.box,e.getValue()?"Mute group":"Subscribe",()->{result(s.groupSettings(group,group,!e.getValue()));g.dialog.dismiss();f.dialog.dismiss();});
                button(g.box,"Delete group",()->{result(s.groupSettings(group,null,false));g.dialog.dismiss();f.dialog.dismiss();});
                g.show();s.readGroups(history);
            });
        }
        button(f.box,"ANSRVR and services",this::services);
        f.show();
    }
    void bulletins(){
        var f=new Form("APRS bulletins");var snap=s.broadcasts();
        var days=f.input("Retention · days",snap.retention());var groups=f.input("Named groups",String.join(",",snap.bulletinGroups()));
        button(f.box,"Save bulletin preferences",()->result(s.bulletinSettings(number(days),val(groups))));
        button(f.box,"Compose bulletin",()->editBulletin(null,null));
        for(var e:snap.outgoing().entrySet()){
            String id=e.getKey();var out=e.getValue();
            button(f.box,out.bulletin().addressee()+" · "+out.bulletin().text()+(s.activeBulletins().contains(id)?" · repeating":""),()->{
                var actions=new Form(out.bulletin().addressee());
                label(actions.box,out.status()+" · "+out.minutes()+" min");
                button(actions.box,"Edit",()->editBulletin(id,out));
                for(var act:PluginSession.BulletinAction.values())button(actions.box,act+" · RF",()->{
                    result(s.manageBulletin(id,act));actions.dialog.dismiss();f.dialog.dismiss();
                });
                actions.show();
            });
        }
        for(var entry:snap.received()){
            label(f.box,when(entry.recent())+" · "+entry.key().sender()+" · "+entry.bulletin().addressee()+"\n"+entry.bulletin().text());
            button(f.box,"Remove received bulletin",()->result(s.deleteBulletins(Set.of(entry.key()))));
        }
        f.show();s.readBulletins(snap.received());
    }
    void editBulletin(String key,BroadcastStore.Outgoing out){
        var f=new Form("Save bulletin");var v=out==null?null:out.bulletin();
        var kind=f.pick("Kind",AprsBroadcast.Kind.values(),v==null?AprsBroadcast.Kind.GENERAL:v.kind());
        var id=f.input("ID · digit or announcement letter",v==null?"0":v.id());
        var group=f.input("Group for named bulletins",v==null?"":v.group());
        var text=f.input("Text",v==null?"":v.text());
        var rate=f.input("Repeat interval · minutes",out==null?20:out.minutes());
        f.show("Save",()->result(s.saveBulletin(key,new AprsBroadcast.Bulletin((AprsBroadcast.Kind)kind.getSelectedItem(),
            val(id),val(group),val(text)),number(rate),false)));
    }
    void publishSelected(){
        var item=MapMenuReceiver.getCurrentItem();
        if(item==null&&a.selected!=null)item=a.map.getMapItem(a.selected);
        if(!(item instanceof PointMapItem p)||p.getPoint()==null||item.getUID().startsWith("kd2var.aprsclient."))
            throw new IllegalArgumentException("Select an ordinary ATAK point first");
        var pos=p.getPoint();
        objectEditor(null,p.getTitle(),new Coordinates(pos.getLatitude(),pos.getLongitude()));
    }
    void objects(){
        var f=new Form("APRS objects and items");
        button(f.box,"Publish Selected Point as APRS Object",this::publishSelected);
        button(f.box,"New object from coordinates",()->objectEditor(null,"",null));
        var o=s.objectSettings();var auto=f.check("Allow scheduled publications",o.automatic());
        var interval=f.input("Default repeat · minutes",o.intervalMinutes());var hide=f.check("Hide published on map",o.hideLocal());
        button(f.box,"Save object settings",()->s.configureObjects(new ObjectSettings(auto.isChecked(),number(interval),hide.isChecked())));
        label(f.box,"Published by current APRS identity");
        for(var pub:s.publishedObjects())button(f.box,pub.toString(),()->{
            var edit=new Form(pub.packet().name());
            label(edit.box,"Submitted "+when(pub.submittedAt())+" · Next "+when(s.nextObjectTransmission(pub)));
            if(pub.active()){
                button(edit.box,"Edit and publish",()->objectEditor(pub,pub.packet().name(),pub.packet().position()));
                button(edit.box,"Publish now",()->confirmObject(pub.packet(),PluginSession.ObjectAction.TRANSMIT));
                var minutes=edit.input("Repeat minutes",pub.intervalMinutes()==null?o.intervalMinutes():pub.intervalMinutes());
                var enabled=edit.check("Repeat this object",pub.automatic());
                button(edit.box,"Save schedule",()->{s.setObjectInterval(pub,number(minutes));s.setObjectAutomatic(pub,enabled.isChecked());edit.dialog.dismiss();});
                button(edit.box,"Kill object",()->confirmObject(pub.packet(),PluginSession.ObjectAction.KILL));
            }else{
                button(edit.box,"Resend kill",()->confirmObject(pub.packet(),PluginSession.ObjectAction.KILL));
                button(edit.box,"Delete local record",()->{s.deletePublication(pub);edit.dialog.dismiss();});
            }
            edit.show();
        });
        label(f.box,"Received objects and items");
        for(var entity:s.entities())button(f.box,entity.key().kind()+" · "+entity.key().name()+" · "+entity.source()+
                (entity.alive()?s.staleEntity(entity)?" · stale":"":" · killed"),()->{
            var view=new Form("APRS Info · "+entity.key().name());
            label(view.box,when(entity.packet().receivedAt())+"\n"+entity.packet().information());
            var p=entity.report().position();
            if(p!=null)button(view.box,"Center on map",()->a.map.getMapController().panTo(new GeoPoint(p.latitude(),p.longitude()),true));
            view.show();
        });
        f.show();
    }
    void objectEditor(PublishedObjects.Publication pub,String title,Coordinates pos){
        var f=new Form("APRS object");
        var name=f.input("Object name · 1–9 characters",title);name.setEnabled(pub==null);
        var lat=f.input("Latitude",pos==null?"":pos.latitude());var lon=f.input("Longitude",pos==null?"":pos.longitude());
        var sym=f.input("APRS symbol",pub==null?"/>":code(pub.packet().route().symbol()));symbols(f,sym);
        var text=f.input("Comment",pub==null?"":pub.packet().route().comment());
        f.show("Review",()->confirmObject(s.objectPacket(val(name),new Coordinates(decimal(lat),decimal(lon)),symbol(sym.getText().toString()),val(text)),
                pub==null?PluginSession.ObjectAction.CREATE:PluginSession.ObjectAction.UPDATE));
    }
    void confirmObject(ObjectPacket packet,PluginSession.ObjectAction action){
        var f=new Form(action+" · "+packet.name());
        label(f.box,packet.route().source()+" · "+packet.position()+"\n"+code(packet.route().symbol())+" "+packet.route().comment()+
                "\nRF · "+s.status()+"\nAPRS-IS · "+s.internetStatus()+"\nOnly active publication links will be used.");
        f.show("Confirm "+action,()->result(s.submitObject(packet,action)));
    }
    void monitor(){
        var f=new Form("Raw APRS packets");
        var filter=f.input("Filter · address, text or protocol","");
        var paused=f.check("Pause",false);button(f.box,"Clear monitor",s.monitor()::clear);var text=label(f.box,"");
        f.show();
        a.main.post(new Runnable(){
            long revision=-1;String old="";
            public void run(){
                if(!a.ready||!f.dialog.isShowing())return;
                var m=s.monitor();String query=val(filter);
                if(!paused.isChecked()&&(revision!=m.revision()||!old.equals(query))){
                    revision=m.revision();old=query;
                    var entries=m.snapshot();StringBuilder output=new StringBuilder();
                    for(int i=entries.size()-1;i>=0&&output.length()<50000;i--){
                        var packet=entries.get(i);
                        if(!query.isEmpty()&&!m.matchesObserved(packet,query)&&!m.protocol(packet).contains(query))continue;
                        output.append(when(packet.receivedAt())).append(" · ").append(m.direction(packet)).append(" · ")
                            .append(m.protocol(packet)).append("\n").append(PacketMonitor.raw(packet)).append("\n").append(m.details(packet)).append("\n\n");
                    }
                    text.setText(output.toString());
                }
                a.main.postDelayed(this,1000);
            }
        });
    }
    void close(){stopScan.run();for(var d:new ArrayList<>(dialogs))d.dismiss();dialogs.clear();}
}
