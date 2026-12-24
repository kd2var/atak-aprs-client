package org.takx.aprs.plugin;

import android.graphics.*;
import android.view.Gravity;
import com.atakmap.android.ipc.AtakBroadcast;
import com.atakmap.android.maps.*;
import com.atakmap.android.menu.*;
import com.atakmap.android.widgets.*;
import gov.tak.api.widgets.IMapMenuButtonWidget;
import org.takx.aprs.core.AprsMessage;

/** ATAK owns layout, hit testing and menu dismissal. */
final class MapControls implements MapMenuFactory {
    private final AtakClient client;
    private final TextWidget status=new TextWidget("APRS");
    private final LinearLayoutWidget row=new LinearLayoutWidget();
    private final LinearLayoutWidget corner;
    private final MapWidget.OnClickListener click=(widget,event)->controls();
    private final WidgetIcon info=art(false),chat=art(true);
    private void controls(){client.main.post(()->{if(client.ready){client.show();client.ui.page(0);}});}
    MapControls(AtakClient client){
        this.client=client;
        var root=(RootLayoutWidget)client.map.getComponentExtra("rootLayoutWidget");
        corner=root.getLayout(RootLayoutWidget.BOTTOM_RIGHT);
        status.setBackground(Color.TRANSPARENT);
        status.setColor(Color.RED);
        status.addOnClickListener(click);
        row.setGravity(Gravity.LEFT|Gravity.BOTTOM);
        row.addWidget(status);
        corner.addWidgetAt(0,row);
        try{MapMenuReceiver.getInstance().registerMapMenuFactory(this);}
        catch(RuntimeException failure){corner.removeWidget(row);status.removeOnClickListener(click);throw failure;}
    }
    void refresh(){
        int width=(int)Math.ceil(status.getWidth());
        for(var child:corner.getChildWidgets())if(child!=row && child.isVisible())
            width=Math.max(width,(int)Math.ceil(child.getWidth()));
        if(row.getLayoutParams()[0]!=width)row.setLayoutParams(width,-2);
        status.setColor(switch(client.session.indicator()){case 2->Color.GREEN;case 1->Color.YELLOW;default->Color.RED;});
    }
    void close(){
        MapMenuReceiver.getInstance().unregisterMapMenuFactory(this);
        status.removeOnClickListener(click);
        corner.removeWidget(row);
    }
    private static WidgetIcon art(boolean message){
        var bmp=Bitmap.createBitmap(128,128,Bitmap.Config.ARGB_8888);
        var canvas=new Canvas(bmp);
        var p=new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(Color.WHITE);p.setTypeface(Typeface.DEFAULT_BOLD);p.setTextSize(43);p.setTextAlign(Paint.Align.CENTER);
        canvas.drawText("APRS",64,51,p);
        if(message){
            p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(6);
            canvas.drawRect(23,64,105,113,p);canvas.drawLine(23,64,64,94,p);canvas.drawLine(64,94,105,64,p);
        }else canvas.drawText("INFO",64,103,p);
        return new WidgetIcon.Builder().setImageRef(0,MapDataRef.parseUri(StationMap.uri(bmp)))
                .setSize(32,32).setAnchor(16,16).build();
    }
    public MapMenuWidget create(MapItem item){
        if(!client.ready||item==null||!item.getUID().startsWith(StationMap.STATION)
                ||client.markers.owned.get(item.getUID())!=item)return null;
        String call=item.getUID().substring(StationMap.STATION.length());
        var menu=new MapMenuWidget();
        menu.setCoveredAngle(100);menu.setStartAngle(115);
        for(boolean message:new boolean[]{false,true}){
            var button=new MapMenuButtonWidget(client.context);
            button.setIcon(message?chat:info);
            button.setOnButtonClickHandler(new IMapMenuButtonWidget.OnButtonClickHandler(){
                public boolean isSupported(Object target){return target==item||target==null;}
                public void performAction(Object target){
                    client.main.post(()->{
                        if(!client.ready||client.markers.owned.get(item.getUID())!=item)return;
                        AtakBroadcast.getInstance().sendBroadcast(new android.content.Intent("com.atakmap.android.maps.HIDE_MENU"));
                        try{
                            if(message)client.openChat(call);
                            else{
                                var station=client.session.findStation(AprsMessage.stationAddress(call));
                                if(station!=null)client.paneUi().station(station);
                            }
                        }catch(Exception e){client.notice(e.getMessage());}
                    });
                }
            });
            menu.addWidget(button);
        }
        return menu;
    }
}
