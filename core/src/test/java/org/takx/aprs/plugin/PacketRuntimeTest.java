package org.takx.aprs.plugin;
import org.takx.aprs.receive.AprsReceiver;

import java.net.InetAddress;
import java.net.ServerSocket;
import java.nio.file.Files;
import java.time.Clock;
import java.util.function.BooleanSupplier;
import org.junit.Test;
import org.takx.aprs.agwpe.AgwpeFrame;
import org.takx.aprs.core.*;
import org.takx.aprs.station.StationRepository;
import static org.junit.Assert.*;

/** Shared desktop/ART regression. No device transports, ATAK state or external endpoints. */
public class PacketRuntimeTest {
    @Test public void messageDelimiters() {
        String prefix = ":N0CALL   :";
        var text = AprsMessage.decode(prefix + "hello{AB}12");
        assertEquals("AB", text.number());
        assertEquals("12", text.replyAck());
        assertEquals("hello", text.body());
        assertNull(AprsMessage.decode(prefix + "hello{AB}").replyAck());
        assertEquals(AprsMessage.Type.ACK, AprsMessage.decode(prefix + "ackAB}12").type());
        assertEquals(AprsMessage.Type.REJECT, AprsMessage.decode(prefix + "rejAB}").type());
        assertThrows(PacketDecodeException.class, () -> AprsMessage.decode(prefix + "hello{AB}1"));
        assertNull(AprsBroadcast.groupText(new AprsMessage.Envelope(null, "SKYWARN", "rejAB}12")));
    }

    private static void await(BooleanSupplier ready) throws InterruptedException {
        for (int i=0; i<300 && !ready.getAsBoolean(); i++) Thread.sleep(10);
        assertTrue(ready.getAsBoolean());
    }

    @Test public void isolatedAgwpeReceiveAndBeacon() throws Exception {
        var dir = Files.createTempDirectory("aprs-loop-");
        var clock = Clock.systemUTC();
        try (var server = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"));
             var session = new PluginSession(dir, clock)) {
            server.setSoTimeout(5000);
            session.start();
            session.configureRf(RfSettings.defaults(),
                    new ConnectionSettings("127.0.0.1", server.getLocalPort(), false, false, 5), true);
            session.configureBeacon(new BeaconSettings("N1OWN",15,false,600,'/','>',null,"","APZTKX",""));
            session.elapsed = () -> 10001L;
            session.connectRf();
            try (var peer = server.accept()) {
                peer.setSoTimeout(5000);
                assertEquals('k', AgwpeFrame.read(peer.getInputStream()).kind());
                var route = new PositionBeacon.Content(PositionBeacon.parseAddress("N0CALL"),
                        PositionBeacon.parseAddress("APRS"), PositionBeacon.parsePath("WIDE1-1"),
                        new AprsDecoder.Symbol('/', '>', null, '/'), "fixture");
                var position = new PositionBeacon.Coordinates(1, 2);
                var beacon = PositionBeacon.encode(route, position);
                for (byte[] frame : new byte[][]{new byte[]{1,2}, beacon.frame(),
                        AprsMessage.encodeText(route, AprsMessage.stationAddress("N1OWN-15"), "hello", "AB")}) {
                    byte[] raw = new byte[frame.length+1];
                    System.arraycopy(frame, 0, raw, 1, frame.length);
                    peer.getOutputStream().write(new AgwpeFrame(0,'K',0,"","",0,raw).encode());
                }
                var monitor = session.monitor();
                await(() -> monitor.snapshot().size() >= 3 && !session.messages().history().isEmpty());
                assertTrue(monitor.snapshot().stream().anyMatch(e -> e.error() != null));
                assertTrue(monitor.snapshot().stream().anyMatch(e -> monitor.matchesObserved(e, "fixture")));
                assertFalse(monitor.snapshot().stream().anyMatch(e -> monitor.matchesObserved(e, "absent")));
                var store = new StationStore(dir.resolve("fixture.bin"));
                store.save(session.snapshots());
                var restored = new StationRepository(clock, StationRepository.Config.defaults());
                assertEquals(1, store.restore(restored));
                assertEquals(session.snapshots().get(0).lastHeard(), restored.snapshots(true).get(0).lastHeard());
                session.navigate(new SmartBeaconing.Fix(position,10000,10,40,true),
                        MobileBeacon.Mode.MANUAL, SmartBeaconing.DEFAULT, true);
                await(() -> monitor.snapshot().stream().anyMatch(e -> "TX".equals(monitor.direction(e))
                        && monitor.matchesObserved(e, "Beacon submitted")));
                var sent = Ax25Decoder.decode(AgwpeFrame.read(peer.getInputStream()).ax25Bytes());
                if (sent.informationText().startsWith(":")) // local ACK may precede beacon
                    sent = Ax25Decoder.decode(AgwpeFrame.read(peer.getInputStream()).ax25Bytes());
                assertEquals("N1OWN-15", sent.source().toString());
                assertTrue(sent.informationText().startsWith("!"));
                await(()->session.tx.count()==1);
                assertEquals("Manual",session.tx.latest().reason());
                assertEquals(1,session.rx.count());
                assertEquals(2,session.snapshots().size());
                assertEquals(Integer.valueOf(40),session.findStation(sent.source()).motion().courseDegrees());
                int beforeEcho=monitor.snapshot().size();
                var echo=AprsReceiver.decodeTnc2(clock.instant(),"N1OWN-15>APZTKX,TCPIP*:"+sent.informationText());
                assertTrue(BeaconLog.position(echo));
                session.receive(2,echo);
                assertTrue(monitor.snapshot().size()>beforeEcho);
                assertEquals(1,session.rx.count());
                session.monitor().clear();assertEquals(1,session.tx.count());
                session.tx.delete(null);assertEquals(1,session.rx.count());assertEquals(2,session.snapshots().size());
                session.disconnectRf();
            }
        }
    }
}
