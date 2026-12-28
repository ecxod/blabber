package de.xmpp.blabber.ui;

import static org.junit.Assert.*;
import android.os.Looper;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import de.xmpp.blabber.entities.Account;
import de.xmpp.blabber.entities.Contact;
import de.xmpp.blabber.entities.Presence;
import de.xmpp.blabber.ui.util.ContactClientVersions;
import de.xmpp.blabber.xml.Element;
import de.xmpp.blabber.xmpp.Jid;
import de.xmpp.blabber.xmpp.stanzas.IqPacket;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = {23, 36}, application = android.app.Application.class, qualifiers = "en")
public class ContactClientVersionsTest {
    TextView output;
    ContactClientVersions versions;
    Contact contact;
    List<Jid> targets;
    List<ContactClientVersions.Reply> replies;
    ContactClientVersions.Requests requests;
    @Before public void setup() {
        output = new TextView(RuntimeEnvironment.getApplication());
        versions = new ContactClientVersions(output);
        contact = new Account(Jid.of("own@example.invalid"), "").getRoster().getContact(Jid.of("peer@example.invalid"));
        targets = new ArrayList<>(); replies = new ArrayList<>();
        requests = (target, reply) -> { targets.add(target); replies.add(reply); };
    }
    @After public void cleanup() { versions.close(); }
    void device(String resource, String capabilityVersion) {
        Element caps = new Element("c"); caps.setAttribute("ver", capabilityVersion); caps.setAttribute("hash", "sha-1");
        contact.updatePresence(resource, Presence.parse("chat", caps, null));
    }
    IqPacket response(String app, String version) {
        IqPacket result = new IqPacket(IqPacket.TYPE.RESULT);
        Element query = result.addChild("query", ContactClientVersions.NAMESPACE);
        query.addChild("name").setContent(app);
        if (version != null) query.addChild("version").setContent(version);
        query.addChild("os").setContent("Ignored OS details");
        return result;
    }
    void receive(int index, String app, String version) { replies.get(index).received(response(app,version)); Shadows.shadowOf(Looper.getMainLooper()).idle(); }

    @Test public void showsTheActualVersionForEachDeviceAndDoesNotRepeatPendingRequests() {
        device("phone","one");device("tablet","two");
        versions.show(contact,true,requests);versions.show(contact,true,requests);
        assertEquals(2,targets.size());
        assertEquals(Jid.of("peer@example.invalid/phone"),targets.get(0));
        assertEquals(Jid.of("peer@example.invalid/tablet"),targets.get(1));
        IqPacket request = ContactClientVersions.request(targets.get(0));
        assertEquals(IqPacket.TYPE.GET,request.getType());
        assertEquals(targets.get(0),request.getTo());
        assertNotNull(request.findChild("query",ContactClientVersions.NAMESPACE));
        receive(1,"Blabber","7.7.0");receive(0,"Blabber","3.1.18-rc.10");
        String text=output.getText().toString();
        assertTrue(text.contains("Blabber 3.1.18-rc.10\nphone"));
        assertTrue(text.contains("Blabber 7.7.0\ntablet"));
        assertFalse(text.contains("Ignored OS"));
    }
    @Test public void missingOrErrorVersionResponsesNeverInventAVersion() {
        assertNull(ContactClientVersions.version(response("Blabber",null)));
        assertNull(ContactClientVersions.version(new IqPacket(IqPacket.TYPE.ERROR)));
        device("phone","one");versions.show(contact,true,requests);receive(0,"Blabber",null);
        assertEquals("Version not provided",output.getText().toString());
    }
    @Test public void ignoresResponsesFromReplacedOrRemovedDevices() {
        device("phone","one");versions.show(contact,true,requests);
        device("phone","upgraded");versions.show(contact,true,requests);
        receive(1,"Blabber","new");receive(0,"Blabber","old");
        assertEquals("Blabber new",output.getText().toString());
        contact.removePresence("phone");versions.show(contact,true,requests);
        receive(1,"Blabber","late");
        assertFalse(output.getText().toString().contains("late"));
    }
    @Test public void offlineProfilesDoNotSendQueriesAndDoNotShowAStaleVersion() {
        device("phone","one");versions.show(contact,true,requests);receive(0,"Blabber","1.0");
        versions.show(contact,false,requests);
        assertEquals(1,targets.size());
        assertEquals("Version available when the contact is online",output.getText().toString());
    }
    @Test public void aSilentDeviceTimesOutWithoutRepeatedRequestsAndClosingStopsLateUpdates() {
        device("phone","one");versions.show(contact,true,requests);
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(16,TimeUnit.SECONDS);
        assertEquals("Version not provided",output.getText().toString());
        versions.show(contact,true,requests);assertEquals(1,targets.size());
        versions.close();receive(0,"Blabber","late");
        assertEquals("Version not provided",output.getText().toString());
    }
    @Test public void versionLabelsPreserveUnicodeAndKeepRemoteControlCharactersOutOfTheLayout() {
        assertEquals("Blabber Grüße 3.1.18", ContactClientVersions.version(response("Blabber Grüße","3.1.18")));
        String label=ContactClientVersions.version(response("Client\nName\u202e","2.0"));
        assertFalse(label.contains("\n"));assertFalse(label.contains("\u202e"));
    }
}
