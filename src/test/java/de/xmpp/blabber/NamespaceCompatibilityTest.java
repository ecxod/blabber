package de.xmpp.blabber;

import static org.junit.Assert.*;
import java.io.File;
import javax.xml.parsers.DocumentBuilderFactory;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;
import de.xmpp.blabber.crypto.axolotl.AxolotlService;
import de.xmpp.blabber.entities.Message;
import de.xmpp.blabber.ui.ConversationsActivity;

@RunWith(RobolectricTestRunner.class)
@Config(sdk={23,36})
public class NamespaceCompatibilityTest {
    @Test public void persistedAndWireIdentifiersSurvivePackageMove() {
        assertEquals("eu.siacs.conversations.axolotl",AxolotlService.PEP_PREFIX);
        assertEquals("eu.siacs.conversations.cancelled",Message.ERROR_MESSAGE_CANCELLED);
        assertEquals("eu.siacs.conversations.message_deleted",Message.DELETED_MESSAGE_BODY);
        assertEquals("eu.siacs.conversations.VIEW",ConversationsActivity.ACTION_VIEW_CONVERSATION);
        assertEquals("eu.siacs.conversations.download_uuid",ConversationsActivity.EXTRA_DOWNLOAD_UUID);
    }
    @Test public void legacyActivityEntriesResolveToBlabberClassesWithoutUriFilters() throws Exception {
        DocumentBuilderFactory factory=DocumentBuilderFactory.newInstance();factory.setNamespaceAware(true);
        NodeList aliases=factory.newDocumentBuilder().parse(new File("src/main/AndroidManifest.xml")).getElementsByTagName("activity-alias");
        int checked=0;String ns="http://schemas.android.com/apk/res/android";
        for(int i=0;i<aliases.getLength();i++) {
            Element alias=(Element)aliases.item(i);
            if(!alias.getAttributeNS(ns,"name").startsWith("eu.siacs.conversations."))continue;
            String target=alias.getAttributeNS(ns,"targetActivity");assertTrue(target.startsWith("de.xmpp.blabber."));
            Class.forName(target,false,getClass().getClassLoader());
            assertEquals(0,alias.getElementsByTagName("intent-filter").getLength());checked++;
        }
        assertTrue(checked>0);
    }
    @Test public void generatedNamespaceAndLegacyAlarmEntriesUseBlabberImplementations() throws Exception {
        assertEquals("de.xmpp.blabber",BuildConfig.class.getPackage().getName());
        assertEquals(de.xmpp.blabber.services.EventReceiver.class,Class.forName("eu.siacs.conversations.services.EventReceiver").getSuperclass());
        assertEquals(de.xmpp.blabber.services.AlarmReceiver.class,Class.forName("eu.siacs.conversations.services.AlarmReceiver").getSuperclass());
    }
}
