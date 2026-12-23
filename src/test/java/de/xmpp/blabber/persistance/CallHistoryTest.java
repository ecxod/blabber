package de.xmpp.blabber.persistance;

import static org.junit.Assert.*;
import android.app.Application;
import android.database.sqlite.SQLiteDatabase;
import de.xmpp.blabber.entities.CallHistoryEntry;
import java.util.List;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=23,application=Application.class)
public class CallHistoryTest {
    @Test public void queryKeepsAccountsAndDirectionAndExcludesDeletedAndText() {
        try (SQLiteDatabase db=SQLiteDatabase.create(null)) {
            db.execSQL("CREATE TABLE conversations(uuid TEXT,accountUuid TEXT,contactJid TEXT)");
            db.execSQL("CREATE TABLE messages(uuid TEXT,conversationUuid TEXT,body TEXT,timeSent INTEGER,status INTEGER,type INTEGER,deleted INTEGER)");
            db.execSQL("INSERT INTO conversations VALUES('a','account-a','alice@example.invalid'),('b','account-b','bob@example.invalid')");
            db.execSQL("INSERT INTO messages VALUES('one','a','true:65000',1000,0,6,0),('two','b','false:0',2000,2,6,0),('gone','a','true:0',3000,0,6,1),('text','a','hello',4000,0,0,0)");
            List<CallHistoryEntry> history=DatabaseBackend.queryRecentCalls(db,500);
            assertEquals(2,history.size());
            assertEquals("account-b",history.get(0).accountUuid);
            assertEquals("bob@example.invalid",history.get(0).peer);
            assertFalse(history.get(0).received);assertFalse(history.get(0).session.successful);
            assertEquals("account-a",history.get(1).accountUuid);
            assertTrue(history.get(1).received);assertTrue(history.get(1).session.successful);
            assertEquals(65000,history.get(1).session.duration);
            assertEquals(1,DatabaseBackend.queryRecentCalls(db,1).size());
        }
    }
}
