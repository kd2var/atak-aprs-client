package org.takx.aprs;
public final class Log {
    private final java.util.logging.Logger logger;
    public Log(String name){logger=java.util.logging.Logger.getLogger(name);}
    public void log(java.util.logging.Level level,String message,Object... args){
        if(args.length==1 && args[0] instanceof Throwable t) logger.log(level,message,t);
        else logger.log(level,message,args);
    }
}
