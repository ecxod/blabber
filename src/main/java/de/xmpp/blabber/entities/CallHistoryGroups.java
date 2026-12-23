package de.xmpp.blabber.entities;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import de.xmpp.blabber.xmpp.Jid;

/** Groups a person's retained calls within their account, including resource changes. */
public final class CallHistoryGroups {
    public static String key(CallHistoryEntry entry) {
        return key(entry.accountUuid, entry.peer);
    }

    public static String key(String account, String peer) {
        return account + "\n" + Jid.ofEscaped(peer).asBareJid().toEscapedString();
    }

    public static List<CallHistoryEntry> people(List<CallHistoryEntry> newestFirst) {
        Map<String, CallHistoryEntry> people = new LinkedHashMap<>();
        for (CallHistoryEntry entry : newestFirst) {
            String key = key(entry);
            if (!people.containsKey(key)) people.put(key, entry);
        }
        return new ArrayList<>(people.values());
    }

    public static List<CallHistoryEntry> forPerson(List<CallHistoryEntry> newestFirst, String person) {
        List<CallHistoryEntry> selected = new ArrayList<>();
        for (CallHistoryEntry entry : newestFirst) if (key(entry).equals(person)) selected.add(entry);
        return selected;
    }

    private CallHistoryGroups() { }
}
