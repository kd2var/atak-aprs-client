package org.takx.aprs.plugin;

import android.content.Context;
import android.os.SystemClock;
import com.atakmap.android.location.framework.LocationManager;
import org.takx.aprs.core.PositionBeacon.Coordinates;
import java.util.Locale;

final class Navigation {
    volatile String status="Waiting for live GPS";
    volatile String provider="";
    private SmartBeaconing.Fix unavailable(String why){status=why;return null;}
    SmartBeaconing.Fix read(Context context) {
        try {
            var source=LocationManager.getInstance().getPreferredLocationProvider();
            if(source==null||!source.getEnabled())return unavailable("No active GPS");
            provider=source.getUniqueIdentifier();
            var loc=source.getLastReportedLocation();
            if(loc==null||!loc.isValid()||loc.getPoint()==null||!loc.getPoint().isValid())
                return unavailable("No valid fix");
            var point=loc.getPoint();
            String type=source.getClass().getSimpleName();
            String metadata=(type+" "+source.getSource()+" "+source.getSourceCategory()+" "+provider+" "+
                    (loc.getDerivation()==null?"":loc.getDerivation().getHorizontalSource())).toLowerCase(Locale.ROOT);
            boolean internal=type.equals("InternalGPSLocationProvider");
            if(metadata.matches(".*(manual|simulat|historical|replay|fake|networklocationprovider).*")
                    ||!internal && !metadata.matches(".*(gps|gnss|nmea).*"))
                return unavailable("Position source not verified");
            long updated=source.getLastUpdated();
            long utc=loc.getLocationDerivedTime();
            if(utc>0 && Math.abs(System.currentTimeMillis()-utc)>15000)return unavailable("Stale GPS time");
            double speed=loc.getSpeed(),course=loc.getBearing();
            if(internal){
                // ATAK remains the position authority. Check Android provenance without starting GPS.
                var manager=context.getSystemService(android.location.LocationManager.class);
                var raw=manager.getLastKnownLocation(android.location.LocationManager.GPS_PROVIDER);
                if(raw==null||raw.isFromMockProvider()||Math.abs(raw.getElapsedRealtimeNanos()/1000000L-updated)>5000)
                    return unavailable("GPS source not confirmed");
                if(!raw.hasSpeed())speed=Double.NaN;
                course=raw.hasBearing()?raw.getBearing():Double.NaN;
            }else if(metadata.contains("mock")&&!metadata.contains("nmea")){
                return unavailable("External source needs verification");
            }
            var fix=new SmartBeaconing.Fix(new Coordinates(point.getLatitude(),point.getLongitude()),
                    updated,speed/0.44704,course,true);
            if(!fix.fresh(SystemClock.elapsedRealtime()))return unavailable("GPS expired");
            status=source.getTitle()+" · "+(fix.movingData()?Math.round(fix.mph())+" mph":"speed unknown")
                    +(Double.isFinite(point.getCE())?" · ±"+Math.round(point.getCE())+" m":"");
            return fix;
        }catch(RuntimeException ex){return unavailable("GPS unavailable");}
    }
}
