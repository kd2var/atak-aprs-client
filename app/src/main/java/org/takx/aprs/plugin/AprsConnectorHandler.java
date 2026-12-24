package org.takx.aprs.plugin;

import com.atakmap.android.chat.ChatManagerMapComponent;
import com.atakmap.android.contact.Contact;
import com.atakmap.android.contact.ContactConnectorManager;
import com.atakmap.android.contact.Contacts;
import com.atakmap.android.contact.GroupContact;
import com.atakmap.coremap.filesystem.FileSystemUtils;
import com.atakmap.coremap.log.Log;
import com.atakmap.lang.Objects;

public class AprsConnectorHandler extends
        ContactConnectorManager.ContactConnectorHandler {

    java.util.function.Consumer<String> opened=uid->{};
    private static final String TAG = "AprsConnectorHandler";

    @Override
    public boolean isSupported(String type) {
        return Objects.equals(
                AprsChatConnector.PLUGIN_CONNECTOR.getConnectionType(),
                type);
    }

    @Override
    public boolean hasFeature(ContactConnectorManager.ConnectorFeature feature) {
        return feature == ContactConnectorManager.ConnectorFeature.NotificationCount;
    }

    @Override
    public String getName() {
        return AprsChatConnector.CONNECTOR_TYPE;
    }

    @Override
    public String getDescription() {
        return "Connects APRS messages with ATAK Contacts and Chat";
    }

    @Override
    public Object getFeature(String connectorType,
                             ContactConnectorManager.ConnectorFeature feature,
                             String contactUID,
                             String connectorAddress) {

        if (contactUID!=null && contactUID.startsWith(ChatRoute.PREFIX) && feature == ContactConnectorManager.ConnectorFeature.NotificationCount) {
            Contact c = Contacts.getInstance().getContactByUuid(contactUID);
            if (c != null) {
                return c.getExtras().getInt("unreadMessageCount",0);
            }
        }

        return null;
    }

    @Override
    public boolean handleContact(String connectorType,
                                 String contactUID,
                                 String address) {

        if (!ChatRoute.ACTION.equals(address) || contactUID==null || !contactUID.startsWith(ChatRoute.PREFIX)
                || !(Contacts.getInstance().getContactByUuid(contactUID) instanceof AprsContact)) return false;

        if (!FileSystemUtils.isEmpty(contactUID)) {
            Log.d(TAG, "handleContact: " + contactUID + ", " + address);

            Contact list = Contacts.getInstance().getContactByUuid(contactUID);

            boolean editable = list == null
                    || list.getExtras().getBoolean(
                    "editable",
                    !(list instanceof GroupContact))
                    || list instanceof GroupContact
                    && !((GroupContact) list).getUnmodifiable();

            ChatManagerMapComponent.getInstance()
                    .openConversation(contactUID, editable);

            opened.accept(contactUID);

            return true;
        }

        Log.w(TAG, "Unable to handleContact: " + contactUID + ", " + address);
        return false;
    }
}
