package org.takx.aprs.plugin;

import org.takx.aprs.plugin.SmartBeaconing.Fix;

/** One timer and course reference shared across eligible publication links. */
final class MobileBeacon {
    enum Mode { MANUAL, FIXED, SMART }
    private long last=-1;
    private double course=Double.NaN;

    synchronized void reset(){last=-1;course=Double.NaN;}
    synchronized void submitted(long now,Fix position){
        last=now;
        course=position.courseValid() && position.movingData() && position.mph()>0 ? position.course() : Double.NaN;
    }
    synchronized String reason(Mode mode,SmartBeaconing smart,Fix fix,long now){
        if(last<0)return "Initial "+mode;
        if(mode==Mode.FIXED)return "Fixed interval";
        if(now-last<1000L*smart.interval(fix.mph()))return "SmartBeaconing corner trigger";
        return fix.mph()<smart.slow()?"SmartBeaconing slow interval":"SmartBeaconing speed interval";
    }
    synchronized boolean due(Mode mode,SmartBeaconing smart,int fixed,Fix fix,long now,boolean ready){
        if(mode==Mode.MANUAL){reset();return false;}
        // Link recovery and GPS gaps do not start a new tracking session.
        if(!ready || fix==null || !fix.fresh(now))return false;
        if(last<0)return true;
        // A stationary start may have no bearing until the vehicle moves.
        if(mode==Mode.SMART && !Double.isFinite(course) && fix.courseValid()
                && fix.movingData() && fix.mph()>0)course=fix.course();
        return mode==Mode.FIXED ? now-last>=1000L*fixed : smart.due(fix,now,last,course);
    }
}
