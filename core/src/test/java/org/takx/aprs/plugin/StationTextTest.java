package org.takx.aprs.plugin;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import org.junit.Test;
import org.takx.aprs.core.PositionBeacon.Coordinates;
import org.takx.aprs.receive.AprsReceiver;
import static org.junit.Assert.*;
import static org.takx.aprs.plugin.StationSettings.*;

public class StationTextTest {
    final Instant now=Instant.parse("2026-12-24T12:34:56Z");
    @Test public void ageAndLocalTime(){
        long[] offsets={-5,0,59,60,3599,3600,4980,90720};
        String[] expected={"0 sec","0 sec","59 sec","1 min","59 min","1 hr 0 min","1 hr 23 min","25 hr 12 min"};
        for(int i=0;i<offsets.length;i++)assertEquals(expected[i]+" ago",StationText.age(now.minusSeconds(offsets[i]),now));
        assertEquals("—",StationText.age(null,now));
        assertEquals(now.atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")),StationText.exact(now));
    }
    @Test public void stationRows(){
        var repo=Phase4DataTest.repositoryAt(now);
        repo.accept(AprsReceiver.decodeTnc2(now.minusSeconds(100),"Z1AAA>APRS:!4903.50N/07201.75W>"));
        repo.accept(AprsReceiver.decodeTnc2(now.minusSeconds(40),"A1AAA>APRS:!5003.50N/07201.75W>"));
        repo.accept(AprsReceiver.decodeTnc2(now.minusSeconds(5),"Z1AAA>APRS:>Hello"));
        var all=repo.snapshots(true);
        var pos=new Coordinates(49,-72);
        assertEquals(4,Sort.values().length);
        assertEquals(Sort.LAST_HEARD,defaults().sort());
        for(var sort:Sort.values()){
            var settings=new StationSettings(60,1440,false,true,sort,Units.MILES);
            var first=settings.rows(all,pos).get(0);
            assertEquals(sort==Sort.LAST_HEARD||sort==Sort.DISTANCE?"Z1AAA":"A1AAA",first.station().address().callsign());
        }
        var row=defaults().rows(all,pos).get(0);
        assertTrue(row.distance()>4 && row.distance()<5);
        assertTrue(StationText.summary(row,"RF",now,Units.MILES).startsWith("Heard 5 sec ago · "));
        assertTrue(defaults().distance(new Coordinates(50,-72),row.station())>60);
        assertEquals("Submitted 5 sec ago",StationText.summary(defaults().rows(all,null).get(0),"Submitted · RF",now,Units.MILES));
        assertEquals("",StationText.weather(row.station(),Units.MILES));
    }
    @Test public void weatherUnits(){
        var repo=Phase4DataTest.repositoryAt(now);
        repo.accept(Phase4DataTest.packet(now,"!4903.50N/07201.75W_220/004g005t081r000p000P123h84b10069"));
        var st=repo.snapshots(true).get(0);
        assertNull(st.motion().speedKnots());
        String text=StationText.weather(st,Units.MILES);
        for(String part:new String[]{"220° SW","4.6 mph","5.0 mph","81 °F","84%","1006.9 hPa","hour  0.00 in","24 hr  0.00 in","midnight  1.23 in"})
            assertTrue(text,text.contains(part));
        assertFalse(text.contains("Report time"));
        var later=Phase4DataTest.repositoryAt(now);
        later.accept(Phase4DataTest.packet(now.minusSeconds(30),"_10090556c180s003g005t081h84"));
        later.accept(Phase4DataTest.packet(now,"_10090557c180s003g005t082"));
        assertTrue(StationText.weather(later.snapshots(true).get(0),Units.MILES).contains("84% (earlier report)"));
    }
    @Test public void partialWeather(){
        var repo=Phase4DataTest.repositoryAt(now);
        repo.accept(Phase4DataTest.packet(now,"_10090556c...s004g...t-03h00b12"));
        var st=repo.snapshots(true).get(0);
        assertNull(defaults().distance(new Coordinates(49,-72),st));
        String text=StationText.weather(st,Units.MILES);
        assertTrue(text,text.contains("4.0 mph")&&text.contains("-3 °F")&&text.contains("100%")&&text.contains("10/09 05:56"));
        assertFalse(text.contains("Pressure")||text.contains("gust")||text.contains("Wind from"));
    }
}
