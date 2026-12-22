package eu.siacs.conversations.utils;

import static org.junit.Assert.*;

import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import eu.siacs.conversations.Config;
import java.util.List;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

@RunWith(RobolectricTestRunner.class)
@org.robolectric.annotation.Config(sdk = 36)
public class XmppInviteLinkTest {
    @Test public void generatedContactLinkOpensTheSameAccount() {
        XmppUri link = new XmppUri(Config.inviteUserURL + XmppUri.lameUrlEncode("alice@example.org"));
        assertEquals("https://xmpp.de/i/", Config.inviteUserURL);
        assertEquals("alice@example.org", link.getJid().toEscapedString());
        assertFalse(link.isAction(XmppUri.ACTION_JOIN));
    }

    @Test public void generatedGroupLinkRetainsJoinAction() {
        XmppUri link = new XmppUri(Config.inviteMUCURL + "lobby@conference.example.org");
        assertEquals("https://xmpp.de/j/", Config.inviteMUCURL);
        assertEquals("lobby@conference.example.org", link.getJid().toEscapedString());
        assertTrue(link.isAction(XmppUri.ACTION_JOIN));
    }

    @Test public void splitAddressesAndEscapedCharactersSurvive() {
        assertEquals("alice@example.org", new XmppUri("https://xmpp.de/i/alice/example.org").getJid().toEscapedString());
        String address = "alice%#@example.org";
        assertEquals(address, new XmppUri(Config.inviteUserURL + XmppUri.lameUrlEncode(address)).getJid().toEscapedString());
    }

    @Test public void invitationParametersSurviveDomainChange() {
        XmppUri link = new XmppUri("https://xmpp.de/i/alice@example.org?omemo-sid-7=abcd&omemo-sid-8=1234");
        assertEquals(2, link.getFingerprints().size());
        assertEquals("abcd", link.getFingerprints().get(0).fingerprint);
        assertEquals(7, link.getFingerprints().get(0).deviceId);
        assertEquals("1234", link.getFingerprints().get(1).fingerprint);
    }

    @Test public void unrelatedWebPagesAndOtherHostsAreNotInvitations() {
        for (String url : new String[]{"https://xmpp.de/android/datenschutz", "https://xmpp.de/other/alice@example.org",
                "https://blabber.im/i/alice@example.org", "https://xmpp.de.example.org/i/alice@example.org",
                "http://xmpp.de/i/alice@example.org", "https://xmpp.de/i/"}) {
            assertNull(url, new XmppUri(url).getJid());
        }
    }

    @Test public void ordinaryXmppLinksStillWork() {
        XmppUri link = new XmppUri("xmpp:lobby@conference.example.org?join");
        assertEquals("lobby@conference.example.org", link.getJid().toEscapedString());
        assertTrue(link.isAction(XmppUri.ACTION_JOIN));
    }

    private boolean resolvesToBlabber(String url) {
        Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
        intent.addCategory(Intent.CATEGORY_BROWSABLE);
        intent.setPackage(RuntimeEnvironment.getApplication().getPackageName());
        List<ResolveInfo> matches = RuntimeEnvironment.getApplication().getPackageManager()
                .queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY);
        return matches.stream().anyMatch(match -> match.activityInfo.name.endsWith(".UriHandlerActivity"));
    }

    @Test public void manifestRoutesOnlyOurInvitationPaths() {
        assertTrue(resolvesToBlabber("https://xmpp.de/i/alice@example.org"));
        assertTrue(resolvesToBlabber("https://xmpp.de/j/lobby@conference.example.org"));
        assertFalse(resolvesToBlabber("https://xmpp.de/android/datenschutz"));
        assertFalse(resolvesToBlabber("https://blabber.im/i/alice@example.org"));
    }
}
