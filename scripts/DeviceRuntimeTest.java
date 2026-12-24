package org.takx.aprs.plugin;

import android.content.ContextWrapper;
import android.graphics.BitmapFactory;
import java.util.Locale;
import java.util.zip.ZipFile;
import org.junit.Test;
import static org.junit.Assert.*;
import org.takx.aprs.transport.RfTransport.Status;

/** Runs only in shell ART. Deny service acquisition before accessing any hardware. */
public class DeviceRuntimeTest {
    private void denied(RfSettings.Mode mode)throws Exception{
        var context=new ContextWrapper(null){
            @Override public String getSystemServiceName(Class<?> type){return type.getName();}
            @Override public Object getSystemService(String name){throw new SecurityException("Fixture denied");}
        };
        var settings=new RfSettings(mode,"127.0.0.1",8001,0,false,false,5,5000);
        try(var link=new DeviceKiss(context,settings,"",9600,frame->fail())){
            link.connect();
            var thread=link.readerThread();
            if(thread!=null){thread.join(2000);assertFalse(thread.isAlive());}
            assertEquals(Status.DISCONNECTED,link.status());
            assertEquals("Fixture denied",link.lastError());
            assertEquals(0,link.connectedSession());
        }
    }
    @Test public void bluetoothDenied()throws Exception{denied(RfSettings.Mode.BLUETOOTH_KISS);}
    @Test public void bleDenied()throws Exception{denied(RfSettings.Mode.BLE);}
    @Test public void usbDenied()throws Exception{denied(RfSettings.Mode.USB);}
    @Test public void packagedSymbols()throws Exception{
        try(var zip=new ZipFile(System.getProperty("java.io.tmpdir")+"/client.apk")){
            for(int table=0;table<3;table++)for(int slot=0;slot<96;slot++){
                var name=String.format(Locale.ROOT,"assets/aprs/table%d/symbol_%02d.png",table,slot);
                try(var in=zip.getInputStream(zip.getEntry(name))){
                    var bmp=BitmapFactory.decodeStream(in);
                    assertNotNull(name,bmp);
                    assertEquals(64,bmp.getWidth());assertEquals(64,bmp.getHeight());bmp.recycle();
                }
            }
        }
    }
}
