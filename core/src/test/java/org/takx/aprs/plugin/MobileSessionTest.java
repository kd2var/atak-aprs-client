package org.takx.aprs.plugin;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.*;
import org.junit.Test;
import org.takx.aprs.core.*;
import org.takx.aprs.transport.*;
import org.takx.aprs.kiss.*;
import static org.junit.Assert.*;

public class MobileSessionTest {
    @Test public void packetFailureIsIsolatedButLinkageErrorsPropagate() {
        List<Integer> seen = new ArrayList<>();
        PluginSession.packetCallback("test", () -> { throw new IllegalArgumentException(); });
        PluginSession.packetCallback("test", () -> seen.add(1));
        assertEquals(List.of(1), seen);
        assertThrows(NoSuchMethodError.class, () ->
                PluginSession.packetCallback("test", () -> { throw new NoSuchMethodError(); }));
    }

    private static class Radio implements RfTransport {
        volatile boolean failWrite;
        volatile Status state=Status.DISCONNECTED;
        final List<byte[]> writes=new CopyOnWriteArrayList<>();
        final Consumer<RfFrame> receiver;
        Radio(Consumer<RfFrame> receiver){this.receiver=receiver;}
        public String protocol(){return "Fake KISS";}
        public int transmitPort(){return 0;}
        public long connectedSession(){return state==Status.CONNECTED?1:0;}
        public Status status(){return state;}
        public void connect(){state=Status.CONNECTED;}
        public void close(){state=Status.DISCONNECTED;}
        public boolean sendRawFrame(byte[] data, BooleanSupplier allowed){
            if(failWrite||state!=Status.CONNECTED||!allowed.getAsBoolean())return false;
            writes.add(data);return true;
        }
    }
    static void waitFor(BooleanSupplier condition)throws InterruptedException{
        for(int i=0;i<200&&!condition.getAsBoolean();i++)Thread.sleep(10);
        assertTrue(condition.getAsBoolean());
    }
    final List<Radio> radios=new ArrayList<>();
    PluginSession create()throws Exception{
        var session=new PluginSession(Files.createTempDirectory("isolated-session"),Clock.systemUTC());
        session.devices=(profile,sink)->{var radio=new Radio(sink);radios.add(radio);return radio;};
        session.start();
        session.configureRf(new RfSettings(RfSettings.Mode.USB,"127.0.0.1",8001,0,false,false,5,5000),ConnectionSettings.defaults(),false);
        session.configureBeacon(new BeaconSettings("N1OWN",15,false,600,'/','>',null,"","APZTKX",""));
        return session;
    }
    @Test public void singleOwnedDestinationOnly(){
        String uid=ChatRoute.PREFIX+"N0CALL";
        assertEquals(uid,ChatRoute.target(null,new String[]{uid}));
        assertEquals(uid,ChatRoute.target(uid,new String[]{uid}));
        assertNull(ChatRoute.target(uid,new String[]{"ATAK"}));
        assertNull(ChatRoute.target(uid,new String[]{uid,"other"}));
        assertNull(ChatRoute.target(uid,new String[]{}));
        assertNull(ChatRoute.target(null,null));
        assertNull(ChatRoute.target(uid,null));
        assertNull(ChatRoute.target(uid,new String[]{null}));
        assertNull(ChatRoute.target(null,new String[]{"N0CALL"}));
        assertNull(ChatRoute.target("ATAK",new String[]{"ATAK"}));
    }
    @Test public void sessionHasNoDesktopRuntimeLink()throws IOException{
        try(var in=PluginSession.class.getResourceAsStream("PluginSession.class")){
            assertNotNull(in);
            String constants=new String(in.readAllBytes(),StandardCharsets.ISO_8859_1);
            assertFalse(constants.contains("java/awt/"));
            assertFalse(constants.contains("javax/swing/"));
        }
    }
    @Test public void stopDropsStaleInputAndCanceledRetries()throws Exception{
        try(var session=create()){
            session.connectRf();session.connectRf();
            assertEquals(1,radios.size());
            var a=radios.get(0);
            session.queueMessage(AprsMessage.stationAddress("WXBOT"),"?");
            session.disconnectRf();
            assertEquals(MessageService.Status.CANCELED,session.messages().history().get(0).status());
            var packet=Phase4DataTest.packet(Instant.now(),":N1OWN-15 :Hello{1");
            var frame=new RfFrame("test",0,packet.rawAx25(),new byte[0]);
            session.connectRf();
            a.receiver.accept(frame);
            assertEquals(1,session.messages().history().size());
            radios.get(1).receiver.accept(frame);
            assertEquals(2,session.messages().history().size());
            session.disconnectRf();
            assertFalse(session.messages().history().stream().anyMatch(e->e.status()==MessageService.Status.ACK_QUEUED));
            assertEquals(0,radios.get(1).connectedSession());
        }
    }
    @Test public void automaticStartAndRecovery()throws Exception{
        for(var mode:List.of(MobileBeacon.Mode.FIXED,MobileBeacon.Mode.SMART)){
            radios.clear();
            try(var session=create()){
                session.elapsed=()->10001;
                var smart=SmartBeaconing.DEFAULT;
                var fix=MobileTest.at(10000,30,20);
                session.connectRf();
                session.navigate(null,mode,smart,false);
                session.navigate(new SmartBeaconing.Fix(new PositionBeacon.Coordinates(0,0),10000,30,0,true),mode,smart,false);
                session.navigate(MobileTest.at(1,30,0),mode,smart,false);
                session.navigate(fix,MobileBeacon.Mode.MANUAL,smart,false);
                assertNull(session.beaconState().lastAttempt());
                session.disconnectRf();
                session.navigate(fix,mode,smart,false);
                assertNull(session.beaconState().lastAttempt());
                session.connectRf();
                session.navigate(fix,mode,smart,false);
                waitFor(()->session.beaconState().lastSubmitted()!=null);
                var radio=radios.get(1);
                assertEquals(1,radio.writes.size());
                assertTrue(session.receivedVia(session.snapshots().get(0).address()).startsWith("Submitted"));
                radio.close();
                session.navigate(fix,mode,smart,false);
                radio.connect();
                assertFalse(session.mobile.due(mode,smart,600,fix,10001,true));
                assertEquals(mode==MobileBeacon.Mode.SMART,session.mobile.due(mode,smart,600,MobileTest.at(25001,30,80),25001,true));
                session.disconnectRf();
                session.connectRf();
                assertTrue(session.mobile.due(mode,smart,600,fix,10001,true));
            }
        }
    }
    @Test public void dualAndSequentialStartup()throws Exception{
        for(boolean together:List.of(true,false)){
            radios.clear();
            try(var server=new ServerSocket(0,1,InetAddress.getByName("127.0.0.1"));var session=create()){
                var fix=MobileTest.at(10000,30,40);
                session.elapsed=()->10001;
                session.configureInternet(new AprsIsSettings(true,false,true,"127.0.0.1",server.getLocalPort(),"123",10,fix.position()));
                session.connectRf();
                if(!together){
                    session.navigate(fix,MobileBeacon.Mode.FIXED,SmartBeaconing.DEFAULT,false);
                    waitFor(()->session.beaconState().lastSubmitted()!=null);
                }
                session.connectInternet();
                server.setSoTimeout(2000);
                try(var peer=server.accept()){
                    peer.setSoTimeout(2000);
                    var out=new PrintWriter(peer.getOutputStream(),true,StandardCharsets.US_ASCII);
                    var in=new BufferedReader(new InputStreamReader(peer.getInputStream(),StandardCharsets.US_ASCII));
                    out.println("# fixture");
                    assertTrue(in.readLine().contains("pass 123"));
                    out.println("# logresp N1OWN-15 verified, server TEST");
                    waitFor(()->session.internetState().authorized());
                    session.navigate(fix,MobileBeacon.Mode.FIXED,SmartBeaconing.DEFAULT,false);
                    waitFor(()->session.beaconState().lastSubmitted()!=null);
                    if(together)assertTrue(in.readLine().startsWith("N1OWN-15>"));
                    assertEquals(1,radios.get(0).writes.size());
                    session.disconnectRf();
                    assertFalse(session.mobile.due(MobileBeacon.Mode.FIXED,SmartBeaconing.DEFAULT,600,fix,10001,true));
                }
            }
        }
    }
    @Test public void persistentVisibilityOnly()throws Exception{
        try(var session=create()){
            session.connectRf();
            var file=session.uiFile("objects");
            session.configureObjects(new ObjectSettings(false,10,true));
            assertTrue(ObjectSettings.load(file).hideLocal());
            var packet=session.objectPacket("LEADER",new PositionBeacon.Coordinates(1,2),session.beaconSettings().symbol(),"");
            session.submitObject(packet,PluginSession.ObjectAction.CREATE).get(3,TimeUnit.SECONDS);
            assertTrue(session.visiblePublications().isEmpty());
            var live=session.publishedObjects().get(0);
            session.configureObjects(ObjectSettings.defaults());
            assertEquals(List.of(live),session.visiblePublications());
            assertFalse(ObjectSettings.load(file).hideLocal());
            session.configureObjects(new ObjectSettings(false,10,true));
            session.deletePublication(live);
            session.disconnectRf();
            assertTrue(session.publishedObjects().isEmpty());
            assertTrue(ObjectSettings.load(file).hideLocal());
            assertEquals(1,radios.get(0).writes.size());
        }
    }
    @Test public void successfulAndFailedKill()throws Exception{
        try(var session=create()){
            session.connectRf();var radio=radios.get(0);
            var packet=session.objectPacket("LEADER",new PositionBeacon.Coordinates(1,2),session.beaconSettings().symbol(),"");
            session.submitObject(packet,PluginSession.ObjectAction.CREATE).get(3,TimeUnit.SECONDS);
            var live=session.publishedObjects().get(0);
            session.setObjectAutomatic(live,true);
            radio.failWrite=true;
            session.submitObject(packet,PluginSession.ObjectAction.KILL).get(3,TimeUnit.SECONDS);
            assertTrue(session.publishedObjects().get(0).active());
            session.disconnectRf();
            assertThrows(IllegalStateException.class,()->session.submitObject(packet,PluginSession.ObjectAction.KILL));
            session.connectRf();
            session.submitObject(packet,PluginSession.ObjectAction.KILL).get(3,TimeUnit.SECONDS);
            var dead=session.publishedObjects().get(0);
            assertFalse(dead.active());assertFalse(dead.automatic());assertNull(session.nextObjectTransmission(dead));
            assertTrue(Ax25Decoder.decode(radios.get(1).writes.get(0)).informationText().startsWith(";LEADER   _"));
            session.deletePublication(dead);assertEquals(1,radios.get(1).writes.size());
        }
    }
    @Test public void failedSubmissionDoesNotCreatePosition()throws Exception{
        try(var session=create()){
            session.elapsed=()->10001;session.connectRf();radios.get(0).failWrite=true;
            session.navigate(MobileTest.at(10000,10,40),MobileBeacon.Mode.SMART,SmartBeaconing.DEFAULT,false);
            waitFor(()->session.beaconState().stage()==BeaconScheduler.Stage.FAILED);
            assertTrue(session.mobile.due(MobileBeacon.Mode.SMART,SmartBeaconing.DEFAULT,600,MobileTest.at(10000,10,40),10001,true));
            assertTrue(session.snapshots().isEmpty());assertEquals(0,session.tx.count());
        }
    }
    @Test public void blockedKissConnectCanBeStopped()throws Exception{
        var started=new CountDownLatch(1);
        var closed=new CountDownLatch(1);
        class Blocked extends KissStreamClient{
            Blocked(){super("test",0,Duration.ofSeconds(1),false,frame->fail(),()->new Channel(){
                public void connect()throws IOException{
                    started.countDown();
                    try{closed.await();}catch(InterruptedException e){throw new InterruptedIOException();}
                }
                public InputStream input(){throw new AssertionError();}
                public OutputStream output(){throw new AssertionError();}
                public void close(){closed.countDown();}
            });}
        }
        var stream=new Blocked();stream.connect();
        assertTrue(started.await(2,TimeUnit.SECONDS));
        Thread reader=stream.readerThread();
        stream.close();reader.join(1500);
        assertFalse(reader.isAlive());assertEquals(0,closed.getCount());
        assertEquals(RfTransport.Status.DISCONNECTED,stream.status());
    }
    @Test public void duplicateManualAndScheduledBeaconCannotCrossStop()throws Exception{
        try(var session=create()){
            session.elapsed=()->10001;
            session.connectRf();
            var fix=new SmartBeaconing.Fix(new PositionBeacon.Coordinates(1,2),10000,10,40,true);
            session.navigate(fix,MobileBeacon.Mode.MANUAL,SmartBeaconing.DEFAULT,true);
            session.navigate(fix,MobileBeacon.Mode.MANUAL,SmartBeaconing.DEFAULT,true);
            waitFor(()->session.beaconState().lastSubmitted()!=null);
            assertTrue(session.mobile.due(MobileBeacon.Mode.SMART,SmartBeaconing.DEFAULT,30,MobileTest.at(25001,30,120),25001,true));
            assertFalse(session.mobile.due(MobileBeacon.Mode.FIXED,SmartBeaconing.DEFAULT,30,MobileTest.at(40000,10,40),40000,true));
            assertTrue(session.mobile.due(MobileBeacon.Mode.FIXED,SmartBeaconing.DEFAULT,30,MobileTest.at(40001,10,40),40001,true));
            session.disconnectRf();
            assertEquals(1,radios.get(0).writes.size());
            assertThrows(IllegalStateException.class,()->session.navigate(fix,MobileBeacon.Mode.MANUAL,SmartBeaconing.DEFAULT,true));
            assertThrows(IllegalStateException.class,()->session.navigate(null,MobileBeacon.Mode.MANUAL,SmartBeaconing.DEFAULT,true));
        }
    }
    @Test public void independentLinksAndInternetMessagesNeverGateToRadio()throws Exception{
        try(var server=new ServerSocket(0,1,InetAddress.getByName("127.0.0.1"));var session=create()){
            session.configureInternet(new AprsIsSettings(true,false,false,"127.0.0.1",server.getLocalPort(),"",10,new PositionBeacon.Coordinates(1,2)));
            session.connectRf();session.connectInternet();
            server.setSoTimeout(2000);
            try(var peer=server.accept()){
                peer.setSoTimeout(2000);
                var out=new PrintWriter(peer.getOutputStream(),true,StandardCharsets.US_ASCII);
                var in=new BufferedReader(new InputStreamReader(peer.getInputStream(),StandardCharsets.US_ASCII));
                out.println("# local fixture");assertTrue(in.readLine().contains("pass -1"));
                out.println("# logresp N1OWN-15 unverified, server TEST");
                out.println("K1ABC>APRS,TCPIP*::N1OWN-15 :Demo{3");
                waitFor(()->session.messages().history().size()==1);
                assertEquals(MessageService.Status.RECEIVED,session.messages().history().get(0).status());
                assertTrue(radios.get(0).writes.isEmpty());
                radios.get(0).state=RfTransport.Status.DISCONNECTED;
                assertEquals(0,session.indicator());
                session.disconnectRf();assertEquals(2,session.indicator());
                assertTrue(session.internetState().session()>0);
                session.connectRf();
                session.disconnectInternet();
                assertTrue(session.radioReady());
                assertTrue(radios.get(1).writes.isEmpty());
            }
        }
    }
}
