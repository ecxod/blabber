package eu.siacs.conversations.reactions;

import static org.junit.Assert.*;
import android.app.Application;
import java.util.Arrays;
import java.util.Collections;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import eu.siacs.conversations.xml.Element;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=36,application=Application.class)
public class ReactionProtocolTest {
    private EmojiCatalog catalog(){return EmojiCatalog.get(RuntimeEnvironment.getApplication());}
    private Element packet(Element reactions){Element packet=new Element("message");packet.addChild(reactions);return packet;}
    @Test public void iphoneCompatiblePayloadRoundTripsAndDeduplicatesEmoji() {
        ReactionPayload update=new ReactionPayload("iphone-stanza",Arrays.asList("👍","❤️","👍"));
        ReactionPayload decoded=ReactionPayload.read(packet(update.element()),catalog());
        assertEquals("iphone-stanza",decoded.target); assertEquals(2,decoded.emojis.size());
        assertTrue(decoded.emojis.containsAll(Arrays.asList("👍","❤️")));
    }
    @Test public void emptySetRemovesReactionsButMalformedPayloadCannotEraseThem() {
        assertTrue(ReactionPayload.read(packet(new ReactionPayload("target",Collections.emptyList()).element()),catalog()).emojis.isEmpty());
        Element malformed=new ReactionPayload("target",Collections.emptyList()).element();
        malformed.addChild("reaction").setContent("hello");
        assertNull(ReactionPayload.read(packet(malformed),catalog()));
    }
    @Test public void duplicatesForeignNamespacesAndOversizedUpdatesAreRejected() {
        Element p=packet(new ReactionPayload("target",Collections.singletonList("👍")).element());
        p.addChild(new ReactionPayload("target",Collections.singletonList("❤️")).element());
        assertNull(ReactionPayload.read(p,catalog()));
        Element many=new ReactionPayload("target",Collections.emptyList()).element();
        for(int i=0;i<33;i++)many.addChild("reaction").setContent("👍");
        assertNull(ReactionPayload.read(packet(many),catalog()));
        Element foreign=new ReactionPayload("target",Collections.emptyList()).element();
        foreign.addChild("reaction","attacker:namespace").setContent("👍");
        assertNull(ReactionPayload.read(packet(foreign),catalog()));
    }
    @Test public void catalogSupportsCompleteSequencesAndGermanSearchOffline() {
        assertTrue(catalog().entries.size()>3500);
        for(String emoji:Arrays.asList("👍🏽","🇩🇪","👨‍👩‍👧‍👦","1️⃣"))assertTrue(emoji,catalog().contains(emoji));
        assertFalse(catalog().contains("👍👍")); assertFalse(catalog().contains("hello"));
        assertTrue(catalog().search("hund").stream().anyMatch(e->e.emoji.equals("🐶")));
    }
}
