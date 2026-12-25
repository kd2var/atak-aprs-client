package org.takx.aprs.plugin;

import org.takx.aprs.core.PositionBeacon.Coordinates;

/** All user speeds in mph. All elapsed times in milliseconds, independent of UTC. */
record SmartBeaconing(double slow, double fast, int slowSeconds, int fastSeconds,
                      double minTurn, double slope, int minTurnSeconds) {
    static final SmartBeaconing DEFAULT = new SmartBeaconing(5,60,900,120,10,240,15);
    SmartBeaconing {
        if (!(slow > 0 && slow < fast && fast <= 1000 && slowSeconds >= fastSeconds
                && fastSeconds >= 30 && slowSeconds <= 86400 && minTurn >= 0 && minTurn <= 180
                && slope >= 0 && slope <= 10000 && minTurnSeconds >= 5 && minTurnSeconds <= 86400))
            throw new IllegalArgumentException("Check speed, interval and corner settings");
    }
    static double migratedSlope(Double current, Float legacy){
        return current!=null ? current : legacy!=null ? legacy.doubleValue()*10 : DEFAULT.slope;
    }
    static int seconds(double minutes){
        if(!(minutes>=0.5 && minutes<=1440))throw new IllegalArgumentException("Interval must be 0.5–1440 minutes");
        return (int)Math.round(minutes*60);
    }
    record Fix(Coordinates position, long updated, double mph, double course, boolean live) {
        boolean fresh(long now) {
            return live && position!=null && (position.latitude()!=0 || position.longitude()!=0)
                    && updated>0 && now>=updated && now-updated<10000;
        }
        boolean movingData(){return Double.isFinite(mph) && mph>=0;}
        boolean courseValid(){return course>=0 && course<360;}
    }
    long interval(double mph){
        if (!Double.isFinite(mph) || mph<0) throw new IllegalArgumentException("Speed unavailable");
        if (mph<slow) return slowSeconds;
        return Math.max(fastSeconds, Math.min(slowSeconds,Math.round(fastSeconds*fast/mph)));
    }
    static double change(double a,double b){
        double diff=Math.abs(a-b)%360;
        return Math.min(diff,360-diff);
    }
    boolean due(Fix fix,long now,long last,double priorCourse){
        if(fix==null || !fix.fresh(now) || !fix.movingData() || now<last) return false;
        if(now-last>=1000*interval(fix.mph)) return true;
        return fix.mph>=slow && fix.courseValid() && Double.isFinite(priorCourse)
                && now-last>=minTurnSeconds*1000L
                && change(fix.course,priorCourse)>minTurn+slope/fix.mph;
    }
}
