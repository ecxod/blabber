package de.xmpp.blabber.services;

import android.os.Handler;
import android.os.Looper;
import java.lang.ref.WeakReference;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.json.JSONObject;
import org.unifiedpush.android.connector.UnifiedPush;
import de.xmpp.blabber.entities.Account;
import de.xmpp.blabber.entities.Conversation;
import de.xmpp.blabber.xml.Element;
import de.xmpp.blabber.xml.Namespace;
import de.xmpp.blabber.xmpp.Jid;
import de.xmpp.blabber.xmpp.forms.Data;
import de.xmpp.blabber.xmpp.stanzas.IqPacket;

/** Both distributions use the same provider policy and authenticated XEP-0357 registration. */
public final class PushManagementService {
    public static final String APP_SERVER = "push-android.xmpp.de";
    public static final String FORM_TYPE = "urn:blabber:webpush:1";
    public static final String VAPID_PUBLIC = "BACjWPNe-pQ8TMQ8oh1srxfP-j8ihdPsEJDV-TMCU2bXw77Ip6-1x57OohGNptHV76Gh9BIGHwFFdSSS3Yi75SY";
    private static WeakReference<PushManagementService> running = new WeakReference<>(null);
    private final XmppConnectionService service;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Set<String> requested = new HashSet<>();
    private final Set<String> inFlight = new HashSet<>();
    private final Set<String> enabledThisSession = new HashSet<>();
    private final java.util.Map<String,Integer> attempts=new java.util.HashMap<>();
    private volatile boolean closed;
    private final DeferredCallQueue calls = new DeferredCallQueue();
    private final java.util.Map<String,String> sessions = new java.util.HashMap<>();

    public PushManagementService(XmppConnectionService service) { this.service = service; }
    void initialize() {
        running = new WeakReference<>(this);
        synchronizeAccounts();
    }
    public static boolean endpointChanged(String instance) {
        PushManagementService manager = running.get();
        if (manager == null || manager.closed) return false;
        manager.main.post(() -> {
            if (manager.closed) { PushSyncJob.schedule(manager.service.getApplicationContext(), false); return; }
            for (java.util.Iterator<String> iterator = manager.enabledThisSession.iterator(); iterator.hasNext();) {
                if (iterator.next().startsWith(instance + ":")) iterator.remove();
            }
            Account account = manager.service.findAccountByUuid(instance);
            if (account != null && account.isEnabled()) {
                manager.service.beginPushSync(false);
                manager.registerPushTokenOnServer(account);
            }
        });
        return true;
    }
    public String provider() {
        List<String> distributors = UnifiedPush.getDistributors(service);
        return PushPolicy.select(service.getPackageName(), distributors, UnifiedPush.getSavedDistributor(service));
    }
    public static void stateChanged() {
        PushManagementService manager=running.get();
        if(manager!=null && !manager.closed)manager.main.post(()->{if(!manager.closed)manager.service.updateAccountUi();});
    }
    void unregisterAccount(Account account) {
        NativePushState state=new NativePushState(service);
        JSONObject registration=state.read(account.getUuid());
        if(account.isOnlineAndConnected()) {
            String node=registration.optString("node");
            if(!node.isEmpty())service.sendIqPacket(account,service.getIqGenerator().disablePush(Jid.of(APP_SERVER),node),(a,result)->{});
            IqPacket unregister=new IqPacket(IqPacket.TYPE.SET);unregister.setTo(Jid.of(APP_SERVER));
            Element command=unregister.addChild("command",Namespace.COMMANDS);command.setAttribute("node","unregister-webpush");command.setAttribute("action","execute");
            Data form=new Data();form.setAttribute("type","submit");form.setFormType(FORM_TYPE);form.put("installation",state.installation());command.addChild(form);
            service.sendIqPacket(account,unregister,(a,result)->{});
        }
        state.remove(account.getUuid());
        try{UnifiedPush.unregister(service,account.getUuid());}catch(RuntimeException ignored){}
    }
    public void retryRegistration() {
        main.post(() -> {
            if(closed)return;
            requested.clear();enabledThisSession.clear();attempts.clear();
            service.beginPushSync(false);
            for(Account account:service.getAccounts())if(account.isEnabled())register(account);
        });
    }
    public void selectDistributor(String selected) {
        main.post(()-> {
            List<String> providers=UnifiedPush.getDistributors(service);
            if(closed || !providers.contains(selected) || providers.contains(service.getPackageName()))return;
            changeDistributor(selected);
            retryRegistration();
        });
    }
    private void changeDistributor(String selected) {
        String previous=UnifiedPush.getSavedDistributor(service);
        NativePushState state=new NativePushState(service);
        if(previous!=null && !previous.equals(selected))for(String instance:state.instances()) {
            try{UnifiedPush.unregister(service,instance);}catch(RuntimeException ignored){}
            state.resetEndpoint(instance);
        }
        UnifiedPush.saveDistributor(service,selected);
        requested.clear();enabledThisSession.clear();attempts.clear();
    }
    public void synchronizeAccounts() {
        NativePushState state = new NativePushState(service);
        Set<String> enabled = new HashSet<>();
        for (Account account : service.getAccounts()) {
            if (account.isEnabled()) enabled.add(account.getUuid());
            else if(state.known(account.getUuid()))unregisterAccount(account);
        }
        for (String instance : state.instances()) {
            if (!enabled.contains(instance)) {
                state.remove(instance);
                try { UnifiedPush.unregister(service, instance); } catch (RuntimeException ignored) {}
            }
        }
        for (String instance : enabled) state.allow(instance);
    }
    void registerPushTokenOnServer(Account account) {
        main.post(() -> register(account));
    }
    void onBound(Account account) {
        main.post(() -> {
            sessions.put(account.getUuid(), java.util.UUID.randomUUID().toString());
            attempts.keySet().removeIf(key->key.startsWith(account.getUuid()+":"));
            for (java.util.Iterator<String> it=enabledThisSession.iterator();it.hasNext();) if(it.next().startsWith(account.getUuid()+":"))it.remove();
            for (java.util.Iterator<String> it=inFlight.iterator();it.hasNext();) if(it.next().startsWith(account.getUuid()+":"))it.remove();
            register(account);
        });
    }
    private void register(Account account) {
        if (closed || !account.isEnabled()) return;
        NativePushState state = new NativePushState(service);
        state.allow(account.getUuid());
        String provider = provider();
        if (provider == null) {
            state.status(account.getUuid(), "provider-required");
            service.updateAccountUi();
            return;
        }
        if (!provider.equals(UnifiedPush.getSavedDistributor(service))) {
            changeDistributor(provider);
        }
        if (requested.add(account.getUuid())) {
            try { UnifiedPush.register(service, account.getUuid(), "Blabber", VAPID_PUBLIC); }
            catch (RuntimeException ignored) { state.status(account.getUuid(), "provider-error"); }
        }
        if (!available(account)) {
            if(account.isOnlineAndConnected() && !account.getXmppConnection().getFeatures().push())state.status(account.getUuid(),"unsupported");
            service.updateAccountUi();
            return;
        }
        JSONObject endpoint = state.read(account.getUuid());
        String revision = endpoint.optString("revision");
        String session = sessions.get(account.getUuid());
        if(session==null) {session=java.util.UUID.randomUUID().toString();sessions.put(account.getUuid(),session);}
        final String registrationSession=session;
        String key = account.getUuid() + ":" + revision + ":" + session;
        if (revision.isEmpty() || inFlight.contains(key) || enabledThisSession.contains(key)) return;
        inFlight.add(key);
        int attempt=attempts.getOrDefault(key,0)+1;attempts.put(key,attempt);
        final boolean[] completed={false};
        IqPacket register = new IqPacket(IqPacket.TYPE.SET);
        register.setTo(Jid.of(APP_SERVER));
        Element command = register.addChild("command", Namespace.COMMANDS);
        command.setAttribute("node", "register-webpush");
        command.setAttribute("action", "execute");
        Data form = new Data();
        form.setAttribute("type", "submit");
        form.setFormType(FORM_TYPE);
        form.put("installation", state.installation());
        form.put("endpoint", endpoint.optString("endpoint"));
        if (!endpoint.optString("p256dh").isEmpty()) {
            form.put("p256dh", endpoint.optString("p256dh"));
            form.put("auth", endpoint.optString("auth"));
        }
        command.addChild(form);
        service.sendIqPacket(account, register, (a, response) -> main.post(() -> {
            if (closed || !a.isEnabled() || !registrationSession.equals(sessions.get(a.getUuid())) || !revision.equals(state.read(a.getUuid()).optString("revision"))) {
                completed[0]=true;inFlight.remove(key);
                return;
            }
            Element resultCommand = response.findChild("command", Namespace.COMMANDS);
            Element x = resultCommand == null ? null : resultCommand.findChild("x", Namespace.DATA);
            Data result = x == null ? null : Data.parse(x);
            String node = result == null ? null : result.getValue("node");
            String secret = result == null ? null : result.getValue("secret");
            String jid = result == null ? null : result.getValue("jid");
            if (response.getType() != IqPacket.TYPE.RESULT || !APP_SERVER.equals(jid)
                    || node == null || node.isEmpty() || secret == null || secret.isEmpty()) {
                completed[0]=true;
                Element error=response.findChild("error");
                failed(state, a, key, "gateway-error",error!=null && "wait".equals(error.getAttribute("type")));
                return;
            }
            service.sendIqPacket(a, service.getIqGenerator().enablePush(Jid.of(APP_SERVER), node, secret),
                    (enabledAccount, ack) -> main.post(() -> {
                        completed[0]=true;inFlight.remove(key);
                        if (closed || !enabledAccount.isEnabled() || !registrationSession.equals(sessions.get(a.getUuid()))
                                || !revision.equals(state.read(a.getUuid()).optString("revision"))) return;
                        if (ack.getType() == IqPacket.TYPE.RESULT && state.acknowledge(a.getUuid(), revision, node, secret)) {
                            enabledThisSession.add(key);
                        } else state.status(a.getUuid(), "server-error");
                        service.updateAccountUi();
                    }));
        }));
        // Bound registration work even if a server never answers. Do not retry in a tight loop.
        main.postDelayed(() -> { if (!completed[0] && inFlight.remove(key)) {completed[0]=true;state.status(account.getUuid(), revision, "timeout");service.updateAccountUi();} }, 25_000L);
    }
    private void failed(NativePushState state, Account account, String key, String status, boolean temporary) {
        inFlight.remove(key);
        state.status(account.getUuid(), status);
        service.updateAccountUi();
        int attempt=attempts.getOrDefault(key,3);
        if(temporary && attempt<3) {
            inFlight.add(key);
            // Some UP distributors announce their endpoint just before their first stream subscribes.
            // A wait error is transient; stop after three attempts and never poll permanently.
            main.postDelayed(()-> {
                inFlight.remove(key);
                String current=account.getUuid()+":"+state.read(account.getUuid()).optString("revision")+":"+sessions.get(account.getUuid());
                if(!closed && account.isEnabled() && key.equals(current) && !enabledThisSession.contains(key))register(account);
            },attempt*3000L);
        }
    }
    public boolean hasPending() { return !inFlight.isEmpty() || calls.hasPending(System.currentTimeMillis()); }
    public void observeCall(Account account, Jid from, Element element, boolean catchup, String remoteId, String serverId, long timestamp) {
        calls.observe(account.getUuid(),account.getJid(),from,element,catchup,remoteId,serverId,timestamp,System.currentTimeMillis());
    }
    void deliverPendingCalls() {
        java.util.Set<String> complete=new java.util.HashSet<>();
        for(String uuid:calls.accounts(System.currentTimeMillis())) {
            Account account=service.findAccountByUuid(uuid);
            if(account!=null && account.isOnlineAndConnected() && !service.getMessageArchiveService().inCatchup(account))complete.add(uuid);
        }
        for(DeferredCallQueue.Call call:calls.take(complete,System.currentTimeMillis())) {
            Account account=service.findAccountByUuid(call.account);
            if(account!=null && account.isEnabled())service.getJingleConnectionManager().deliverMessage(account,account.getJid(),call.from,call.proposal,call.remoteId,call.serverId,call.timestamp);
        }
    }
    public boolean ready(Account account) { return new NativePushState(service).read(account.getUuid()).optBoolean("ready"); }
    public boolean available(Account account) {
        return account.isEnabled() && account.getXmppConnection() != null
                && account.getXmppConnection().getFeatures().push() && provider() != null;
    }
    public boolean isStub() { return false; }
    public void registerPushTokenOnServer(Conversation conversation) {
        main.post(() -> {
            if(closed || !conversation.getAccount().isEnabled() || !conversation.getMucOptions().online())return;
            String roomSession=sessions.get(conversation.getAccount().getUuid());
            String key=conversation.getAccount().getUuid()+":muc:"+conversation.getUuid()+":"+roomSession;
            if(!enabledThisSession.add(key))return;
            inFlight.add(key);
            IqPacket query=new IqPacket(IqPacket.TYPE.GET);
            query.setTo(conversation.getJid().asBareJid());query.addChild("query",MucOfflineRegistration.REGISTER);
            service.sendIqPacket(conversation.getAccount(),query,(account,response)->main.post(()-> {
                if(closed || !java.util.Objects.equals(roomSession,sessions.get(account.getUuid()))) {inFlight.remove(key);return;}
                IqPacket submit=MucOfflineRegistration.submit(conversation.getJid(),conversation.getMucOptions().getActualNick(),response);
                if(submit==null) {inFlight.remove(key);return;}
                service.sendIqPacket(account,submit,(a,result)->main.post(()->inFlight.remove(key)));
            }));
            main.postDelayed(()->inFlight.remove(key),25_000L);
        });
    }
    void connectionClosed() { enabledThisSession.clear(); }
    void close() {
        closed = true;
        if (running.get() == this) running.clear();
        main.removeCallbacksAndMessages(null);
        inFlight.clear();
        calls.clear();
        sessions.clear();
        attempts.clear();
    }
}
