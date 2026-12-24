package org.takx.aprs.plugin;

import org.takx.aprs.plugin.SmartBeaconing.Fix;

/** One timer and course reference shared across eligible publication links. */
final class MobileBeacon {
    enum Mode { MANUAL, FIXED, SMART }
    private long last=-1;
    private double course=Double.NaN;
    private boolean lost;
    synchronized void reset(){last=-1;course=Double.NaN;lost=false;}
    synchronized void submitted(long now,Fix position){
        last=now;
        course=position.courseValid() && position.movingData() && position.mph()>0 ? position.course() : Double.NaN;
    }
    synchronized String reason(Mode mode,SmartBeaconing smart,Fix fix,long now){
        if(mode==Mode.FIXED)return "Fixed interval";
        if(now-last<1000L*smart.interval(fix.mph()))return "SmartBeaconing corner trigger";
        return fix.mph()<smart.slow()?"SmartBeaconing slow interval":"SmartBeaconing speed interval";
    }
    synchronized boolean due(Mode mode,SmartBeaconing smart,int fixed,Fix fix,long now,boolean ready){
        if(!ready || mode==Mode.MANUAL){reset();return false;}
        if(fix==null||!fix.fresh(now)||mode==Mode.SMART&&!fix.movingData()){
            course=Double.NaN; lost=true; return false;
        }
        if(last<0||lost){last=now;lost=false;return false;}
        return mode==Mode.FIXED ? now-last>=1000L*fixed : smart.due(fix,now,last,course);
    }
}
