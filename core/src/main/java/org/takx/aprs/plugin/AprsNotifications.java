package org.takx.aprs.plugin;
import java.time.Instant;
import java.nio.file.Path;
import java.util.function.Consumer;

final class AprsNotifications {
    enum Category { PERSONAL, GROUP, BULLETIN }
    record Alert(Category category, String sender, String address, String text, Instant time, String number) {
        Alert(Category c,String s,String a,String t,Instant i){this(c,s,a,t,i,null);}
    }
    volatile Consumer<Alert> listener;
    AprsNotifications(Path ignored) {}
    void accepted(Alert value) {
        var handler=listener;
        if(handler!=null) handler.accept(value);
    }
    void close(){listener=null;}
}
