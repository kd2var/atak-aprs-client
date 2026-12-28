package org.takx.aprs.plugin;

import android.content.Context;
import android.graphics.*;
import com.atakmap.android.maps.*;
import com.atakmap.coremap.maps.assets.Icon;
import com.atakmap.coremap.maps.coords.GeoPoint;
import static org.takx.aprs.plugin.SymbolPath.*;
import com.atakmap.android.icons.*;

import java.io.*;
import java.time.Instant;
import java.util.*;
import org.takx.aprs.core.AprsDecoder.Symbol;
import org.takx.aprs.station.StationRepository.Station;

/** Internal markers never enter the point dropper or CoT dispatcher. */
final class StationMap {
    static final String STATION="kd2var.aprsclient.marker.";
    static final String TITLE="APRS Client Symbols";
    final Map<String,Marker> owned=new HashMap<>();
    final Map<Symbol,Icon> icons=new HashMap<>();
    static final String OBJECT="kd2var.aprsclient.object.";
    final MapView map;
    final Context plugin;
    final UserIconDatabase db;
    final Map<String,String> rendered=new HashMap<>();
    StationMap(MapView map,Context plugin){
        this.map=map;this.plugin=plugin;
        db=UserIconDatabase.instance(plugin);
    }
    void register() throws IOException {
        var existing=db.getIconSet(SET,false,false);
        if(existing!=null && "APRS Client".equals(existing.getName())){
            if(!db.removeIconSet(SET))throw new IOException("Cannot migrate APRS Client collection");
            existing=null;
        }
        if(existing==null)db.addIconSet(new UserIconSet(TITLE,SET));
        else if(!TITLE.equals(existing.getName()))throw new IOException("Unexpected symbol collection owner");
        int count=0;
        for(char table:new char[]{'/','\\'})for(char key='!';key<='~';key++){
            if(Thread.currentThread().isInterrupted())return;
            var s=new Symbol(table,key,null,table);
            String name=name(s);
            if(db.getIcon(SET,name,false)==null){
                var bmp=bitmap(s);
                if(!db.addIcon(new UserIcon(5700000+count,SET,group(s),name,"a-f-G-U-C",bmp,48),png(bmp)))
                    throw new IOException("Cannot register "+name);
            }
            count++;
        }
        android.util.Log.i("APRSClient","Verified "+count+" APRS Client Symbols");
    }
    static byte[] png(Bitmap bmp){
        var bytes=new ByteArrayOutputStream();
        bmp.compress(Bitmap.CompressFormat.PNG,100,bytes);
        return bytes.toByteArray();
    }
    static String uri(Bitmap bmp){
        return "base64://"+android.util.Base64.encodeToString(png(bmp),android.util.Base64.NO_WRAP|android.util.Base64.URL_SAFE);
    }
    Bitmap bitmap(Symbol s)throws IOException{
        try(var data=plugin.getAssets().open("aprs/"+group(s)+"/"+file(s))){
            Bitmap image=Bitmap.createScaledBitmap(BitmapFactory.decodeStream(data),48,48,true);
            if(s.overlay()==null)return image;
            var copy=image.copy(Bitmap.Config.ARGB_8888,true);
            var canvas=new Canvas(copy);
            var paint=new Paint(Paint.ANTI_ALIAS_FLAG);
            paint.setTypeface(Typeface.DEFAULT_BOLD);paint.setTextSize(31);paint.setTextAlign(Paint.Align.CENTER);
            paint.setStrokeWidth(5);paint.setStyle(Paint.Style.STROKE);paint.setColor(Color.BLACK);
            canvas.drawText(s.overlay().toString(),24,35,paint);
            paint.setStyle(Paint.Style.FILL);paint.setColor(Color.WHITE);
            canvas.drawText(s.overlay().toString(),24,35,paint);
            return copy;
        }
    }
    private Icon icon(Symbol symbol)throws IOException{
        Symbol s=symbol==null?new Symbol('/','>',null,'/'):symbol;
        var icon=icons.get(s);
        if(icon==null){
            icon=new Icon.Builder().setImageUri(0,uri(bitmap(s))).setSize(36,36).setAnchor(18,18).build();
            icons.put(s,icon);
        }
        return icon;
    }
    private void place(Map<String,String> next,String id,String name,double lat,double lon,Symbol sym,String comment,Instant heard){
        String signature=name+lat+" "+lon+sym+comment+heard;
        next.put(id,signature);
        if(signature.equals(rendered.get(id)) && map.getMapItem(id)!=null)return;
        try {
            var marker=owned.get(id);
            if(marker==null){
                marker=new Marker(id);
                // Match ATAK MarkerImporter's initial priority without dispatching CoT.
                marker.setZOrder(-101.0);
                // ATAK styles b-m-p-s-m as a spot marker and replaces its bitmap.
                marker.setType("kd2var-aprs-client");
                marker.setAlwaysShowText(true);
                marker.setClickable(true);
                marker.setMovable(false);
                marker.setMetaBoolean("nevercot",true);
                marker.setMetaBoolean("archive",false);
                marker.setMetaBoolean("addToObjList",false);
                owned.put(id,marker);
            }
            marker.setPoint(new GeoPoint(lat,lon));
            marker.setTitle(name);
            marker.setRemarks(Objects.toString(comment,""));
            if(marker.getGroup()==null)map.getRootGroup().addItem(marker);
            marker.setIcon(icon(sym));
        }catch(Exception ex){next.remove(id);android.util.Log.w("APRSClient","Map icon or point unavailable",ex);}
    }
    void update(PluginSession session,List<Station> stations){
        Map<String,String> next=new HashMap<>();
        var options=session.stationSettings();
        for(var station:options.onMap(stations)){
            var pos=station.position();if(pos==null)continue;
            String call=station.address().toString();
            place(next,STATION+call,call,pos.latitude(),pos.longitude(),pos.symbol(),
                    (station.stale()?"STALE · ":"")+Objects.toString(station.comment(),""),station.lastHeard());
        }
        for(var entity:session.mapEntities()){
            var packet=entity.packet();var pos=entity.report().position();
            if(pos==null||session.publication(entity.key())!=null)continue;
            place(next,OBJECT+entity.source()+"."+entity.key().kind()+"."+entity.key().name(),entity.key().name(),
                    pos.latitude(),pos.longitude(),pos.symbol(),packet.comment(),packet.receivedAt());
        }
        for(var pub:session.visiblePublications()){
            if(!pub.active())continue;
            var obj=pub.packet();var pt=obj.position();
            place(next,OBJECT+obj.route().source()+".OBJECT."+obj.name(),obj.name(),pt.latitude(),pt.longitude(),
                    obj.route().symbol(),obj.route().comment(),pub.submittedAt());
        }
        removeMissing(next);
    }
    void removeMissing(Map<String,String> next){
        for(var uid:new ArrayList<>(owned.keySet()))if(!next.containsKey(uid)){
            var item=owned.remove(uid);
            if(item==null)continue;
            // ATAK clears crumbs on target removal, but the timer watches the trail itself.
            var trail=item.getCrumbTrail();
            if(trail!=null && trail.getTarget()==item){
                trail.setTracking(false);
                trail.removeFromGroup();
                item.setCrumbTrail(null);
            }
            item.removeFromGroup();
        }
        rendered.clear();rendered.putAll(next);
    }
}
