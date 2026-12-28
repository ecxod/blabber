package de.xmpp.blabber.ui.util;

import android.os.Handler;
import android.os.Looper;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import de.xmpp.blabber.R;
import de.xmpp.blabber.entities.Contact;
import de.xmpp.blabber.entities.Presence;
import de.xmpp.blabber.xml.Element;
import de.xmpp.blabber.xmpp.Jid;
import de.xmpp.blabber.xmpp.stanzas.IqPacket;

/** Version requests belong only to the open contact profile and its current online devices. */
public final class ContactClientVersions {
    public static final String NAMESPACE = "jabber:iq:version";
    public interface Reply { void received(IqPacket packet); }
    public interface Requests { void send(Jid resource, Reply reply); }
    private static final class Entry {
        final String signature;
        String version;
        boolean finished;
        Entry(String signature) { this.signature = signature; }
    }
    private final Map<String, Entry> entries = new HashMap<>();
    private final Handler main = new Handler(Looper.getMainLooper());
    private TextView output;
    private String owner;
    private boolean closed;
    public ContactClientVersions(TextView output) { this.output = output; }

    public static IqPacket request(Jid resource) {
        if (resource == null || !resource.isFullJid()) throw new IllegalArgumentException("Device JID required");
        IqPacket request = new IqPacket(IqPacket.TYPE.GET);
        request.setTo(resource);
        request.addChild("query", NAMESPACE);
        return request;
    }
    public static String version(IqPacket reply) {
        if (reply == null || reply.getType() != IqPacket.TYPE.RESULT) return null;
        Element query = reply.findChild("query", NAMESPACE);
        if (query == null) return null;
        String name = display(query.findChildContent("name"));
        String version = display(query.findChildContent("version"));
        if (name.isEmpty() || version.isEmpty()) return null;
        return name.endsWith(" " + version) ? name : name + " " + version;
    }
    private static String display(String value) {
        if (value == null) return "";
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < value.length() && text.length() < 160;) {
            int codepoint = value.codePointAt(i); i += Character.charCount(codepoint);
            if (Character.isISOControl(codepoint) || Character.getType(codepoint) == Character.FORMAT) {
                text.append(' ');
            } else text.appendCodePoint(codepoint);
        }
        return text.toString().trim();
    }
    private String signature(Presence presence) {
        return String.valueOf(presence.getNode()) + '\n' + presence.getHash() + '\n' + presence.getVer();
    }
    public void show(Contact contact, boolean online, Requests requests) {
        if (closed) return;
        String nextOwner = contact.getAccount().getUuid() + ":" + contact.getJid().asBareJid().toEscapedString();
        if (!nextOwner.equals(owner)) { entries.clear(); owner = nextOwner; }
        Map<String, Presence> presences = contact.getPresences().getPresencesMap();
        if (!online || contact.isBlocked() || presences.isEmpty()) {
            entries.clear();
            output.setText(R.string.contact_version_offline);
            return;
        }
        for (Iterator<String> iterator = entries.keySet().iterator(); iterator.hasNext();) {
            if (!presences.containsKey(iterator.next())) iterator.remove();
        }
        List<String> resources = new ArrayList<>(presences.keySet());
        Collections.sort(resources);
        for (String resource : resources) {
            String signature = signature(presences.get(resource));
            Entry previous = entries.get(resource);
            if (previous != null && previous.signature.equals(signature)) continue;
            Entry entry = new Entry(signature);
            entries.put(resource, entry);
            main.postDelayed(() -> {
                if (!closed && entries.get(resource) == entry && !entry.finished) {
                    entry.finished = true;
                    render();
                }
            }, 15_000L);
            Jid fullJid = contact.getJid().asBareJid().withResource(resource);
            requests.send(fullJid, response -> main.post(() -> {
                if (closed || entries.get(resource) != entry || entry.finished) return;
                entry.finished = true;
                entry.version = version(response);
                render();
            }));
        }
        render();
    }
    private void render() {
        if (closed || output == null) return;
        List<String> resources = new ArrayList<>(entries.keySet());
        Collections.sort(resources);
        StringBuilder text = new StringBuilder();
        for (String resource : resources) {
            Entry entry = entries.get(resource);
            if (text.length() > 0) text.append("\n\n");
            text.append(entry.version != null ? entry.version : output.getContext().getString(
                    entry.finished ? R.string.contact_version_unavailable : R.string.contact_version_loading));
            if (resources.size() > 1) text.append("\n").append(display(resource));
        }
        output.setText(text);
    }
    public void close() {
        closed = true;
        main.removeCallbacksAndMessages(null);
        entries.clear();
        output = null;
    }
}
