package de.xmpp.blabber.services;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import de.xmpp.blabber.xml.Element;
import de.xmpp.blabber.xml.Namespace;
import de.xmpp.blabber.xmpp.Jid;

/** Waits for the entire catch-up before ringing, so archived cancellations win. */
public final class DeferredCallQueue {
    public static final long FRESH_MS = 30_000L;
    public static final class Call {
        public final String account;
        public final Jid from;
        public final Element proposal;
        public final String remoteId, serverId;
        public final long timestamp, recorded;
        private Call(String account, Jid from, Element proposal, String remoteId, String serverId, long timestamp, long now) {
            this.account=account;this.from=from;this.proposal=proposal;this.remoteId=remoteId;this.serverId=serverId;
            this.timestamp=timestamp;this.recorded=now;
        }
    }
    private final Map<String,Call> pending = new LinkedHashMap<>();
    private final Map<String,Long> terminal = new LinkedHashMap<>();
    private boolean fresh(long timestamp, long now) { return timestamp > 0 && timestamp <= now+5000 && timestamp >= now-FRESH_MS; }
    public synchronized void observe(String account, Jid own, Jid from, Element element, boolean catchup,
                                     String remoteId, String serverId, long timestamp, long now) {
        String id=element.getAttribute("id");
        if(id==null || id.length()>512 || from==null) return;
        prune(now);
        String key=account+":"+id;
        String action=element.getName();
        if(!"propose".equals(action)) {
            if(!java.util.Arrays.asList("retract","reject","accept","proceed","finish").contains(action)) return;
            pending.remove(key);terminal.put(key,now);
            while(terminal.size()>256) terminal.remove(terminal.keySet().iterator().next());
            return;
        }
        if(!catchup) { pending.remove(key);return; }
        Element description=element.findChild("description",Namespace.JINGLE_APPS_RTP);
        if(from.asBareJid().equals(own.asBareJid()) || !from.isFullJid() || description==null
                || !fresh(timestamp,now) || terminal.containsKey(key) || pending.containsKey(key)) return;
        if(pending.size()>=64) pending.remove(pending.keySet().iterator().next());
        pending.put(key,new Call(account,from,element,remoteId,serverId,timestamp,now));
    }
    private void prune(long now) {
        for(Iterator<Call> it=pending.values().iterator();it.hasNext();) if(!fresh(it.next().timestamp,now)) it.remove();
        for(Iterator<Long> it=terminal.values().iterator();it.hasNext();) if(now-it.next()>60_000L) it.remove();
    }
    public synchronized Set<String> accounts(long now) {
        prune(now);Set<String> result=new HashSet<>();for(Call call:pending.values())result.add(call.account);return result;
    }
    public synchronized List<Call> take(Set<String> completedAccounts,long now) {
        prune(now);List<Call> result=new ArrayList<>();
        for(Iterator<Call> it=pending.values().iterator();it.hasNext();) {
            Call call=it.next();
            if(completedAccounts.contains(call.account) && now-call.recorded>=1000) {result.add(call);it.remove();}
        }
        return result;
    }
    public synchronized boolean hasPending(long now) {prune(now);return !pending.isEmpty();}
    public synchronized void clear() {pending.clear();terminal.clear();}
}
