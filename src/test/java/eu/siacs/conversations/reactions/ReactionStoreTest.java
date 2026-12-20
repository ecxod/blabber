package eu.siacs.conversations.reactions;

import static org.junit.Assert.*;
import android.app.Application;
import android.database.sqlite.SQLiteDatabase;
import java.util.Arrays;
import java.util.Collections;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import eu.siacs.conversations.entities.Account;
import eu.siacs.conversations.entities.Conversation;
import eu.siacs.conversations.entities.Message;
import eu.siacs.conversations.xmpp.Jid;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=36,application=Application.class)
public class ReactionStoreTest {
    SQLiteDatabase db; ReactionStore store; Conversation conversation; Message message;
    @Before public void setup(){
        db=SQLiteDatabase.create(null);db.setForeignKeyConstraintsEnabled(true);
        db.execSQL("CREATE TABLE conversations(uuid TEXT PRIMARY KEY)");
        db.execSQL("CREATE TABLE messages(uuid TEXT PRIMARY KEY,conversationUuid TEXT,remoteMsgId TEXT,serverMsgId TEXT)");
        conversation=new Conversation("Peer",new Account(Jid.of("own@example.invalid"),""),Jid.of("peer@example.invalid"),Conversation.MODE_SINGLE);
        db.execSQL("INSERT INTO conversations(uuid) VALUES (?)",new Object[]{conversation.getUuid()});
        message=new Message(conversation,"",Message.ENCRYPTION_NONE,Message.STATUS_RECEIVED);
        message.setRemoteMsgId("origin");message.setType(Message.TYPE_FILE);
        db.execSQL("INSERT INTO messages VALUES (?,?,?,?)",new Object[]{message.getUuid(),conversation.getUuid(),"origin",null});
        store=new ReactionStore(db);
    }
    @After public void cleanup(){db.close();}
    private ReactionStore.Entry entry(long time,String event,String...emojis){return new ReactionStore.Entry("jid:peer@example.invalid","Peer",Arrays.asList(emojis),time,event);}
    @Test public void removalsPersistAndCannotBeResurrectedByOlderArchiveEvents(){
        assertTrue(store.save(conversation.getUuid(),"origin",entry(100,"first","👍")));
        assertTrue(store.save(conversation.getUuid(),"origin",entry(200,"removed")));
        assertFalse(store.save(conversation.getUuid(),"origin",entry(150,"old-archive","❤️")));
        store=new ReactionStore(db);
        assertEquals(1,store.get(message).size());assertTrue(store.get(message).get(0).emojis.isEmpty());
    }
    @Test public void actualWireIdWinsOverOriginIdAndLatestSenderSetIsCountedOnce(){
        store.remember(conversation.getUuid(),message.getUuid(),"actual-wire");
        assertEquals("actual-wire",store.aliases(message).get(0));
        store.save(conversation.getUuid(),"actual-wire",entry(100,"first","👍"));
        store.save(conversation.getUuid(),"origin",entry(200,"second","❤️"));
        assertEquals(1,store.get(message).size());assertEquals(Collections.singletonList("❤️"),store.get(message).get(0).emojis);
    }
    @Test public void serverRejectionRestoresPreviousSetWithoutUndoingNewerUpdates(){
        store.save(conversation.getUuid(),"origin",entry(100,"one","👍"));
        store.save(conversation.getUuid(),"origin",entry(200,"two","❤️"));
        assertFalse(store.rollback(conversation.getUuid(),"two","jid:another@example.invalid"));
        assertTrue(store.rollback(conversation.getUuid(),"two","jid:peer@example.invalid"));
        assertEquals(Collections.singletonList("👍"),store.get(message).get(0).emojis);
        store.save(conversation.getUuid(),"origin",entry(300,"three","😂"));
        assertFalse(store.rollback(conversation.getUuid(),"two","jid:peer@example.invalid"));
        assertEquals(Collections.singletonList("😂"),store.get(message).get(0).emojis);
    }
    @Test public void deletingMessageAndConversationRemovesAssociatedReactions(){
        store.remember(conversation.getUuid(),message.getUuid(),"wire");
        store.save(conversation.getUuid(),"wire",entry(100,"first","👍"));
        db.delete("messages","uuid=?",new String[]{message.getUuid()});
        assertTrue(store.get(message).isEmpty());
        store.save(conversation.getUuid(),"origin",entry(200,"second","❤️"));
        db.delete("conversations","uuid=?",new String[]{conversation.getUuid()});
        assertTrue(store.get(message).isEmpty());
    }
    @Test public void groupReactionsReferenceOnlyRoomIssuedServerIds(){
        Conversation room=new Conversation("Room",conversation.getAccount(),Jid.of("room@example.invalid"),Conversation.MODE_MULTI);
        Message group=new Message(room,"",Message.ENCRYPTION_NONE,Message.STATUS_RECEIVED);
        group.setRemoteMsgId("untrusted-client-id");group.setServerMsgId("room-stanza-id");
        assertEquals(Collections.singletonList("room-stanza-id"),store.aliases(group));
    }
    @Test public void correctionsKeepWireAliasesAndDeletionCleansThemUp(){
        String previous=message.getUuid();
        store.remember(conversation.getUuid(),previous,"original-wire");
        store.save(conversation.getUuid(),"original-wire",entry(100,"first","👍"));
        store.markMessages(Collections.singletonList(message));
        assertTrue(message.hasReactions());
        message.setUuid("corrected-local-uuid");
        db.execSQL("UPDATE messages SET uuid=? WHERE uuid=?",new Object[]{message.getUuid(),previous});
        store.remember(conversation.getUuid(),message.getUuid(),"correction-wire");
        assertTrue(store.aliases(message).contains("original-wire"));
        assertTrue(store.aliases(message).contains("correction-wire"));
        assertEquals(Collections.singletonList("👍"),store.get(message).get(0).emojis);
        db.delete("messages","uuid=?",new String[]{message.getUuid()});
        assertTrue(store.get(message).isEmpty());
        store.markMessages(Collections.singletonList(message));
        assertFalse(message.hasReactions());
    }
}
