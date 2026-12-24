package org.takx.aprs.plugin;
import org.takx.aprs.core.Ax25Decoder.Address;
import org.takx.aprs.core.AprsMessage;
final class ChatRoute {
    static final String ACTION="com.kd2var.atak.aprsclient.SEND_CHAT";
    static final String GROUP="GROUP.";
    static final String PREFIX="kd2var.aprsclient.station.";
    // The ATAK 5.6 SDK SMS example supplies destinations, while some bundles also
    // include conversationId. Reject groups, conflicts and every display-name fallback.
    static String target(String conversation, String[] destinations){
        if(destinations==null||destinations.length!=1||destinations[0]==null||!destinations[0].startsWith(PREFIX))return null;
        return conversation==null||conversation.equals(destinations[0]) ? destinations[0] : null;
    }
    static Address resolve(String action,String uid,String ownedUid){
        if(!ACTION.equals(action)||uid==null||!uid.startsWith(PREFIX)||!uid.equals(ownedUid))
            throw new IllegalArgumentException("Not a registered APRS conversation");
        var address=AprsMessage.stationAddress(uid.substring(PREFIX.length()));
        if(!uid.equals(PREFIX+address)) throw new IllegalArgumentException("Non-canonical station");
        return address;
    }
    static String delivery(MessageService.Entry e){
        return e.sender()+" → "+e.recipient()+"  "+e.status()+"\n"+e.text();
    }
}
