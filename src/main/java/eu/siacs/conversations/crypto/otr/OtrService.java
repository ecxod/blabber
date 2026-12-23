package eu.siacs.conversations.crypto.otr;

import android.os.Handler;
import android.os.Looper;
import android.util.Base64;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import org.json.JSONArray;
import org.json.JSONObject;
import eu.siacs.conversations.entities.Account;
import eu.siacs.conversations.entities.Conversation;
import eu.siacs.conversations.entities.Message;
import eu.siacs.conversations.services.XmppConnectionService;
import eu.siacs.conversations.xmpp.Jid;
import eu.siacs.conversations.xmpp.stanzas.MessagePacket;

/** Live OTR sessions are bound to account, peer FULL JID and XMPP connection epoch. */
public final class OtrService {
    public static final String NS = "urn:xmpp:otr:0";
    private final XmppConnectionService service;
    private final OtrIdentityStore identities;
    private final ExecutorService worker = new ThreadPoolExecutor(1,1,0,TimeUnit.MILLISECONDS,new ArrayBlockingQueue<>(128));
    private volatile boolean closed;
    private final java.util.Set<String> removedAccounts=Collections.newSetFromMap(new ConcurrentHashMap<String,Boolean>());
    private final ConcurrentHashMap<String,String> epochs = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String,Session> sessions = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String,Status> statuses = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String,Map<Jid,Long>> offers = new ConcurrentHashMap<>();

    public interface Callback {
        void success(Status status);
        void error(String error);
    }
    public static final class Status {
        public final Jid peer;
        public final String epoch, ownFingerprint, peerFingerprint, smp, question, error;
        public final boolean secure, verified;
        Status(Session session,JSONObject response,boolean verified,String error) {
            this.peer=session==null?null:session.peer;
            this.epoch=session==null?"":session.epoch;
            this.ownFingerprint=response.optString("ownFingerprint","");
            this.peerFingerprint=response.optString("peerFingerprint","");
            this.smp=response.optString("smp","");this.question=response.optString("question","");
            this.secure=response.optBoolean("secure",false);this.verified=secure && verified;this.error=error;
        }
    }
    private static final class Waiting {
        final String body,id;
        final long time;
        Waiting(String body,String id,long time) {this.body=body;this.id=id;this.time=time;}
    }
    private static final class Session {
        final Conversation conversation;
        final Account account;
        final Jid peer;
        final String epoch;
        final ConcurrentLinkedDeque<Waiting> pending=new ConcurrentLinkedDeque<>();
        int pendingBytes;
        Session(Conversation conversation,Jid peer,String epoch) {
            this.conversation=conversation;this.account=conversation.getAccount();this.peer=peer;this.epoch=epoch;
        }
    }
    private interface Operation { void run() throws Exception; }
    private void run(Operation operation,Callback callback) {
        try {
            worker.execute(()-> {
                try {operation.run();}
                catch(Exception error) {if(callback!=null)callback.error(error.getMessage()==null?"OTR operation failed.":error.getMessage());}
            });
        } catch(RejectedExecutionException error) {if(callback!=null)callback.error("OTR is busy or stopped. Try again after reconnecting.");}
    }
    public OtrService(XmppConnectionService service) {this.service=service;identities=new OtrIdentityStore(service);}

    public Status snapshot(Conversation conversation) {
        Status status=statuses.get(conversation.getUuid());
        return status==null?new Status(null,new JSONObject(),false,null):status;
    }
    private String epoch(Account account) throws IOException {
        if(closed || removedAccounts.contains(account.getUuid()) || !account.isOnlineAndConnected()) throw new IOException("OTR needs both devices online. Reconnect and start a new session.");
        String epoch=epochs.get(account.getUuid());
        if(epoch==null) {
            String created=UUID.randomUUID().toString();
            epochs.putIfAbsent(account.getUuid(),created);epoch=epochs.get(account.getUuid());
        }
        return epoch;
    }
    private void live(Session session) throws IOException {
        if(closed || removedAccounts.contains(session.account.getUuid()) || !session.account.isOnlineAndConnected() || !session.epoch.equals(epochs.get(session.account.getUuid()))
                || sessions.get(session.conversation.getUuid())!=session || session.account.isBlocked(session.peer)) {
            throw new IOException("The OTR session ended. Choose the online device and start again.");
        }
    }
    private JSONObject operation(Session session,String operation,String message,byte[] secret,String question) throws Exception {
        live(session);
        JSONObject request=new JSONObject().put("operation",operation).put("account",session.account.getJid().asBareJid().toEscapedString())
                .put("peer",session.peer.toEscapedString()).put("epoch",session.epoch);
        if(message!=null)request.put("message",message);
        if(secret!=null)request.put("secret",Base64.encodeToString(secret,Base64.NO_WRAP));
        if(question!=null)request.put("question",question);
        JSONObject result=OtrJson.call(request);live(session);
        return result;
    }
    private void wire(Session session,JSONObject response) throws Exception {
        JSONArray messages=response.optJSONArray("messages");
        if(messages==null)return;
        if(messages.length()>64)throw new IOException("Too many OTR fragments.");
        for(int i=0;i<messages.length();i++) {
            String text=messages.getString(i);
            if(!protocol(text) || text.getBytes(StandardCharsets.UTF_8).length>128*1024)throw new IOException("OTR refused a non-protocol output.");
            live(session);
            MessagePacket packet=new MessagePacket();packet.setType(MessagePacket.TYPE_CHAT);packet.setId(UUID.randomUUID().toString());
            packet.setTo(session.peer);packet.setFrom(session.account.getJid());packet.setBody(text);
            packet.addChild("encryption","urn:xmpp:eme:0").setAttribute("namespace",NS).setAttribute("name","OTR");
            packet.addChild("private","urn:xmpp:carbons:2");
            packet.addChild("no-copy","urn:xmpp:hints");packet.addChild("no-store","urn:xmpp:hints");packet.addChild("no-permanent-store","urn:xmpp:hints");
            service.sendMessagePacket(session.account,packet);
        }
    }
    private Status update(Session session,JSONObject response,String error) throws Exception {
        live(session);
        String fingerprint=response.optString("peerFingerprint","");
        if("verified".equals(response.optString("smp")) && !fingerprint.isEmpty()
                && fingerprint.equals(response.optString("smpFingerprint"))) identities.trust(session.account,session.peer.asBareJid().toEscapedString(),fingerprint);
        Status status=new Status(session,response,identities.trusted(session.account,session.peer.asBareJid().toEscapedString(),fingerprint),error);
        Status previous;
        synchronized(sessions) {live(session);previous=statuses.put(session.conversation.getUuid(),status);}
        if(previous!=null && !previous.peerFingerprint.equals(fingerprint)) {session.pending.clear();session.pendingBytes=0;}
        if(status.verified)flush(session);
        service.updateConversationUi();
        return status;
    }
    private void display(Session session,Waiting decoded) throws IOException {
        live(session);
        Message message=new Message(session.conversation,decoded.body,Message.ENCRYPTION_OTR,Message.STATUS_RECEIVED);
        message.setCounterpart(session.peer);message.setRemoteMsgId(decoded.id);message.setTime(decoded.time);message.markUnread();
        session.conversation.add(message);
        // Off-the-record plaintext is deliberately kept only in the live conversation.
        service.getNotificationService().push(message);service.updateConversationUi();
    }
    private void flush(Session session) throws IOException {
        Waiting message;
        while((message=session.pending.poll())!=null)display(session,message);
        session.pendingBytes=0;
    }
    private Session open(Conversation conversation,Jid peer) throws Exception {
        if(conversation.getMode()!=Conversation.MODE_SINGLE || peer==null || peer.isBareJid()
                || !peer.asBareJid().equals(conversation.getJid().asBareJid()) || peer.asBareJid().equals(conversation.getAccount().getJid().asBareJid())) {
            throw new IOException("Choose the contact's full online device address for OTR.");
        }
        String epoch=epoch(conversation.getAccount());
        Session previous=sessions.get(conversation.getUuid());
        if(previous!=null)close(previous,true);
        byte[] identity=identities.identity(conversation.getAccount());
        Session session=new Session(conversation,peer,epoch);
        synchronized(sessions) {
            if(closed || !epoch.equals(epochs.get(conversation.getAccount().getUuid())))throw new IOException("The XMPP connection changed. Start OTR again.");
            sessions.put(conversation.getUuid(),session);
        }
        try {
            JSONObject request=new JSONObject().put("operation","open").put("account",session.account.getJid().asBareJid().toEscapedString())
                    .put("peer",peer.toEscapedString()).put("epoch",epoch).put("key",Base64.encodeToString(identity,Base64.NO_WRAP));
            JSONObject response=OtrJson.call(request);update(session,response,null);
        } catch(Exception error) {sessions.remove(conversation.getUuid(),session);throw error;}
        finally {Arrays.fill(identity,(byte)0);}
        new Handler(Looper.getMainLooper()).postDelayed(()->run(()-> {
            if(sessions.get(conversation.getUuid())==session && !snapshot(conversation).secure) {
                close(session,true);
                statuses.put(conversation.getUuid(),new Status(null,new JSONObject(),false,"The peer did not complete OTR. Check their app and start again."));
                service.updateConversationUi();
            }
        },null),35000);
        return session;
    }
    public List<Jid> resources(Conversation conversation) {
        LinkedHashSet<Jid> values=new LinkedHashSet<>();
        for(String resource:conversation.getContact().getPresences().toResourceArray()) {
            try {values.add(Jid.of(conversation.getJid().asBareJid().toEscapedString()+"/"+resource));}catch(RuntimeException ignored){}
        }
        Map<Jid,Long> offered=offers.get(conversation.getAccount().getUuid()+"/"+conversation.getJid().asBareJid().toEscapedString());
        if(offered!=null)for(Map.Entry<Jid,Long> entry:offered.entrySet())if(System.currentTimeMillis()-entry.getValue()<5*60*1000L)values.add(entry.getKey());
        Status status=snapshot(conversation);if(status.peer!=null && status.secure)values.add(status.peer);
        return new ArrayList<>(values);
    }
    public void start(Conversation conversation,Jid peer,Callback callback) {
        run(()-> {
            if(!resources(conversation).contains(peer))throw new IOException("That OTR device is no longer online.");
            Session session=open(conversation,peer);JSONObject response=operation(session,"query",null,null,null);
            wire(session,response);callback.success(update(session,response,null));
        },callback);
    }
    public static boolean protocol(String body) {
        return body!=null && (body.startsWith("?OTR?") || body.startsWith("?OTRv") || body.startsWith("?OTR:") || body.startsWith("?OTR,") || body.startsWith("?OTR|"));
    }
    public boolean receive(Account account,MessagePacket packet,boolean forwarded) {
        String body=packet.getBody()==null?null:packet.getBody().content;
        eu.siacs.conversations.xml.Element eme=packet.findChild("encryption","urn:xmpp:eme:0");
        boolean marked=eme!=null && NS.equals(eme.getAttribute("namespace"));
        if(!protocol(body) && !marked)return false;
        Jid from=packet.getFrom(),to=packet.getTo();
        if(forwarded || packet.getType()!=MessagePacket.TYPE_CHAT || from==null || from.isBareJid() || to==null
                || !to.asBareJid().equals(account.getJid().asBareJid()) || from.asBareJid().equals(account.getJid().asBareJid())
                || account.isBlocked(from) || body==null || !protocol(body) || body.getBytes(StandardCharsets.UTF_8).length>128*1024
                || packet.hasChild("delay","urn:xmpp:delay") || packet.hasChild("x","jabber:x:delay"))return true;
        Conversation conversation=service.find(account,from.asBareJid());
        String offerKey=account.getUuid()+"/"+from.asBareJid().toEscapedString();
        if(offers.size()<1024 || offers.containsKey(offerKey)) {
            Map<Jid,Long> offered=offers.get(offerKey);
            if(offered==null){offers.putIfAbsent(offerKey,new ConcurrentHashMap<>());offered=offers.get(offerKey);}
            if(offered.size()<8 || offered.containsKey(from))offered.put(from,System.currentTimeMillis());
        }
        if(conversation==null || conversation.getNextEncryption()!=Message.ENCRYPTION_OTR)return true;
        final String id=packet.getId();
        run(()-> {
            Session session=sessions.get(conversation.getUuid());
            if(session==null) {
                if(!body.startsWith("?OTR?") && !body.startsWith("?OTRv"))return;
                session=open(conversation,from);
            }
            if(!session.peer.equals(from))return; // Never move a live session to another resource implicitly.
            JSONObject response=operation(session,"receive",body,null,null);
            wire(session,response);Status status=update(session,response,null);
            if(response.has("body") && !response.isNull("body") && status.secure) {
                Waiting decoded=new Waiting(response.getString("body"),id,System.currentTimeMillis());
                if(status.verified)display(session,decoded);
                else {
                    int size=decoded.body.getBytes(StandardCharsets.UTF_8).length;
                    if(session.pending.size()>=16 || size>128*1024-session.pendingBytes)throw new IOException("Verify the OTR fingerprint before receiving more messages.");
                    session.pending.add(decoded);session.pendingBytes+=size;
                }
            }
        },new Callback(){public void success(Status ignored){}public void error(String error){
            Session session=sessions.get(conversation.getUuid());if(session==null)return;
            Status old=snapshot(conversation);
            JSONObject response=new JSONObject();try{response.put("secure",old.secure).put("peerFingerprint",old.peerFingerprint).put("ownFingerprint",old.ownFingerprint);}catch(Exception ignored){}
            statuses.put(conversation.getUuid(),new Status(session,response,old.verified,error));service.updateConversationUi();
        }});
        return true;
    }
    private Session current(Conversation conversation,Status expected) throws Exception {
        Session session=sessions.get(conversation.getUuid());
        if(session==null)throw new IOException("Start a new OTR session with an online device.");
        live(session);
        if(expected!=null && (!session.peer.equals(expected.peer) || !session.epoch.equals(expected.epoch)))throw new IOException("The OTR device or connection changed. Review it again.");
        JSONObject response=operation(session,"status",null,null,null);
        if(!response.optBoolean("secure"))throw new IOException("Wait for the peer to complete the OTR session.");
        if(expected!=null && !expected.peerFingerprint.equals(response.optString("peerFingerprint")))throw new IOException("The OTR identity changed. Compare fingerprints again.");
        return session;
    }
    public void approve(Conversation conversation,Status expected,Callback callback) {
        run(()-> {
            Session session=current(conversation,expected);identities.trust(session.account,session.peer.asBareJid().toEscapedString(),expected.peerFingerprint);
            callback.success(update(session,operation(session,"status",null,null,null),null));
        },callback);
    }
    public void authenticate(Conversation conversation,Status expected,String question,byte[] secret,boolean answer,Callback callback) {
        byte[] copy=secret.clone();Arrays.fill(secret,(byte)0);
        run(()-> {
            try {Session session=current(conversation,expected);JSONObject response=operation(session,answer?"answer":"authenticate",null,copy,question);wire(session,response);callback.success(update(session,response,null));}
            finally {Arrays.fill(copy,(byte)0);}
        },callback);
    }
    public void abort(Conversation conversation,Status expected,Callback callback) {
        run(()-> {Session session=current(conversation,expected);JSONObject response=operation(session,"abort",null,null,null);wire(session,response);callback.success(update(session,response,null));},callback);
    }
    public void send(Message message,Callback callback) {
        run(()-> {
            Conversation conversation=(Conversation)message.getConversation();
            if(conversation.getNextEncryption()!=Message.ENCRYPTION_OTR || message.getType()!=Message.TYPE_TEXT || message.edited() || message.needsUploading())throw new IOException("OTR supports live text in direct chats; no attachments or message corrections.");
            Session session=current(conversation,null);Status status=update(session,operation(session,"status",null,null,null),null);
            if(!status.verified)throw new IOException("Compare the OTR fingerprints or complete shared-secret verification before sending.");
            JSONObject response=operation(session,"send",message.getBody(),null,null);wire(session,response);
            message.setCounterpart(session.peer);message.setStatus(Message.STATUS_SEND);conversation.add(message);service.updateConversationUi();
            callback.success(update(session,response,null));
        },callback);
    }
    private void close(Session session,boolean notify) {
        try {JSONObject response=operation(session,"end",null,null,null);if(notify)wire(session,response);}catch(Exception ignored){}
        sessions.remove(session.conversation.getUuid(),session);statuses.remove(session.conversation.getUuid());session.pending.clear();session.pendingBytes=0;
        service.updateConversationUi();
    }
    public void end(Conversation conversation) {run(()-> {Session session=sessions.get(conversation.getUuid());if(session!=null)close(session,true);},null);}
    public void forgetAccount(Account account) {
        removedAccounts.add(account.getUuid());epochs.remove(account.getUuid());
        final List<Session> previous=new ArrayList<>();
        synchronized(sessions) {
            for(Session session:sessions.values())if(session.account==account){previous.add(session);sessions.remove(session.conversation.getUuid(),session);statuses.remove(session.conversation.getUuid());}
        }
        run(()-> {for(Session session:previous)forgetNative(session);identities.forget(account);},null);
    }
    public void peerUnavailable(Account account,Jid peer) {
        final List<Session> previous=new ArrayList<>();
        synchronized(sessions) {
            for(Session session:sessions.values()) {
                if(session.account==account && session.peer.asBareJid().equals(peer.asBareJid()) && (peer.isBareJid() || session.peer.equals(peer))) {
                    previous.add(session);sessions.remove(session.conversation.getUuid(),session);statuses.remove(session.conversation.getUuid());
                }
            }
        }
        String key=account.getUuid()+"/"+peer.asBareJid().toEscapedString();
        if(peer.isBareJid())offers.remove(key);else {Map<Jid,Long> values=offers.get(key);if(values!=null)values.remove(peer);}
        run(()-> {for(Session session:previous)forgetNative(session);service.updateConversationUi();},null);
    }
    private void forgetNative(Session session) {
        try {
            OtrJson.call(new JSONObject().put("operation","end").put("account",session.account.getJid().asBareJid().toEscapedString())
                    .put("peer",session.peer.toEscapedString()).put("epoch",session.epoch));
        }catch(Exception ignored){}
        session.pending.clear();session.pendingBytes=0;
    }
    public void accountState(Account account) {
        if(closed)return;
        final List<Session> previous=new ArrayList<>();
        synchronized(sessions) {
            if(account.isOnlineAndConnected())epochs.put(account.getUuid(),UUID.randomUUID().toString());else epochs.remove(account.getUuid());
            for(Session session:sessions.values())if(session.account==account){previous.add(session);sessions.remove(session.conversation.getUuid(),session);statuses.remove(session.conversation.getUuid());}
        }
        run(()-> {for(Session session:previous)forgetNative(session);},null);
    }
    public void shutdown() {
        final List<Session> previous;
        synchronized(sessions) {closed=true;epochs.clear();previous=new ArrayList<>(sessions.values());sessions.clear();statuses.clear();}
        try {worker.execute(()-> {for(Session session:previous)forgetNative(session);});}catch(RejectedExecutionException ignored){}
        worker.shutdown();
    }
}
