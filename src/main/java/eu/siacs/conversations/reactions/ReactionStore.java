package eu.siacs.conversations.reactions;

import android.content.ContentValues;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import eu.siacs.conversations.entities.Conversation;
import eu.siacs.conversations.entities.Message;

/** Additive storage; empty sets remain as tombstones against older archive results. */
public final class ReactionStore {
    private final SQLiteDatabase db;
    public static final class Entry {
        public final String sender, name, event;
        public final List<String> emojis;
        public final long timestamp;
        public Entry(String sender, String name, List<String> emojis, long timestamp, String event) {
            this.sender = sender; this.name = name; this.emojis = new ArrayList<>(emojis);
            this.timestamp = timestamp; this.event = event;
        }
        String json() {
            try {
                return new JSONObject().put("sender", sender).put("name", name).put("event", event)
                        .put("emojis", new JSONArray(emojis)).put("timestamp", timestamp).toString();
            } catch (Exception e) { throw new IllegalStateException(e); }
        }
        static Entry read(String json) {
            try {
                JSONObject value = new JSONObject(json); JSONArray array = value.getJSONArray("emojis");
                List<String> emojis = new ArrayList<>();
                for (int i = 0; i < array.length(); i++) emojis.add(array.getString(i));
                return new Entry(value.getString("sender"), value.getString("name"), emojis,
                        value.getLong("timestamp"), value.getString("event"));
            } catch (Exception e) { return null; }
        }
    }
    public ReactionStore(SQLiteDatabase db) {
        this.db = db;
        db.execSQL("CREATE TABLE IF NOT EXISTS message_reactions (conversation TEXT NOT NULL REFERENCES conversations(uuid) ON DELETE CASCADE, target TEXT NOT NULL, sender TEXT NOT NULL, data TEXT NOT NULL, stamp INTEGER NOT NULL, event TEXT NOT NULL, previous TEXT, PRIMARY KEY(conversation,target,sender))");
        db.execSQL("CREATE TABLE IF NOT EXISTS message_reaction_ids (conversation TEXT NOT NULL REFERENCES conversations(uuid) ON DELETE CASCADE, message TEXT NOT NULL, wire TEXT NOT NULL, PRIMARY KEY(conversation,message,wire))");
        db.execSQL("CREATE INDEX IF NOT EXISTS message_reactions_event ON message_reactions(conversation,event)");
        db.execSQL("CREATE TRIGGER IF NOT EXISTS message_reaction_ids_edit AFTER UPDATE OF uuid ON messages WHEN old.uuid != new.uuid BEGIN INSERT OR IGNORE INTO message_reaction_ids(conversation,message,wire) SELECT conversation,new.uuid,wire FROM message_reaction_ids WHERE conversation=old.conversationUuid AND message=old.uuid; DELETE FROM message_reaction_ids WHERE conversation=old.conversationUuid AND message=old.uuid; END");
        db.execSQL("CREATE TRIGGER IF NOT EXISTS message_reactions_delete BEFORE DELETE ON messages BEGIN DELETE FROM message_reactions WHERE conversation=old.conversationUuid AND (target IN (old.uuid,old.remoteMsgId,old.serverMsgId) OR target IN (SELECT wire FROM message_reaction_ids WHERE conversation=old.conversationUuid AND message=old.uuid)); DELETE FROM message_reaction_ids WHERE conversation=old.conversationUuid AND message=old.uuid; END");
    }
    public synchronized void remember(String conversation, String message, String wire) {
        if (!ReactionPayload.validId(wire)) return;
        ContentValues value = new ContentValues(); value.put("conversation", conversation);
        value.put("message", message); value.put("wire", wire);
        db.insertWithOnConflict("message_reaction_ids", null, value, SQLiteDatabase.CONFLICT_IGNORE);
    }
    public synchronized List<String> aliases(Message message) {
        Set<String> ids = new LinkedHashSet<>();
        if (message.getConversation().getMode() == Conversation.MODE_MULTI) {
            if (ReactionPayload.validId(message.getServerMsgId())) ids.add(message.getServerMsgId());
            return new ArrayList<>(ids);
        }
        try (Cursor cursor = db.rawQuery("SELECT wire FROM message_reaction_ids WHERE conversation=? AND message=? ORDER BY rowid", new String[]{message.getConversation().getUuid(), message.getUuid()})) {
            while (cursor.moveToNext()) ids.add(cursor.getString(0));
        }
        if ((message.getStatus() == Message.STATUS_RECEIVED || message.isCarbon()) && ReactionPayload.validId(message.getRemoteMsgId())) ids.add(message.getRemoteMsgId());
        if (ids.isEmpty() && !message.getEditedList().isEmpty()) ids.add(message.getEditedList().get(0).getEditedId());
        if (message.getStatus() != Message.STATUS_RECEIVED) ids.add(message.getUuid());
        for (eu.siacs.conversations.entities.Edit edit : message.getEditedList()) {
            if (ReactionPayload.validId(edit.getEditedId())) ids.add(edit.getEditedId());
        }
        if (ReactionPayload.validId(message.getRemoteMsgId())) ids.add(message.getRemoteMsgId());
        return new ArrayList<>(ids);
    }
    public synchronized boolean save(String conversation, String target, Entry entry) {
        db.beginTransaction();
        try {
            String previous = null;
            try (Cursor old = db.rawQuery("SELECT data FROM message_reactions WHERE conversation=? AND target=? AND sender=?", new String[]{conversation,target,entry.sender})) {
                if (old.moveToFirst()) previous = old.getString(0);
            }
            Entry old = previous == null ? null : Entry.read(previous);
            if (old != null && !ReactionPayload.newer(entry.timestamp, entry.event, old.timestamp, old.event)) return false;
            ContentValues values = values(conversation,target,entry); values.put("previous",previous);
            db.insertWithOnConflict("message_reactions",null,values,SQLiteDatabase.CONFLICT_REPLACE);
            db.setTransactionSuccessful(); return true;
        } finally { db.endTransaction(); }
    }
    private ContentValues values(String conversation, String target, Entry entry) {
        ContentValues values = new ContentValues(); values.put("conversation",conversation);
        values.put("target",target); values.put("sender",entry.sender); values.put("data",entry.json());
        values.put("stamp",entry.timestamp); values.put("event",entry.event); return values;
    }
    public synchronized List<Entry> get(Message message) {
        List<String> aliases = aliases(message); if (aliases.isEmpty()) return Collections.emptyList();
        Map<String,Entry> latest = new LinkedHashMap<>();
        List<String> args = new ArrayList<>(); args.add(message.getConversation().getUuid()); args.addAll(aliases);
        String placeholders = android.text.TextUtils.join(",", Collections.nCopies(aliases.size(), "?"));
        try (Cursor cursor = db.rawQuery("SELECT data FROM message_reactions WHERE conversation=? AND target IN ("+placeholders+")", args.toArray(new String[0]))) {
            while (cursor.moveToNext()) {
                Entry entry = Entry.read(cursor.getString(0)); if (entry == null) continue;
                Entry old = latest.get(entry.sender);
                if (old == null || ReactionPayload.newer(entry.timestamp,entry.event,old.timestamp,old.event)) latest.put(entry.sender,entry);
            }
        }
        return new ArrayList<>(latest.values());
    }
    /** Keep a reacted text bubble separate before the conversation removes merged rows. */
    public synchronized void markMessages(List<Message> messages) {
        for (Message message : messages) {
            boolean active = false;
            for (Entry entry : get(message)) if (!entry.emojis.isEmpty()) { active = true; break; }
            message.setHasReactions(active);
        }
    }
    public synchronized boolean rollback(String conversation, String event, String senderIdentity) {
        boolean changed = false;
        try (Cursor cursor = db.rawQuery("SELECT target,sender,previous FROM message_reactions WHERE conversation=? AND event=? AND sender=?",new String[]{conversation,event,senderIdentity})) {
            while (cursor.moveToNext()) {
                String target=cursor.getString(0), sender=cursor.getString(1), previous=cursor.getString(2);
                Entry old=previous==null?null:Entry.read(previous);
                if (old==null) db.delete("message_reactions","conversation=? AND target=? AND sender=? AND event=?",new String[]{conversation,target,sender,event});
                else {
                    ContentValues values=values(conversation,target,old); values.putNull("previous");
                    db.update("message_reactions",values,"conversation=? AND target=? AND sender=? AND event=?",new String[]{conversation,target,sender,event});
                }
                changed=true;
            }
        }
        return changed;
    }
}
