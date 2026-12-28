package org.takx.aprs.plugin;

import java.nio.file.Files;
import java.time.*;
import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;
import org.takx.aprs.core.*;
import org.takx.aprs.receive.AprsReceiver;
import static org.takx.aprs.plugin.Phase4DataTest.*;

public class CorrectiveTest {
    @Test public void defaultsAndMigration(){
        var smart=SmartBeaconing.DEFAULT;
        assertEquals(new SmartBeaconing(5,60,900,120,10,240,15),smart);
        assertEquals(260,SmartBeaconing.migratedSlope(null,26f),0);
        assertEquals(262.5,SmartBeaconing.migratedSlope(null,26.25f),0);
        assertEquals(262.5,SmartBeaconing.migratedSlope(262.5,26.25f),0);
        assertEquals(240,SmartBeaconing.migratedSlope(null,null),0);
        for(int n:new int[]{30,60,65,120,900,86400})assertEquals(n,SmartBeaconing.seconds(n/60d));
        assertEquals(900,smart.interval(5));assertEquals(720,smart.interval(10));assertEquals(120,smart.interval(60));
    }
    @Test public void successiveTurns(){
        var m=new MobileBeacon();var mode=MobileBeacon.Mode.SMART;var smart=SmartBeaconing.DEFAULT;
        m.submitted(1,MobileTest.at(1,30,359));
        assertFalse(m.due(mode,smart,30,MobileTest.at(15000,30,30),15000,true));
        assertFalse(m.due(mode,smart,30,MobileTest.at(15001,30,17),15001,true));
        var fix=MobileTest.at(15002,30,18);
        assertTrue(m.due(mode,smart,30,fix,15002,true));
        assertEquals("SmartBeaconing corner trigger",m.reason(mode,smart,fix,15002));
        m.submitted(15002,fix);
        assertFalse(m.due(mode,smart,30,MobileTest.at(30001,30,359),30001,true));
        assertTrue(m.due(mode,smart,30,MobileTest.at(30002,30,359),30002,true));
        assertFalse(fix.fresh(25002));
    }
    @Test public void iconIdentity(){
        Set<String> names=new HashSet<>();
        for(char table:new char[]{'/','\\'})for(char key='!';key<='~';key++){
            var symbol=new AprsDecoder.Symbol(table,key,null,table);
            assertTrue(names.add(SymbolPath.name(symbol)));
            for(String owner:new String[]{SymbolPath.SET,SymbolPath.IMPORT})
                assertEquals(symbol,SymbolPath.parse(owner+"/"+SymbolPath.group(symbol)+"/"+SymbolPath.name(symbol)));
        }
        assertEquals(188,names.size());
        assertEquals('>',SymbolPath.parse(SymbolPath.LEGACY+"/table0/symbol_29.png").code());
        assertNull(SymbolPath.parse(SymbolPath.LEGACY+"/table1/symbol_95.png"));
        assertEquals(Character.valueOf('7'),SymbolPath.parse(SymbolPath.SET+"/table1/table1_7_symbol_02.png").overlay());
        assertNull(SymbolPath.parse("other/table1/table1_symbol_02.png"));
        assertNull(SymbolPath.parse(SymbolPath.SET+"/table1/table0_symbol_02.png"));
        assertNull(SymbolPath.parse(SymbolPath.SET+"/table1/table1_symbol_94.png"));
    }
    @Test public void stationAttribution()throws Exception{
        var store=new StationStore(Files.createTempDirectory("cached").resolve("data"));
        var packet=packet(START,"!4903.50N/07201.75W>");
        var repo=repositoryAt(START);
        repo.accept(packet);
        store.save(repo.snapshots(true),Map.of(packet.source(),"AGWPE"));
        var via=new HashMap<Ax25Decoder.Address,String>();
        store.restore(repositoryAt(START),via);
        assertEquals("AGWPE",via.get(packet.source()));
    }
    @Test public void independentLogs()throws Exception{
        var file=Files.createTempDirectory("positions").resolve("rx");
        var log=new BeaconLog(file);log.limit(2);
        for(int i=0;i<3;i++)log.add(packet(START.plusSeconds(i),"!4903.50N/07201.75W>"),"RF","Position");
        assertEquals(2,log.snapshot().size());log.delete(log.latest());log.save();
        var next=new BeaconLog(file);next.restore();assertEquals(3,next.count());assertEquals(1,next.snapshot().size());
        next.delete(null);next.save();var last=new BeaconLog(file);last.restore();assertNull(last.latest());
    }
    @Test public void localEntityRemoval()throws Exception{
        var file=Files.createTempDirectory("items").resolve("items");
        var clock=Clock.fixed(START,ZoneOffset.UTC);
        var store=new EntityStore(file,clock);
        store.accept(packet(START,";LEADER   *092345z4903.50N/07201.75W>"));
        store.persist();store.forget(store.active().get(0));store.persist();
        var next=new EntityStore(file,clock);next.restore();assertTrue(next.active().isEmpty());
    }
    @Test public void readSurvivesExpirationAndDeletion()throws Exception{
        var path=Files.createTempDirectory("read").resolve("data");
        var clock=Clock.fixed(START,ZoneOffset.UTC);
        var service=new MessageService(path,clock);
        var route=new BeaconSettings("N1OWN",15,false,600,'/','>',null,"","APZTKX","").content();
        var packet=packet(START,":N1OWN-15 :Hello{1");
        service.receive(packet,route);service.receive(packet,route);
        assertEquals(1,service.history().size());assertTrue(service.history().get(0).unread());
        service.markRead(service.history());
        var next=new MessageService(path,Clock.offset(clock,Duration.ofDays(2)));next.restore();
        assertFalse(next.history().get(0).unread());
        next.deleteConversation(packet.source());
        var last=new MessageService(path,clock);last.restore();assertTrue(last.history().isEmpty());
    }
    @Test public void visibilityDoesNotExpire() {
        var repo=repositoryAt(START.plusSeconds(4000));
        repo.accept(packet(START,"!4903.50N/07201.75W>"));
        var options=StationSettings.defaults();
        assertEquals(60,options.staleMinutes());
        assertEquals(1440,options.retentionMinutes());
        repo.setRetention(options.staleAfter(),options.expireAfter());
        var entries=repo.snapshots(true);
        assertTrue(options.onMap(entries).isEmpty());assertEquals(1,options.rows(entries,null).size());
        repo.accept(packet(START.plusSeconds(4000),"!4903.51N/07201.75W>"));
        assertEquals(1,options.onMap(repo.snapshots(true)).size());
    }
    @Test public void staleMapDefaultAndSavedOverrides()throws Exception{
        var file=Files.createTempDirectory("station-display").resolve("station-display.properties");
        assertTrue(StationSettings.load(file).hideStaleMap());
        Files.writeString(file, "staleMinutes=45\n");
        var partial=StationSettings.load(file);
        assertTrue(partial.hideStaleMap());
        assertEquals(45,partial.staleMinutes());
        for(boolean hide:new boolean[]{false,true}){
            var settings=new StationSettings(45,1440,hide,true,partial.sort(),partial.units());
            settings.save(file);
            assertEquals(settings,StationSettings.load(file));
        }
    }
    @Test public void groupReadAndDeletion()throws Exception{
        var path=Files.createTempDirectory("groups").resolve("data");
        var store=new BroadcastStore(path,Clock.systemUTC());store.restore();
        var message=new BroadcastStore.GroupMessage("CQ","N1ABC","Hello","1",Instant.now(),false);
        store.groupMessage(message);store.groupMessage(message);
        assertEquals(1,store.snapshot().history().size());
        store.markGroupsRead(store.snapshot().history());assertFalse(store.snapshot().history().get(0).unread());
        store.deleteGroupHistory("CQ");
        var restored=new BroadcastStore(path,Clock.systemUTC());restored.restore();
        assertTrue(restored.snapshot().history().isEmpty());assertTrue(restored.snapshot().groups().get("CQ"));
    }
    @Test public void motionAndPath(){
        var content=new BeaconSettings("N1OWN",1,false,600,'/','>',null,"Test","APZTKX","").content();
        var b=PositionBeacon.encode(content,new PositionBeacon.Coordinates(1,2));
        assertSame(b,b.withMotion(Double.NaN,30));
        var sent=AprsReceiver.decode(START,0,b.withMotion(10,0).frame());
        assertEquals(Integer.valueOf(360),sent.report().position().courseDegrees());
        assertEquals(9,sent.report().position().speedKnots(),0);assertEquals("Test",sent.comment());
        assertEquals("KD2VAR-10*,WIDE2-1",PacketMonitor.path(AprsReceiver.decodeTnc2(START,
                "N1OWN>APRS,KD2VAR-10*,WIDE2-1:"+b.information())));
    }
}
