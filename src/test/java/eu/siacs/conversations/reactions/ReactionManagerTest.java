package eu.siacs.conversations.reactions;

import static org.junit.Assert.*;
import android.app.Application;
import android.database.sqlite.SQLiteDatabase;
import java.util.Collections;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import eu.siacs.conversations.entities.Account;
import eu.siacs.conversations.entities.Conversation;
import eu.siacs.conversations.entities.Message;
import eu.siacs.conversations.services.XmppConnectionService;
import eu.siacs.conversations.xmpp.Jid;
import eu.siacs.conversations.xmpp.stanzas.MessagePacket;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=36,application=Application.class)
public class ReactionManagerTest {
    public static class Service extends XmppConnectionService {
        public ReactionManager reactions;
        int updates;
        @Override public ReactionManager getReactionManager(){return reactions;}
        @Override public void updateConversationUi(){updates++;}
    }
    public SQLiteDatabase db; public ReactionStore store; public Service service;
    public Conversation conversation; public Message message;
    @Before public void setup(){
        db=SQLiteDatabase.create(null);
        db.execSQL("CREATE TABLE conversations(uuid TEXT PRIMARY KEY)");
        db.execSQL("CREATE TABLE messages(uuid TEXT PRIMARY KEY,conversationUuid TEXT,remoteMsgId TEXT,serverMsgId TEXT)");
        conversation=new Conversation("Peer",new Account(Jid.of("own@example.invalid"),""),Jid.of("peer@example.invalid"),Conversation.MODE_SINGLE);
        db.execSQL("INSERT INTO conversations(uuid) VALUES (?)",new Object[]{conversation.getUuid()});
        store=new ReactionStore(db);
        service=Robolectric.buildService(Service.class).get();service.reactions=new ReactionManager(service,store);
        message=new Message(conversation,"",Message.ENCRYPTION_NONE,Message.STATUS_RECEIVED);
        message.setRemoteMsgId("wire");message.setType(Message.TYPE_FILE);
    }
    @After public void close(){db.close();}
    public MessagePacket packet(String from,String to){
        MessagePacket packet=new MessagePacket();packet.setType(MessagePacket.TYPE_CHAT);
        packet.setFrom(Jid.of(from));packet.setTo(Jid.of(to));packet.setId("event");
        packet.addChild(new ReactionPayload("wire",Collections.singletonList("👍")).element());return packet;
    }
    @Test public void acceptsOnlyTheTwoParticipantsAndTheCorrectAccount(){
        ReactionManager manager=service.reactions;
        assertTrue(manager.consume(conversation.getAccount(),conversation,packet("intruder@example.invalid","own@example.invalid"),1,false));
        assertTrue(store.get(message).isEmpty());
        manager.consume(conversation.getAccount(),conversation,packet("peer@example.invalid","different@example.invalid"),2,false);
        assertTrue(store.get(message).isEmpty());
        manager.consume(conversation.getAccount(),conversation,packet("peer@example.invalid/iphone","own@example.invalid/android"),3,false);
        assertEquals(1,store.get(message).size());assertEquals(1,service.updates);
    }
    @Test public void sentCarbonsRestoreOwnSelectionAndReplayIsIdempotent(){
        MessagePacket carbon=packet("own@example.invalid/other","peer@example.invalid");
        service.reactions.consume(conversation.getAccount(),conversation,carbon,100,false);
        service.reactions.consume(conversation.getAccount(),conversation,carbon,200,true);
        assertEquals(Collections.singletonList("👍"),service.reactions.own(message));
        assertEquals(1,service.updates);
    }
    @Test public void plaintextExtrasCannotOverrideEncryptedMessageHandling(){
        MessagePacket packet=packet("peer@example.invalid","own@example.invalid");
        packet.addChild("encrypted","eu.siacs.conversations.axolotl");
        assertFalse(service.reactions.consume(conversation.getAccount(),conversation,packet,1,false));
        assertTrue(store.get(message).isEmpty());
    }
    @Test public void anonymousDelayedRoomIdentityIsNotGuessedFromCurrentNickname(){
        Conversation room=new Conversation("Room",conversation.getAccount(),Jid.of("room@example.invalid"),Conversation.MODE_MULTI);
        db.execSQL("INSERT INTO conversations(uuid) VALUES (?)",new Object[]{room.getUuid()});
        MessagePacket p=packet("room@example.invalid/old-nickname","own@example.invalid");p.setType(MessagePacket.TYPE_GROUPCHAT);
        service.reactions.consume(room.getAccount(),room,p,1,true);
        Message target=new Message(room,"",Message.ENCRYPTION_NONE,Message.STATUS_RECEIVED);target.setServerMsgId("wire");
        assertTrue(store.get(target).isEmpty());
    }
}
