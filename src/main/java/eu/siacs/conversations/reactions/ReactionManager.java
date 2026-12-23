package eu.siacs.conversations.reactions;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;
import android.util.Pair;
import eu.siacs.conversations.entities.Account;
import eu.siacs.conversations.entities.Conversation;
import eu.siacs.conversations.entities.Message;
import eu.siacs.conversations.entities.MucOptions;
import eu.siacs.conversations.services.XmppConnectionService;
import eu.siacs.conversations.xml.Element;
import eu.siacs.conversations.xml.Namespace;
import eu.siacs.conversations.xmpp.Jid;
import eu.siacs.conversations.xmpp.stanzas.MessagePacket;

public final class ReactionManager {
    private final XmppConnectionService service;
    private final ReactionStore store;
    private final List<Pair<WeakReference<MucOptions.User>,String>> sessions = new ArrayList<>();
    public ReactionManager(XmppConnectionService service) {
        this(service, new ReactionStore(service.databaseBackend.getWritableDatabase()));
    }
    public ReactionManager(XmppConnectionService service, ReactionStore store) { this.service=service; this.store=store; }
    public ReactionStore store() { return store; }
    public static boolean eligible(Message message) {
        return message != null && !message.isOpenPgpOx() && message.getEncryption()!=Message.ENCRYPTION_OTR && message.getType()!=Message.TYPE_STATUS && message.getType()!=Message.TYPE_RTP_SESSION
                && !message.isPrivateMessage() && !message.isMessageDeleted()
                && (message.getStatus()==Message.STATUS_RECEIVED || message.getStatus()==Message.STATUS_SEND
                || message.getStatus()==Message.STATUS_SEND_RECEIVED || message.getStatus()==Message.STATUS_SEND_DISPLAYED);
    }
    public String target(Message message) {
        if (!eligible(message)) return null;
        List<String> ids=store.aliases(message); return ids.isEmpty()?null:ids.get(0);
    }
    public String ownIdentity(Conversation conversation) { return "jid:"+conversation.getAccount().getJid().asBareJid().toEscapedString(); }
    public List<String> own(Message message) {
        String own=ownIdentity((Conversation)message.getConversation());
        for (ReactionStore.Entry entry:store.get(message)) if (entry.sender.equals(own)) return entry.emojis;
        return Collections.emptyList();
    }
    public boolean toggle(Message message, String emoji) {
        if (!EmojiCatalog.get(service).contains(emoji)) return false;
        List<String> values=new ArrayList<>(own(message));
        if (!values.remove(emoji)) values.add(emoji);
        return send(message,values);
    }
    public boolean send(Message message, List<String> values) {
        String target=target(message); Conversation conversation=(Conversation)message.getConversation();
        Account account=conversation.getAccount();
        if (target==null || values.size()>32 || account.getStatus()!=Account.State.ONLINE
                || account.getXmppConnection()==null) return false;
        for(String emoji:values) if(!EmojiCatalog.get(service).contains(emoji)) return false;
        boolean group=conversation.getMode()==Conversation.MODE_MULTI;
        if(group && !conversation.getMucOptions().online()) return false;
        MessagePacket packet=new MessagePacket(); packet.setId(UUID.randomUUID().toString());
        packet.setFrom(account.getJid()); packet.setTo(conversation.getJid().asBareJid());
        packet.setType(group?MessagePacket.TYPE_GROUPCHAT:MessagePacket.TYPE_CHAT);
        packet.addChild(new ReactionPayload(target,values).element()); packet.addChild("store","urn:xmpp:hints");
        service.sendMessagePacket(account,packet);
        store.save(conversation.getUuid(),target,new ReactionStore.Entry(ownIdentity(conversation),
                service.getString(eu.siacs.conversations.R.string.reaction_you),values,System.currentTimeMillis(),packet.getId()));
        service.updateConversationUi(); return true;
    }
    /** Reaction-only events never become message bodies, unread counters or notifications. */
    public boolean consume(Account account, Conversation conversation, MessagePacket packet, long timestamp, boolean delayed) {
        if(packet.findChild("reactions",ReactionPayload.NAMESPACE)==null) return false;
        if(packet.hasChild("encrypted", "eu.siacs.conversations.axolotl") || packet.hasChild("x","jabber:x:encrypted")
                || packet.hasChild("openpgp","urn:xmpp:openpgp:0")) return false;
        ReactionPayload update=ReactionPayload.read(packet,EmojiCatalog.get(service));
        if(update==null || !ReactionPayload.validId(packet.getId())) return true;
        Jid from=packet.getFrom(),to=packet.getTo(); String identity,name;
        if(from==null || to==null) return true;
        if(conversation.getMode()==Conversation.MODE_MULTI) {
            if(!to.asBareJid().equals(account.getJid().asBareJid()) || packet.getType()!=MessagePacket.TYPE_GROUPCHAT || !from.asBareJid().equals(conversation.getJid().asBareJid()) || from.isBareJid()) return true;
            identity=occupant(conversation,from,packet,delayed); if(identity==null) return true;
            name=from.getResource();
        } else {
            if(packet.getType()!=MessagePacket.TYPE_CHAT || packet.hasChild("x",Namespace.MUC_USER)) return true;
            Jid own=account.getJid().asBareJid(),peer=conversation.getJid().asBareJid();
            // Sent carbons address the peer, received reactions address this account.
            if(!((from.asBareJid().equals(peer)&&to.asBareJid().equals(own))
                    || (from.asBareJid().equals(own)&&to.asBareJid().equals(peer)))) return true;
            identity="jid:"+from.asBareJid().toEscapedString(); name=from.asBareJid().toEscapedString();
        }
        if(identity.equals(ownIdentity(conversation))) name=service.getString(eu.siacs.conversations.R.string.reaction_you);
        if(store.save(conversation.getUuid(),update.target,new ReactionStore.Entry(identity,name,update.emojis,timestamp,packet.getId()))) service.updateConversationUi();
        return true;
    }
    private synchronized String occupant(Conversation room,Jid from,MessagePacket packet,boolean delayed) {
        Element id=packet.findChild("occupant-id","urn:xmpp:occupant-id:0");
        if(id!=null && room.getMucOptions().hasFeature("urn:xmpp:occupant-id:0") && ReactionPayload.validId(id.getAttribute("id"))) {
            String ownId=room.getMucOptions().getSelf().getOccupantId();
            return id.getAttribute("id").equals(ownId) ? ownIdentity(room) : "occupant:"+id.getAttribute("id");
        }
        Element user=packet.findChild("x",Namespace.MUC_USER),item=user==null?null:user.findChild("item");
        Jid real=item==null?null:item.getAttributeAsJid("jid");
        if(real!=null) return "jid:"+real.asBareJid().toEscapedString();
        if(delayed) return null;
        if(room.getMucOptions().isSelf(from)) return ownIdentity(room);
        MucOptions.User current=room.getMucOptions().findUserByFullJid(from); if(current==null) return null;
        if(current.getRealJid()!=null) return "jid:"+current.getRealJid().asBareJid().toEscapedString();
        for(Iterator<Pair<WeakReference<MucOptions.User>,String>> i=sessions.iterator();i.hasNext();) {
            Pair<WeakReference<MucOptions.User>,String> session=i.next(); MucOptions.User value=session.first.get();
            if(value==null) i.remove(); else if(value==current) return session.second;
        }
        String key="session:"+UUID.randomUUID(); sessions.add(Pair.create(new WeakReference<>(current),key)); return key;
    }
}
