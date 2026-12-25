package org.takx.aprs.plugin;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import org.takx.aprs.station.StationRepository.Station;
import static org.takx.aprs.receive.PacketEvent.WeatherField.*;

final class StationText {
    private static final DateTimeFormatter LOCAL=DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss",Locale.ROOT);
    private static final String[] COMPASS={"N","NNE","NE","ENE","E","ESE","SE","SSE",
            "S","SSW","SW","WSW","W","WNW","NW","NNW"};

    static String exact(Instant time){
        return time==null?"—":LOCAL.withZone(ZoneId.systemDefault()).format(time);
    }

    static String age(Instant last,Instant now){
        if(last==null)return "—";
        long seconds=Math.max(0,java.time.Duration.between(last,now).getSeconds());
        if(seconds<60)return seconds+" sec ago";
        long minutes=seconds/60;
        return (minutes<60?"":minutes/60+" hr ")+minutes%60+" min ago";
    }

    static String summary(StationSettings.Row row,String via,Instant now,StationSettings.Units units){
        String action=via.startsWith("Submitted")?"Submitted ":"Heard ";
        Double distance=row.distance();
        return action+age(row.station().lastHeard(),now)+(distance==null||!Double.isFinite(distance)?"":
                String.format(Locale.ROOT," · %.1f %s",distance,units));
    }

    // Keep partial APRS timestamps partial. No inferred reception date.
    private static String observation(String time){
        if(time.length()==8)return time.substring(0,2)+"/"+time.substring(2,4)+" "+
                time.substring(4,6)+":"+time.substring(6)+" UTC";
        if(time.length()!=7)return time;
        if(time.endsWith("h"))return time.substring(0,2)+":"+time.substring(2,4)+":"+time.substring(4,6)+" UTC";
        return "day "+time.substring(0,2)+" "+time.substring(2,4)+":"+time.substring(4,6)
                +(time.endsWith("/")?" local":" UTC");
    }

    static String weather(Station station,StationSettings.Units units){
        var fields=station.weather();
        if(fields.isEmpty())return "";
        var out=new StringBuilder("\n\nWeather");
        var timing=station.weatherTiming();
        String time=timing.transmittedTimestamp();
        if(time!=null)out.append("\nReport time  ").append(observation(time));
        for(var field:org.takx.aprs.receive.PacketEvent.WeatherField.values()){
            String raw=fields.get(field);
            if(raw==null||field==WIND_SPEED_UNIT)continue;
            try{
                double value=Double.parseDouble(raw);
                if(!Double.isFinite(value))continue;
                int n=(int)value;
                String line=switch(field){
                    case TEMPERATURE -> "Temperature  "+n+" °F";
                    case HUMIDITY -> "Relative humidity  "+(n==0?100:n)+"%";
                    case WIND_DIRECTION -> "Wind from  "+n+"° "+COMPASS[Math.floorMod((int)Math.round(value/22.5),16)];
                    case WIND_SPEED -> "Wind speed  "+units.formatSpeed("mph".equals(fields.get(WIND_SPEED_UNIT))?value/1.150779:value);
                    case WIND_GUST -> "Wind gust  "+units.formatSpeed(value/1.150779);
                    case BAROMETER -> String.format(Locale.ROOT,"Pressure  %.1f hPa",value/10);
                    case RAIN_1_HOUR -> rain("past hour",value);
                    case RAIN_24_HOURS -> rain("past 24 hr",value);
                    case RAIN_SINCE_MIDNIGHT -> rain("since midnight",value);
                    case LUMINOSITY -> "Luminosity  "+n+" W/m²";
                    case SNOW_24_HOURS -> "Snow (24 hr)  "+n+" in";
                    case RAW_RAIN_COUNTER -> "Rain counter  "+raw;
                    default -> null;
                };
                if(line!=null){
                    out.append('\n').append(line);
                    var received=timing.fieldTimes().get(field);
                    if(received!=null && !received.equals(timing.lastReceivedAt()))out.append(" (earlier report)");
                }
            }catch(NumberFormatException ignored){}
        }
        return out.toString();
    }

    private static String rain(String period,double value){
        return String.format(Locale.ROOT,"Rain %s  %.2f in",period,value/100);
    }
}
