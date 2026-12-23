package org.takx.aprs.plugin;
import java.util.regex.Pattern;
final class VoiceFrequency {
    private static final Pattern TOKEN=Pattern.compile("^([0-9]{3}\\.[0-9]{3})MHz(?=\\s|$)",Pattern.CASE_INSENSITIVE);
    static String read(String comment){
        var match=TOKEN.matcher(comment==null?"":comment);
        return match.find() && !match.group(1).equals("000.000") ? match.group(1) : "";
    }
    static String encode(String mhz,String comment){
        String field=mhz.trim();
        if(!field.isEmpty()){
            if(!field.matches("[0-9]{3}\\.[0-9]{3}")||field.equals("000.000"))
                throw new IllegalArgumentException("Use a frequency such as 146.520");
            if(!read(comment).isEmpty()) throw new IllegalArgumentException("Remove the frequency from the comment first");
            comment=field+"MHz"+(comment.isEmpty()?"":" "+comment);
        }
        if(!comment.matches("[ -~]{0,43}")) throw new IllegalArgumentException("Combined comment must fit 43 printable ASCII characters");
        return comment;
    }
}
