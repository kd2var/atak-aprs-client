package org.takx.aprs.plugin;
import org.junit.Test;
import static org.junit.Assert.*;
import org.takx.aprs.core.PositionBeacon.Coordinates;
import org.takx.aprs.plugin.SmartBeaconing.Fix;
import static org.takx.aprs.plugin.MobileBeacon.Mode.*;
import java.time.*;
import java.nio.file.Files;

public class MobileTest {
    // Exercise the original customized D2 profile after migration.
    final SmartBeaconing s=new SmartBeaconing(5,60,1800,120,28,SmartBeaconing.migratedSlope(null,26f),30);
    static Fix at(long now,double mph,double angle){return new Fix(new Coordinates(42,-73),now,mph,angle,true);}
    @Test public void boundaries(){
        assertEquals(1800,s.interval(0));assertEquals(1800,s.interval(4.99));
        assertEquals(1440,s.interval(5)); assertEquals(720,s.interval(10));
        assertEquals(160,s.interval(45));assertEquals(120,s.interval(60));assertEquals(120,s.interval(90));
        assertThrows(IllegalArgumentException.class,()->s.interval(Double.NaN));
    }
    @Test public void turns(){
        assertEquals(2,SmartBeaconing.change(359,1),0);
        assertFalse(s.due(at(30000,30,90),30000,1,0));
        assertFalse(s.due(at(30001,30,36),30001,1,0));
        assertTrue(s.due(at(30001,30,37),30001,1,0));
        assertFalse(s.due(at(30001,4,180),30001,1,0));
        assertFalse(s.due(at(30001,60,Double.NaN),30001,1,0));
        assertTrue(s.due(at(120001,60,Double.NaN),120001,1,0));
    }
    @Test public void fixAndLoss(){
        var m=new MobileBeacon();
        var missing=at(10,Double.NaN,Double.NaN);
        assertTrue(m.due(FIXED,s,30,missing,10,true));
        m.submitted(10,missing);
        assertTrue(m.due(FIXED,s,30,at(30010,Double.NaN,Double.NaN),30010,true));
        assertFalse(m.due(SMART,s,30,missing,30010,true));
        assertTrue(m.due(SMART,s,30,at(500000,60,0),500000,true));
        m.submitted(500000,at(500000,60,0));
        assertFalse(m.due(SMART,s,30,new Fix(missing.position(),600000,60,0,false),600000,true));
        assertFalse(m.due(SMART,s,30,at(700000,0,0),700000,true));
        assertTrue(m.due(SMART,s,30,at(2500000,0,0),2500000,true));
        m.submitted(2500000,at(2500000,0,0));
        assertFalse(m.due(SMART,s,30,at(2500000,0,0),2500000,true));
        assertFalse(m.due(FIXED,s,30,at(2600000,0,0),2600000,false));
    }
    @Test public void comments(){
        assertEquals("Mobile",VoiceFrequency.encode("","Mobile"));
        assertEquals("146.520MHz Mobile",VoiceFrequency.encode("146.520","Mobile"));
        assertEquals("146.520",VoiceFrequency.read("146.520MHz Mobile"));
        assertEquals("",VoiceFrequency.read("mobile on 146.520MHz"));
        assertEquals(43,VoiceFrequency.encode("146.520","x".repeat(32)).length());
        assertThrows(IllegalArgumentException.class,()->VoiceFrequency.encode("146.520","x".repeat(33)));
        assertThrows(IllegalArgumentException.class,()->VoiceFrequency.encode("146,520",""));
    }
    @Test public void routing(){
        String uid=ChatRoute.PREFIX+"WXBOT";
        assertEquals("WXBOT",ChatRoute.resolve(ChatRoute.ACTION,uid,uid).toString());
        for(String bad:new String[]{"WXBOT","aprs.WXBOT","GeoChat","",null})
            assertThrows(IllegalArgumentException.class,()->ChatRoute.resolve(ChatRoute.ACTION,bad,bad));
        assertThrows(IllegalArgumentException.class,()->ChatRoute.resolve("CoT",uid,uid));
        assertThrows(IllegalArgumentException.class,()->ChatRoute.resolve(ChatRoute.ACTION,uid,null));
    }
    @Test public void stoppedOnEveryStart()throws Exception{
        var dir=Files.createTempDirectory("mobile-aprs");
        new ConnectionSettings("127.0.0.1",8000,true,true,5).save(dir.resolve("connection.properties"),false);
        new AprsIsSettings(true,true,false,"127.0.0.1",14580,"",100,new Coordinates(0,0)).save(dir.resolve("aprs-is.properties"));
        var route=new BeaconSettings("N1OWN",1,false,600,'/','>',null,"","APZTKX","").content();
        var messages=new MessageService(dir.resolve("messages.bin"),Clock.systemUTC());
        var peer=org.takx.aprs.core.AprsMessage.stationAddress("ANSRVR");
        messages.queue(route,peer,"?");
        try(var client=new PluginSession(dir,Clock.systemUTC())){
            client.start();
            assertEquals("Stopped",client.status());assertEquals("Stopped",client.internetStatus());
            assertEquals(MessageService.Status.CANCELED,client.messages().history().get(0).status());
            assertThrows(java.io.IOException.class,()->client.queueMessage(peer,"?"));
        }
    }
    @Test public void groupDeletionPersists()throws Exception{
        var file=Files.createTempDirectory("groups").resolve("g");
        var b=new BroadcastStore(file,Clock.systemUTC());b.restore();
        assertTrue(b.snapshot().groups().containsKey("ALL"));
        b.configureGroup("ALL",null,false);b.configureGroup(null,"LOCAL",true);
        var next=new BroadcastStore(file,Clock.systemUTC());next.restore();
        assertFalse(next.snapshot().groups().containsKey("ALL"));assertTrue(next.snapshot().groups().get("LOCAL"));
    }
}
