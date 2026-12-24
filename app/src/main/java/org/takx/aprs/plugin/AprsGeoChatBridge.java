package org.takx.aprs.plugin;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.util.Log;

import com.atakmap.android.chat.ChatDatabase;
import com.atakmap.android.contact.ContactPresenceDropdown;
import com.atakmap.android.contact.Contacts;
import com.atakmap.android.contact.IndividualContact;
import com.atakmap.android.ipc.AtakBroadcast;
import com.atakmap.android.maps.MapView;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import gov.tak.api.cot.CoordinatedTime;

public class AprsGeoChatBridge {

    private static final String TAG = "APRSGEOCHAT";

    private final Context context;
    private final ChatDatabase chatDb;
    private final Map<String, IndividualContact> aprsContacts = new HashMap<>();

    public AprsGeoChatBridge(Context context) {
        this.context = context;
        this.chatDb = ChatDatabase.getInstance(null);
    }

    public synchronized IndividualContact getOrCreateAprsContact(String callsign) {
    if (callsign == null || callsign.trim().isEmpty())
        return null;

    callsign = callsign.trim().toUpperCase(java.util.Locale.ROOT);

    IndividualContact contact = aprsContacts.get(callsign);

    /*
     * ATAK may remove the contact when its associated station becomes stale,
     * while this bridge still has the old contact cached. Check ATAK's live
     * contact registry instead of trusting the cache alone.
     */
    if (contact == null
            || Contacts.getInstance().getContactByUuid(contact.getUid()) == null) {

        contact = new AprsContact(callsign);
        aprsContacts.put(callsign, contact);
        Contacts.getInstance().addContact(contact);
    }

    return contact;
    }

     public synchronized void forgetAprsContact(String callsign) {
    if (callsign == null || callsign.trim().isEmpty())
        return;

    callsign = callsign.trim().toUpperCase(java.util.Locale.ROOT);
    aprsContacts.remove(callsign);
    }

    public void receiveAprsMessage(String source, String body, boolean notify, boolean visible) {

        IndividualContact contact = getOrCreateAprsContact(source);

        if (contact == null)
            return;

        var self = MapView.getMapView().getSelfMarker();
        if (self == null) return;
        String selfUid = self.getUID();
        String messageId = UUID.randomUUID().toString();

        CoordinatedTime now = new CoordinatedTime();

        Bundle messageBundle = new Bundle();
        messageBundle.putString("conversationId", contact.getUid());
        messageBundle.putString("messageId", messageId);
        messageBundle.putStringArray("destinations", new String[]{selfUid});
        messageBundle.putString("parent", "RootContactGroup");
        messageBundle.putString("status", "NONE");
        messageBundle.putString("conversationName", contact.getName());
        messageBundle.putString("uid", selfUid);
        messageBundle.putString("senderUid", contact.getUid());
        messageBundle.putString("message", body);
        messageBundle.putLong("sentTime", now.getMilliseconds());
        messageBundle.putString("senderCallsign", contact.getTitle());

        chatDb.addChat(messageBundle);

        if(!notify&&!visible){
            contact.setUnreadCount(contact.getUnreadCount()+1);
            Contacts.getInstance().updateTotalUnreadCount();
            return;
        }
        Intent gotNewChat = new Intent();
        gotNewChat.setAction("com.atakmap.android.chat.NEW_CHAT_MESSAGE");
        gotNewChat.putExtra("id", messageBundle.getLong("id"));
        gotNewChat.putExtra("groupId", messageBundle.getLong("groupId"));
        gotNewChat.putExtra("conversationId", messageBundle.getString("conversationId"));

        AtakBroadcast.getInstance().sendBroadcast(gotNewChat);
        AtakBroadcast.getInstance().sendBroadcast(
                new Intent(ContactPresenceDropdown.REFRESH_LIST));

    }
    synchronized boolean owns(String uid) {
        if(uid==null || !uid.startsWith(ChatRoute.PREFIX))return false;
        var actual=Contacts.getInstance().getContactByUuid(uid);
        return actual instanceof AprsContact && actual==aprsContacts.get(uid.substring(ChatRoute.PREFIX.length()));
    }
    synchronized void close(){
        for(var c:aprsContacts.values())if(owns(c.getUid()))Contacts.getInstance().removeContact(c);
        aprsContacts.clear();
    }
}
