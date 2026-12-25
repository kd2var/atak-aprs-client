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
    final LinearLayout root;
    final ViewFlipper pages;
    Button controlsTab,stationsTab;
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
        root=new LinearLayout(ctx);root.setOrientation(LinearLayout.VERTICAL);
        var tabs=row(root);
        controlsTab=button(tabs,"Controls",()->page(0));
        stationsTab=button(tabs,"Stations",()->page(1));
        pages=new ViewFlipper(ctx);root.addView(pages,new LinearLayout.LayoutParams(-1,0,1));
        body=column();stations=column();
        for(var box:new LinearLayout[]{body,stations}){
            var scroll=new ScrollView(ctx);scroll.addView(box);pages.addView(scroll);
        }
        controlsTab.setEnabled(false);
        rf=label(body,"");var r=row(body);
        button(r,"Start RF",this::startRf);button(r,"Stop RF",()->confirm("Stop RF?","Are you sure you want to disconnect APRS RF?","Stop RF",s::disconnectRf));button(r,"Configure",this::configureRf);
        net=label(body,"");r=row(body);
        button(r,"Start IS",s::connectInternet);button(r,"Stop",s::disconnectInternet);button(r,"Configure",this::internet);
        beacon=label(body,"");r=row(body);
        button(r,"Send Beacon Now",()->a.navigate(true));button(r,"Beacon settings",this::beacons);
        r=row(body);button(r,"TX history",()->history(s.tx,"Submitted"));button(r,"RX history",()->history(s.rx,"Received"));
        r=row(body);button(r,"My Published Objects",this::objects);button(r,"Received objects",this::received);
        r=row(body);button(r,"Messages",this::messages);button(r,"Groups",this::groups);
        r=row(body);button(r,"Bulletins",this::bulletins);button(r,"Packets",this::monitor);button(r,"Settings",this::settings);
        counts=label(body,"");

        refresh();
    }
    void page(int index){
        pages.setDisplayedChild(index);
        controlsTab.setEnabled(index!=0);stationsTab.setEnabled(index!=1);
        refresh();
    }
    void confirm(String title,String message,String action,Action work){
        var d=new AlertDialog.Builder(ctx).setTitle(title).setMessage(message).setNegativeButton("Cancel",null)
                .setPositiveButton(action,(dialog,id)->run(()->{work.run();refresh();})).create();
        track(d);d.getButton(-2).requestFocus();
    }
    void track(AlertDialog d){
        dialogs.add(d);d.setOnDismissListener(v->{dialogs.remove(d);stationDialogs.remove(d);});d.show();
    }
    void history(BeaconLog log,String heading){
        var f=new Form(heading+" position beacons");
        label(f.box,"Total "+log.count()+" · clearing history preserves counts and stations");
        button(f.box,"Clear history",()->confirm("Clear "+heading.toLowerCase(Locale.ROOT)+" history?",
                "Only this beacon history will be removed.","Clear",()->{log.delete(null);a.work.execute(s::persist);f.dialog.dismiss();}));
        label(f.box,"Tap a packet to remove it");
        for(var row:log.snapshot()){
            var line=label(f.box,when(row.time())+" · "+row.via()+" · "+row.reason()+"\n"+row.packet());
            line.setOnClickListener(v->confirm("Delete beacon entry?",row.packet(),"Delete",()->{
                log.delete(row);a.work.execute(s::persist);line.setVisibility(View.GONE);
            }));
        }
        f.show();
    }
    final List<Button> stationButtons=new ArrayList<>();
    final Map<AlertDialog,Runnable> stationDialogs=new HashMap<>();
    int limit=60;
    private List<Station> lastStations;
    private StationSettings lastSettings;
    private Coordinates lastPosition;
    private List<StationSettings.Row> rows;
    private List<StationSettings.Row> stationRows(StationSettings settings){
        var stations=s.snapshots();
        var position=s.livePosition();
        if(stations!=lastStations || settings!=lastSettings || !Objects.equals(position,lastPosition)){
            rows=settings.rows(stations,position);
            lastStations=stations;
            lastSettings=settings;
            lastPosition=position;
        }
        return rows;
    }
    void refresh(){
        rf.setText("RF · "+s.transportName()+" · "+s.status());
        net.setText("APRS-IS · "+s.internetStatus());
        var tx=s.tx.latest();var rx=s.rx.latest();
        beacon.setText(a.mode+" · "+a.gps.status+"\n"+s.beaconState().message()+
                "\nTX "+s.tx.count()+" · "+(tx==null?"—":when(tx.time())+" · "+tx.reason()+" · RF unconfirmed")+
                "\nRX "+s.rx.count()+" · "+(rx==null?"—":when(rx.time())+" · "+rx.call())+
                (prefs.getBoolean("triggers",false)?"\n"+s.beaconDiagnostic:""));
        var settings=s.stationSettings();
        var list=stationRows(settings);
        counts.setText(list.size()+" stations · "+s.unreadMessages()+" unread messages · "+s.unreadBulletins()+" bulletins");
        stationsTab.setText("Stations ("+list.size()+")");
        if(pages.getDisplayedChild()==1)refreshRows(list,settings.units());
    }
    void refreshTimes(boolean visible){
        if(visible && pages.getDisplayedChild()==1){
            var settings=s.stationSettings();
            refreshRows(stationRows(settings),settings.units());
        }
        for(var update:stationDialogs.values())update.run();
    }
    void refreshRows(List<StationSettings.Row> list,StationSettings.Units units){
        int size=Math.min(limit,list.size());
        if(size!=stationButtons.size() || stations.getChildCount()!=size+(list.size()>limit?1:0)){
            stations.removeAllViews();
            stationButtons.clear();
            for(int i=0;i<size;i++){
                var line=row(stations);
                var icon=new ImageView(ctx);
                line.addView(icon,dp(34),dp(34));
                var b=button(line,"",()->station((Station)line.getTag()));
                b.setMaxLines(2);
                b.setEllipsize(android.text.TextUtils.TruncateAt.END);
                stationButtons.add(b);
            }
            if(list.size()>limit)button(stations,"More stations",()->{limit+=60;refresh();});
        }
        var now=s.now();
        for(int i=0;i<size;i++){
            var entry=list.get(i);
            var st=entry.station();
            var b=stationButtons.get(i);
            var line=(LinearLayout)b.getParent();
            line.setTag(st);
            var icon=(ImageView)line.getChildAt(0);
            var symbol=st.position()==null?null:st.position().symbol();
            if(!Objects.equals(symbol,icon.getTag())){
                try{icon.setImageBitmap(symbol==null?null:a.markers.bitmap(symbol));icon.setTag(symbol);}
                catch(Exception ignored){icon.setImageDrawable(null);}
            }
            icon.setVisibility(symbol==null?View.GONE:View.VISIBLE);
            String via=s.receivedVia(st.address());
            String title=st.address()+(st.stale()?" · stale":"")+" · "+via+"\n"+StationText.summary(entry,via,now,units);
            if(!title.contentEquals(b.getText()))b.setText(title);
        }
    }
    void station(Station st){
        var dialog=new AlertDialog.Builder(ctx).setTitle("APRS · "+st.address()).setNegativeButton("Close",null);
        if(st.position()!=null){
            try{dialog.setIcon(new android.graphics.drawable.BitmapDrawable(ctx.getResources(),a.markers.bitmap(st.position().symbol())));}
            catch(Exception ignored){}
            dialog.setNeutralButton("Center",(d,i)->{
                var current=s.findStation(st.address());
                var pos=current==null?st.position():current.position();
                if(pos!=null)a.map.getMapController().panTo(new GeoPoint(pos.latitude(),pos.longitude()),true);
            });
        }
        dialog.setMessage(stationMessage(st,stationSummary(st))).setPositiveButton("GeoChat",(d,i)->{
            d.dismiss();a.main.post(()->run(()->a.openChat(st.address().toString())));
        });
        var view=dialog.create();
        track(view);
        stationDialogs.put(view,new Runnable(){
            Station previous=st;
            String summary;
            public void run(){
                var current=s.findStation(st.address());
                if(current==null)current=previous;
                String next=stationSummary(current);
                if(next.equals(summary) && current.equals(previous))return;
                view.setMessage(stationMessage(current,next));
                previous=current;
                summary=next;
            }
        });
    }
    String stationSummary(Station st){
        var settings=s.stationSettings();
        var entry=new StationSettings.Row(st,settings.distance(s.livePosition(),st));
        return StationText.summary(entry,s.receivedVia(st.address()),s.now(),settings.units());
    }
    String stationMessage(Station st,String summary){
        var settings=s.stationSettings();
        String via=s.receivedVia(st.address());
        var text=new StringBuilder();
        var pos=st.position();
        if(pos!=null){
            text.append(String.format(Locale.ROOT,"%.5f, %.5f   %s%n",pos.latitude(),pos.longitude(),code(pos.symbol())));
            var m=st.motion();
            if(m.speedKnots()!=null)text.append("Speed  ").append(s.stationSettings().units().formatSpeed(m.speedKnots())).append('\n');
            if(m.courseDegrees()!=null)text.append("Course  ").append(m.courseDegrees()).append("°\n");
            if(m.altitudeMetres()!=null)text.append("Altitude  ").append(Math.round(m.altitudeMetres())).append(" m\n");
        }
        String voice=VoiceFrequency.read(st.comment());
        if(st.comment()!=null&&!st.comment().isEmpty())text.append(st.comment()).append('\n');
        if(!voice.isEmpty())text.append("Voice  ").append(voice).append(" MHz\n");
        text.append('\n').append(summary)
                .append('\n').append(StationText.exact(st.lastHeard())).append(" · ").append(via)
                .append("\nFirst  ").append(when(st.firstHeard()));
        if(!st.path().isEmpty())text.append("\nPath  ").append(st.path().stream().map(p->p.address()+(p.repeated()?"*":"")).collect(java.util.stream.Collectors.joining(",")));
        text.append(StationText.weather(st,settings.units()));
        if(st.micE()!=null){
            text.append("\nMic-E  ").append(st.micE().message().name().replace('_',' '));
            if(!st.micETelemetry().isEmpty())text.append("\nTelemetry  ").append(st.micETelemetry().stream().map(Object::toString).collect(java.util.stream.Collectors.joining(", ")));
        }
        if(!st.track().isEmpty())text.append("\n\nPositions");
        for(var pt:st.track())text.append(String.format(Locale.ROOT,"%n%s  %.5f, %.5f",when(pt.receivedAt()),pt.position().latitude(),pt.position().longitude()));
        if(!st.history().isEmpty())text.append("\n\nPacket history");
        for(var p:st.history())text.append('\n').append(when(p.receivedAt())).append("  ").append(PacketMonitor.displayText(p.information()));
        return text.toString();
    }
    void settings(){
        var f=new Form("Display and notifications");var o=s.stationSettings();
        var sort=f.pick("Sort",StationSettings.Sort.values(),o.sort());
        var units=f.pick("Units",StationSettings.Units.values(),o.units());
        var stale=f.input("Stale after minutes",o.staleMinutes());var retention=f.input("Retain minutes",o.retentionMinutes());
        var hide=f.check("Hide stale map markers",o.hideStaleMap());var show=f.check("Include stale stations in list",o.showStaleList());
        var positions=f.input("Beacon entries per direction · 1–2000",prefs.getInt("positions",200));
        var personal=f.check("Personal GeoChat alerts",prefs.getBoolean("PERSONAL",true));
        var group=f.check("Group alerts",prefs.getBoolean("GROUP",false));var bln=f.check("Bulletin alerts",prefs.getBoolean("BULLETIN",false));
        label(f.box,"Diagnostics · packet details");
        String[] keys={"ax25","kiss","bt","tcp","agw","triggers"};
        String[] labels={"AX.25 hex","Raw KISS","Bluetooth KISS","TCP KISS","AGWPE","Beacon decisions"};
        var flags=new ArrayList<CheckBox>();
        for(int i=0;i<keys.length;i++)flags.add(f.check(labels[i],prefs.getBoolean(keys[i],false)));
        var retry=f.input("RF retry limit",s.messages().retry().limit());var delay=f.input("Retry seconds",s.messages().retry().seconds());
        f.show("Save",()->{
            var next=new StationSettings(number(stale),number(retention),hide.isChecked(),show.isChecked(),
                    (StationSettings.Sort)sort.getSelectedItem(),(StationSettings.Units)units.getSelectedItem());
            int keep=number(positions);
            if(keep<1||keep>2000)throw new IllegalArgumentException("Keep 1–2000 entries");
            s.messages().configure(new MessageService.Retry(number(retry),number(delay)));
            s.configureStations(next);
            var edit=prefs.edit().putInt("positions",keep).putBoolean("PERSONAL",personal.isChecked());
            for(int i=0;i<keys.length;i++)edit.putBoolean(keys[i],flags.get(i).isChecked());
            edit.putBoolean("GROUP",group.isChecked()).putBoolean("BULLETIN",bln.isChecked()).apply();a.diagnostics();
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
            s.configureRf(profile,ag,false);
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
                String name,address;
                try {
                    address=dev.getAddress();
                    if(!found.add(address)||!picker.dialog.isShowing())return;
                    name=dev.getName();
                }
                catch(SecurityException denied){picker.dialog.dismiss();a.notice("Bluetooth permission denied");return;}
                button(picker.box,name+" "+address,()->{
                    field.setText(address);mode.setSelection(3);picker.dialog.dismiss();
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
        var fixed=f.input("Fixed interval · minutes",b.intervalSeconds()/60d);
        label(f.box,"SmartBeaconing");
        var slow=f.input("Slow mph",profile.slow());var fast=f.input("Fast mph",profile.fast());
        var slowSec=f.input("Slow interval · minutes",profile.slowSeconds()/60d);var fastSec=f.input("Fast interval · minutes",profile.fastSeconds()/60d);
        var angle=f.input("Minimum turn · degrees",profile.minTurn());var slope=f.input("Turn slope · degree-mph",profile.slope());
        var turn=f.input("Minimum turn time · seconds",profile.minTurnSeconds());
        button(f.box,"Reset SmartBeaconing defaults",()->{
            slow.setText("5");fast.setText("60");slowSec.setText("15");fastSec.setText("2");
            turn.setText("15");angle.setText("10");slope.setText("240");
        });
        f.show("Save",()->{
            var settings=new SmartBeaconing(decimal(slow),decimal(fast),SmartBeaconing.seconds(decimal(slowSec)),SmartBeaconing.seconds(decimal(fastSec)),decimal(angle),decimal(slope),number(turn));
            var nextMode=(MobileBeacon.Mode)mode.getSelectedItem();
            var picked=symbol(sym.getText().toString());
            String original=comment.getText().toString();
            var next=new BeaconSettings(val(call),number(ssid),nextMode!=MobileBeacon.Mode.MANUAL,SmartBeaconing.seconds(decimal(fixed)),
                    picked.table(),picked.code(),picked.overlay(),VoiceFrequency.encode(val(mhz),original),val(dest),val(path));
            if(!next.callsign().equals(b.callsign())||next.ssid()!=b.ssid()){
                s.disconnectRf();s.disconnectInternet();
            }
            synchronized(s){s.configureBeacon(next);a.smart=settings;a.mode=nextMode;}
            prefs.edit().putString("mode",nextMode.name()).putString("voice",val(mhz)).putString("comment",original)
                .putFloat("slow",(float)settings.slow()).putFloat("fast",(float)settings.fast())
                .putInt("slowSec",settings.slowSeconds()).putInt("fastSec",settings.fastSeconds())
                .putFloat("angle",(float)settings.minTurn()).putString("slopeMph",Double.toString(settings.slope()))
                .putInt("turn",settings.minTurnSeconds()).apply();
        });
    }
    void messages(){
        var f=new Form("APRS GeoChat and delivery");
        var peer=f.input("APRS callsign with SSID","");
        button(f.box,"Open APRS GeoChat",()->{f.dialog.dismiss();a.openChat(val(peer));});
        button(f.box,"Services and ANSRVR",this::services);
        label(f.box,"APRS ACK confirms protocol delivery only. Deletions here affect the plugin copy only.");
        for(var address:s.messages().conversations()){
            var line=row(f.box);
            button(line,"Chat · "+address,()->{f.dialog.dismiss();a.openChat(address.toString());});
            button(line,"Delete local",()->confirm("Delete APRS history with "+address+"?",
                    "GeoChat keeps its separate copy. Pending retries will stop.","Delete",()->{
                for(var entry:s.messages().history())if(address.equals(entry.peer()))prefs.edit().remove(a.key(entry)).apply();
                s.messages().deleteConversation(address);f.dialog.dismiss();
            }));
        }
        var history=s.messages().history();
        for(int i=history.size()-1;i>=0;i--){
            var e=history.get(i);
            String id=prefs.getString(a.key(e),"");
            var line=label(f.box,when(e.time())+" · "+ChatRoute.delivery(e)+(e.number()==null?"":" · #"+e.number())+
                    (e.outgoing()?"\nAttempts "+e.attempts():"")+(id.isEmpty()?"":" · GeoChat "+id));
            line.setOnClickListener(v->confirm("Delete plugin copy?",e.text(),"Delete",()->{
                s.messages().delete(e);prefs.edit().remove(a.key(e)).apply();f.dialog.dismiss();
            }));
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
            long unread=s.broadcasts().history().stream().filter(m->m.unread()&&group.equals(m.group())).count();
            button(f.box,group+(unread>0?" ("+unread+")":"")+(e.getValue()?"":" · muted"),()->{
                var g=new Form(group+" · RF group");
                var history=s.broadcasts().history().stream().filter(m->group.equals(m.group())).collect(java.util.stream.Collectors.toList());
                if(e.getValue())button(g.box,"Open group GeoChat",()->{
                    g.dialog.dismiss();f.dialog.dismiss();
                    a.openContact(a.chat.getOrCreateAprsContact(ChatRoute.GROUP+group));
                });
                button(g.box,"Clear local history",()->confirm("Clear "+group+" history?","GeoChat keeps its separate copy.","Clear",()->{
                    result(s.clearGroup(group));g.dialog.dismiss();
                }));
                for(var m:history)label(g.box,when(m.time())+" · "+m.sender()+"\n"+m.text());
                var body=g.input("Group message","");
                button(g.box,"Send over RF",()->{result(s.sendGroup(group,val(body)));g.dialog.dismiss();});
                button(g.box,e.getValue()?"Mute group":"Subscribe",()->{result(s.groupSettings(group,group,!e.getValue()));g.dialog.dismiss();f.dialog.dismiss();});
                button(g.box,"Delete group",()->confirm("Unsubscribe from "+group+"?",
                        "Local message history is retained.","Unsubscribe",()->{
                    result(s.groupSettings(group,null,false));g.dialog.dismiss();f.dialog.dismiss();
                }));
                g.show();s.readGroups(history);a.read(ChatRoute.PREFIX+ChatRoute.GROUP+group);
            });
        }
        button(f.box,"ANSRVR and services",this::services);
        f.show();
    }
    void bulletins(){
        var f=new Form("APRS bulletins");var snap=s.broadcasts();
        button(f.box,"My Bulletins",()->{
            var mine=new Form("My Bulletins");
            myBulletins(mine);
            mine.show();
        });
        button(f.box,"Received Bulletins",()->{
            var received=new Form("Received Bulletins");
            receivedBulletins(received);
            received.show();
            ctx.getSystemService(android.app.NotificationManager.class).cancel(AtakClient.BULLETINS,AtakClient.NOTICE);
        });
        var days=f.input("Retention · days",snap.retention());var groups=f.input("Named groups",String.join(",",snap.bulletinGroups()));
        button(f.box,"Save bulletin preferences",()->result(s.bulletinSettings(number(days),val(groups))));
        f.show();
    }
    void bulletinResult(CompletableFuture<String> operation,Form list,Runnable redraw){
        operation.whenComplete((message,error)->a.main.post(()->{
            if(!a.ready||s!=a.session)return;
            a.notice(error==null?message:error.getMessage());
            if(error==null&&list.dialog.isShowing())redraw.run();
        }));
    }
    void myBulletins(Form f){
        f.box.removeAllViews();
        button(f.box,"New Bulletin",()->editBulletin(f,null,null));
        var saved=s.broadcasts().outgoing();
        if(saved.isEmpty())label(f.box,"No saved bulletins");
        for(var e:saved.entrySet()){
            String id=e.getKey();var out=e.getValue();
            boolean repeating=s.activeBulletins().contains(id);
            button(f.box,out.bulletin().addressee()+" · "+out.bulletin().text()+(repeating?" · repeating":""),()->{
                var actions=new Form(out.bulletin().addressee());
                label(actions.box,out.bulletin().text()+"\n"+out.status()+" · "+out.minutes()+" min");
                button(actions.box,"Edit",()->{actions.dialog.dismiss();editBulletin(f,id,out);});
                for(var act:PluginSession.BulletinAction.values()){
                    if(act==PluginSession.BulletinAction.START&&repeating||act==PluginSession.BulletinAction.STOP&&!repeating)continue;
                    String title=switch(act){
                        case SEND -> "Send over RF";
                        case START -> "Start repeating over RF";
                        case STOP -> "Stop repeating";
                        case REMOVE -> "Delete";
                    };
                    button(actions.box,title,()->{
                        if(act==PluginSession.BulletinAction.SEND&&!s.radioReady()){
                            a.notice("RF is disconnected. Start RF before sending a bulletin.");
                            return;
                        }
                        bulletinResult(s.manageBulletin(id,act),f,()->myBulletins(f));
                        actions.dialog.dismiss();
                    });
                }
                actions.show();
            });
        }
    }
    void receivedBulletins(Form f){
        f.box.removeAllViews();
        var entries=s.broadcasts().received();
        if(entries.isEmpty()){label(f.box,"No received bulletins");return;}
        button(f.box,"Clear received bulletins",()->confirm("Clear received bulletins?","Outgoing bulletins are unchanged.","Clear",()->{
            var keys=entries.stream().map(BroadcastStore.Received::key).collect(java.util.stream.Collectors.toSet());
            bulletinResult(s.deleteBulletins(keys),f,()->receivedBulletins(f));
        }));
        for(var entry:entries){
            label(f.box,(entry.unread()?"New · ":"")+when(entry.recent())+" · "+entry.key().sender()+" · "+entry.bulletin().addressee()+"\n"+entry.bulletin().text());
            button(f.box,"Delete",()->bulletinResult(s.deleteBulletins(Set.of(entry.key())),f,()->receivedBulletins(f)));
        }
        s.readBulletins(entries);
    }
    void editBulletin(Form list,String key,BroadcastStore.Outgoing out){
        var f=new Form(out==null?"New Bulletin":"Edit Bulletin");var v=out==null?null:out.bulletin();
        var kind=f.pick("Kind",AprsBroadcast.Kind.values(),v==null?AprsBroadcast.Kind.GENERAL:v.kind());
        var id=f.input("ID · digit or announcement letter",v==null?"0":v.id());
        var group=f.input("Group for named bulletins",v==null?"":v.group());
        var text=f.input("Text",v==null?"":v.text());
        var rate=f.input("Repeat interval · minutes",out==null?20:out.minutes());
        f.show("Save",()->bulletinResult(s.saveBulletin(key,new AprsBroadcast.Bulletin((AprsBroadcast.Kind)kind.getSelectedItem(),
            val(id),val(group),val(text)),number(rate),false),list,()->myBulletins(list)));
    }
    void publishSelected(){
        var item=MapMenuReceiver.getCurrentItem();
        if(item==null&&a.selected!=null)item=a.map.getMapItem(a.selected);
        if(!(item instanceof PointMapItem p)||p.getPoint()==null||item.getUID().startsWith("kd2var.aprsclient."))
            throw new IllegalArgumentException("Select an ordinary ATAK point first");
        var pos=p.getPoint();
        String path=item.getMetaString(com.atakmap.android.icons.UserIcon.IconsetPath,"");
        objectEditor(null,p.getTitle(),new Coordinates(pos.getLatitude(),pos.getLongitude()),SymbolPath.parse(path));
    }
    void objects(){
        var f=new Form("My Published Objects");
        button(f.box,"Publish Selected Point as APRS Object",this::publishSelected);
        button(f.box,"New object from coordinates",()->objectEditor(null,"",null,null));
        var o=s.objectSettings();var auto=f.check("Allow scheduled publications",o.automatic());
        var interval=f.input("Default repeat · minutes",o.intervalMinutes());var hide=f.check("Hide published on map",o.hideLocal());
        hide.setOnClickListener(v->run(()->{
            var saved=s.objectSettings();
            try{s.configureObjects(new ObjectSettings(saved.automatic(),saved.intervalMinutes(),hide.isChecked()));}
            finally{hide.setChecked(s.objectSettings().hideLocal());}
        }));
        button(f.box,"Save object settings",()->s.configureObjects(new ObjectSettings(auto.isChecked(),number(interval),s.objectSettings().hideLocal())));
        label(f.box,"Published by current APRS identity");
        for(var pub:s.publishedObjects())button(f.box,pub.packet().name()+" · "+(pub.active()?"Active":"Kill submitted"),()->{
            var edit=new Form(pub.packet().name());
            var obj=pub.packet();
            label(edit.box,obj.route().source()+" · "+obj.position().latitude()+", "+obj.position().longitude()+" · "+code(obj.route().symbol())+" "+obj.route().comment());
            label(edit.box,"Submitted "+when(pub.submittedAt())+" · Next "+when(s.nextObjectTransmission(pub)));
            if(pub.active()){
                button(edit.box,"Edit and publish",()->objectEditor(pub,pub.packet().name(),pub.packet().position(),pub.packet().route().symbol()));
                button(edit.box,"Publish now",()->confirmObject(pub.packet(),PluginSession.ObjectAction.TRANSMIT));
                var minutes=edit.input("Repeat minutes",pub.intervalMinutes()==null?o.intervalMinutes():pub.intervalMinutes());
                var enabled=edit.check("Repeat this object",pub.automatic());
                button(edit.box,"Save schedule",()->{s.setObjectInterval(pub,number(minutes));s.setObjectAutomatic(pub,enabled.isChecked());edit.dialog.dismiss();});
                button(edit.box,"Kill object",()->{edit.dialog.dismiss();f.dialog.dismiss();confirmObject(pub.packet(),PluginSession.ObjectAction.KILL);});
            }else{
                button(edit.box,"Resend kill",()->confirmObject(pub.packet(),PluginSession.ObjectAction.KILL));
            }
            button(edit.box,"Delete local record",()->confirm("Delete locally?",
                    "No kill will be sent. Remote clients may continue to show this object.","Delete",()->{
                s.deletePublication(pub);edit.dialog.dismiss();f.dialog.dismiss();
            }));
            edit.show();
        });
        f.show();
    }
    void received(){
        var f=new Form("Received objects and items");
        for(var entity:s.entities())button(f.box,entity.key().kind()+" · "+entity.key().name()+" · "+entity.source()+
                (entity.alive()?s.staleEntity(entity)?" · stale":"":" · killed"),()->{
            var view=new Form("APRS Info · "+entity.key().name());
            label(view.box,when(entity.packet().receivedAt())+"\n"+entity.packet().information());
            var p=entity.report().position();
            if(p!=null)button(view.box,"Center on map",()->a.map.getMapController().panTo(new GeoPoint(p.latitude(),p.longitude()),true));
            button(view.box,"Remove locally",()->{
                s.deleteReceived(entity);a.markers.update(s,s.snapshots());a.work.execute(s::persist);view.dialog.dismiss();f.dialog.dismiss();
            });
            view.show();
        });
        f.show();
    }
    void objectEditor(PublishedObjects.Publication pub,String title,Coordinates pos,Symbol initial){
        var f=new Form("APRS object");
        var name=f.input("Object name · 1–9 characters",title);name.setEnabled(pub==null);
        var lat=f.input("Latitude",pos==null?"":pos.latitude());var lon=f.input("Longitude",pos==null?"":pos.longitude());
        var sym=f.input(initial==null?"Choose an APRS symbol before publishing":"APRS symbol",initial==null?"":code(initial));symbols(f,sym);
        button(f.box,"Overlay · alternate symbols",()->{
            var chosen=symbol(val(sym));
            if(chosen.table()!='\\')throw new IllegalArgumentException("Select an alternate symbol first");
            var overlay=new Form("Overlay");
            var value=overlay.input("A–Z or 0–9 · blank removes overlay",chosen.overlay());
            overlay.show("Apply",()->{
                String v=val(value).toUpperCase(Locale.ROOT);
                if(!v.matches("[A-Z0-9]?"))throw new IllegalArgumentException("Use one letter or digit");
                sym.setText((v.isEmpty()?"\\":v)+chosen.code());
            });
        });
        var text=f.input("Comment",pub==null?"":pub.packet().route().comment());
        f.show("Review",()->confirmObject(s.objectPacket(val(name),new Coordinates(decimal(lat),decimal(lon)),symbol(sym.getText().toString()),val(text)),
                pub==null?PluginSession.ObjectAction.CREATE:PluginSession.ObjectAction.UPDATE));
    }
    void confirmObject(ObjectPacket packet,PluginSession.ObjectAction action){
        var f=new Form(action+" · "+packet.name());
        var preview=new ImageView(ctx);
        try{preview.setImageBitmap(a.markers.bitmap(packet.route().symbol()));}
        catch(Exception unavailable){throw new IllegalArgumentException("Symbol preview unavailable");}
        f.box.addView(preview,dp(48),dp(48));
        label(f.box,packet.route().source()+" · "+packet.position().latitude()+", "+packet.position().longitude()+"\n"+code(packet.route().symbol())+" "+packet.route().comment()+
                "\nRF · "+s.status()+"\nAPRS-IS · "+s.internetStatus()+"\nOnly active publication links will be used.");
        f.show("Confirm "+action,()->s.submitObject(packet,action).whenComplete((v,e)->{
            a.notice(e==null?v:e.getMessage());
            a.main.post(()->{if(a.ready&&s==a.session)a.markers.update(s,s.snapshots());});
        }));
    }
    void monitor(){
        var f=new Form("Raw APRS packets");
        var filter=f.input("Filter · address, text or protocol","");
        var direction=f.pick("Direction",new String[]{"All","TX","RX"},"All");
        var options=row(f.box);
        var positions=new CheckBox(ctx);positions.setText("Positions only");options.addView(positions);
        var paused=new CheckBox(ctx);paused.setText("Pause");options.addView(paused);
        var text=label(f.box,"");text.setTextSize(13);
        text.setTextIsSelectable(false);
        text.setMovementMethod(android.text.method.LinkMovementMethod.getInstance());
        button(options,"Clear",()->confirm("Clear monitor?","Only raw packet history will be cleared.","Clear",()->{s.monitor().clear();text.setText("");}));
        f.show();
        a.main.post(new Runnable(){
            long revision=-1;String old="";
            public void run(){
                if(!a.ready||!f.dialog.isShowing())return;
                var m=s.monitor();String query=val(filter);
                String dir=direction.getSelectedItem().toString();
                String key=dir+positions.isChecked()+query;
                if(!paused.isChecked()&&(revision!=m.revision()||!old.equals(key))){
                    revision=m.revision();old=key;
                    var entries=m.snapshot();var output=new android.text.SpannableStringBuilder();
                    for(int i=entries.size()-1;i>=0&&output.length()<50000;i--){
                        var packet=entries.get(i);
                        String d=m.direction(packet);
                        if(!dir.equals("All")&&!dir.equals(d)||positions.isChecked()&&!BeaconLog.position(packet))continue;
                        if(!query.isEmpty()&&!m.matchesObserved(packet,query)&&!m.protocol(packet).contains(query))continue;
                        int start=output.length();
                        String raw=PacketMonitor.raw(packet);
                        output.append(when(packet.receivedAt())).append("  ").append(d).append("  ").append(m.protocol(packet))
                                .append("\n").append(raw).append("\n\n");
                        output.setSpan(new android.text.style.ClickableSpan(){
                            public void updateDrawState(android.text.TextPaint paint){
                                paint.setColor("TX".equals(d)?0xff6ddd77:0xffb2b2f0);paint.setUnderlineText(false);
                            }
                            public void onClick(View v){
                                var detail=new Form("Packet details");
                                label(detail.box,m.details(packet));
                                button(detail.box,"Copy packet",()->ctx.getSystemService(ClipboardManager.class)
                                        .setPrimaryClip(ClipData.newPlainText("APRS",raw)));
                                detail.show();
                            }
                        },start,output.length()-2,android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    }
                    text.setText(output);
                }
                a.main.postDelayed(this,1000);
            }
        });
    }
    void close(){stopScan.run();for(var d:new ArrayList<>(dialogs))d.dismiss();dialogs.clear();}
}
