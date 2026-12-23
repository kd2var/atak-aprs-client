package org.takx.aprs.plugin;

import android.content.Context;
import android.graphics.*;
import android.text.TextUtils;
import com.atakmap.android.cot.CotMapComponent;
import com.atakmap.android.icons.*;
import com.atakmap.android.maps.MapView;
import com.atakmap.coremap.cot.event.CotEvent;
import java.io.*;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;
import org.takx.aprs.core.AprsDecoder.Symbol;
import org.takx.aprs.station.StationRepository.Station;

/** APRSImport's icon database and local-only CoT display, with independent UIDs. */
final class StationMap {
    static final String SET="57dd294e-5d22-45cc-a085-5184c6c52128";
    static final String OBJECT="kd2var.aprsclient.object.";
    final MapView map;
    final Context plugin;
    final UserIconDatabase db;
    final Map<String,String> rendered=new HashMap<>();
    final Set<String> installed=new HashSet<>();
    StationMap(MapView map,Context plugin){
        this.map=map;this.plugin=plugin;
        db=UserIconDatabase.instance(plugin);
        if(db.getIconSet(SET,false,false)==null)db.addIconSet(new UserIconSet("APRS Client",SET));
    }
    static String group(Symbol s){return s.table()=='/'?"table0":"table1";}
    static String file(Symbol s){return String.format(Locale.ROOT,"symbol_%02d.png",s.code()-'!');}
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
    private String icon(Symbol symbol)throws IOException{
        Symbol s=symbol==null?new Symbol('/','>',null,'/'):symbol;
        String name=group(s)+"_"+(s.overlay()==null?"":s.overlay()+"_")+file(s);
        if(!installed.contains(name)){
            if(db.getIcon(SET,name,false)==null){
                Bitmap bmp=bitmap(s);
                var bytes=new ByteArrayOutputStream();
                bmp.compress(Bitmap.CompressFormat.PNG,100,bytes);
                db.addIcon(new UserIcon((SET+name).hashCode()&0x7fffffff,SET,group(s),name,"a-f-G-U-C",bmp,48),bytes.toByteArray());
            }
            installed.add(name);
        }
        return SET+"/"+group(s)+"/"+name;
    }
    private static String xml(String s){
        return TextUtils.htmlEncode(Objects.toString(s,"").replaceAll("[\\x00-\\x08\\x0b\\x0c\\x0e-\\x1f]",""));
    }
    private void place(Map<String,String> next,String id,String name,double lat,double lon,Symbol sym,String comment,Instant heard,Instant until){
        String signature=name+lat+" "+lon+sym+comment+heard+until;
        next.put(id,signature);
        if(signature.equals(rendered.get(id)) && map.getMapItem(id)!=null)return;
        try {
            String time=heard.truncatedTo(ChronoUnit.MILLIS).toString();
            String cot="<event version='2.0' uid='"+xml(id)+"' type='a-f-G-U-C' how='m-g' time='"+time+
                    "' start='"+time+"' stale='"+until.truncatedTo(ChronoUnit.MILLIS)+"'><point lat='"+lat+"' lon='"+lon+
                    "' hae='0' ce='9999999' le='9999999'/><detail><contact callsign='"+xml(name)+
                    "'/><usericon iconsetpath='"+xml(icon(sym))+"'/><remarks>"+xml(comment)+"</remarks></detail></event>";
            CotMapComponent.getInternalDispatcher().dispatch(CotEvent.parse(cot));
        }catch(Exception ex){next.remove(id);android.util.Log.w("APRSClient","Map icon or point unavailable",ex);}
    }
    void update(PluginSession session,List<Station> stations){
        Map<String,String> next=new HashMap<>();
        var options=session.stationSettings();
        var lifetime=options.hideStaleMap()?options.staleAfter():options.expireAfter();
        for(var station:options.onMap(stations)){
            var pos=station.position();if(pos==null)continue;
            String call=station.address().toString();
            place(next,ChatRoute.PREFIX+call,call,pos.latitude(),pos.longitude(),pos.symbol(),
                    (station.stale()?"STALE · ":"")+Objects.toString(station.comment(),""),station.lastHeard(),station.lastHeard().plus(lifetime));
        }
        for(var entity:session.mapEntities()){
            var packet=entity.packet();var pos=entity.report().position();
            if(pos==null||session.publication(entity.key())!=null)continue;
            place(next,OBJECT+entity.source()+"."+entity.key().kind()+"."+entity.key().name(),entity.key().name(),
                    pos.latitude(),pos.longitude(),pos.symbol(),packet.comment(),packet.receivedAt(),packet.receivedAt().plus(lifetime));
        }
        if(!session.objectSettings().hideLocal())for(var pub:session.publishedObjects()){
            if(!pub.active())continue;
            var obj=pub.packet();var pt=obj.position();
            place(next,OBJECT+obj.route().source()+".OBJECT."+obj.name(),obj.name(),pt.latitude(),pt.longitude(),
                    obj.route().symbol(),obj.route().comment(),pub.submittedAt(),pub.submittedAt().plus(3650,ChronoUnit.DAYS));
        }
        removeMissing(next);
    }
    void removeMissing(Map<String,String> next){
        for(var uid:rendered.keySet())if(!next.containsKey(uid)){
            var item=map.getMapItem(uid);
            if(item!=null)item.removeFromGroup();
        }
        rendered.clear();rendered.putAll(next);
    }
}
