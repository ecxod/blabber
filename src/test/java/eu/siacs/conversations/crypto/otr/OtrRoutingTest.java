package eu.siacs.conversations.crypto.otr;

import static org.junit.Assert.*;
import android.app.Application;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import eu.siacs.conversations.entities.Account;
import eu.siacs.conversations.entities.Conversation;
import eu.siacs.conversations.entities.Message;
import eu.siacs.conversations.reactions.ReactionManager;
import eu.siacs.conversations.services.XmppConnectionService;
import eu.siacs.conversations.xmpp.Jid;
import eu.siacs.conversations.xmpp.stanzas.MessagePacket;

@RunWith(RobolectricTestRunner.class)
@Config(sdk={23,36},application=Application.class)
public class OtrRoutingTest {
    private Account account() {return new Account(Jid.of("alice@example.org"),"");}
    private MessagePacket packet() {
        MessagePacket packet=new MessagePacket();packet.setType(MessagePacket.TYPE_CHAT);
        packet.setFrom(Jid.of("bob@example.org/Desktop"));packet.setTo(Jid.of("alice@example.org/Android"));packet.setBody("?OTRv23?");return packet;
    }
    @Test public void archiveCarbonsGroupsAndBareSendersDoNotStartSessions() {
        XmppConnectionService backend=Robolectric.buildService(XmppConnectionService.class).get();
        OtrService otr=new OtrService(backend);
        Account account=account();
        try {
            assertTrue(otr.receive(account,packet(),true));
            MessagePacket group=packet();group.setType(MessagePacket.TYPE_GROUPCHAT);assertTrue(otr.receive(account,group,false));
            MessagePacket bare=packet();bare.setFrom(Jid.of("bob@example.org"));assertTrue(otr.receive(account,bare,false));
            MessagePacket wrong=packet();wrong.setTo(Jid.of("charlie@example.org"));assertTrue(otr.receive(account,wrong,false));
            MessagePacket delayed=packet();delayed.addChild("delay","urn:xmpp:delay");assertTrue(otr.receive(account,delayed,false));
            Conversation conversation=new Conversation("Bob",account,Jid.of("bob@example.org"),Conversation.MODE_SINGLE);
            assertFalse(otr.snapshot(conversation).secure);assertFalse(otr.snapshot(conversation).verified);
        } finally {otr.shutdown();}
    }
    @Test public void ordinaryTextIsNeverLabeledAsAnOtrFrame() {
        assertFalse(OtrService.protocol("hello"));assertFalse(OtrService.protocol(null));
        assertFalse(OtrService.protocol("prefix ?OTR:example."));
        assertTrue(OtrService.protocol("?OTRv23?"));assertTrue(OtrService.protocol("?OTR:payload."));
        assertTrue(OtrService.protocol("?OTR|01234567|89abcdef,1,2,part,"));
    }
    @Test public void manualFingerprintTrustIsScopedToAccountAndPeer() throws Exception {
        OtrIdentityStore store=new OtrIdentityStore(RuntimeEnvironment.getApplication());
        Account first=account(),second=account();String fingerprint="0123456789ABCDEF0123456789ABCDEF01234567";
        assertFalse(store.trusted(first,"bob@example.org",fingerprint));
        store.trust(first,"bob@example.org",fingerprint);
        assertTrue(store.trusted(first,"bob@example.org",fingerprint));
        assertFalse(store.trusted(second,"bob@example.org",fingerprint));
        assertFalse(store.trusted(first,"charlie@example.org",fingerprint));
        assertFalse(store.trusted(first,"bob@example.org","1111111111111111111111111111111111111111"));
    }
    @Test public void encryptedModesDoNotSendUnprotectedReactionExtensions() {
        Account account=account();Conversation conversation=new Conversation("Bob",account,Jid.of("bob@example.org"),Conversation.MODE_SINGLE);
        for(int encryption:new int[]{Message.ENCRYPTION_OTR,Message.ENCRYPTION_OX,Message.ENCRYPTION_OX_DECRYPTED,Message.ENCRYPTION_OX_FAILED}) {
            Message message=new Message(conversation,"text",encryption,Message.STATUS_RECEIVED);assertFalse(ReactionManager.eligible(message));
        }
        assertTrue(ReactionManager.eligible(new Message(conversation,"text",Message.ENCRYPTION_NONE,Message.STATUS_RECEIVED)));
    }
}
