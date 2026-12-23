package eu.siacs.conversations.services;

import android.app.Activity;
import android.app.Instrumentation;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.util.Base64;
import androidx.core.content.FileProvider;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.json.JSONArray;
import org.json.JSONObject;
import org.openintents.openpgp.IOpenPgpService2;
import org.openintents.openpgp.util.OpenPgpApi;
import org.openintents.openpgp.util.OpenPgpServiceConnection;
import eu.siacs.conversations.crypto.ox.OxPayload;
import eu.siacs.conversations.crypto.ox.OxService;
import eu.siacs.conversations.crypto.otr.OtrService;
import eu.siacs.conversations.entities.Account;
import eu.siacs.conversations.entities.Conversation;
import eu.siacs.conversations.entities.Message;
import eu.siacs.conversations.generator.AbstractGenerator;
import eu.siacs.conversations.generator.MessageGenerator;
import eu.siacs.conversations.ui.ConversationsActivity;
import eu.siacs.conversations.xml.Element;
import eu.siacs.conversations.xml.XmlReader;
import eu.siacs.conversations.xmpp.Jid;
import eu.siacs.conversations.xmpp.OnIqPacketReceived;
import eu.siacs.conversations.xmpp.stanzas.IqPacket;
import eu.siacs.conversations.xmpp.stanzas.MessagePacket;

/** Device-only fixture runner. It never uses real accounts or a live XMPP server. */
public final class CryptoProbeInstrumentation extends Instrumentation {
    private Bundle arguments;
    private Fixture backend;
    private File directory;
    private OpenPgpServiceConnection provider;
    private volatile IOpenPgpService2 pgp;
    private PendingIntent pending;
    private boolean done;
    @Override public void onCreate(Bundle arguments) {this.arguments=arguments;super.onCreate(arguments);start();}
    @Override public void onStart() {
        Bundle result=new Bundle();
        try {
            if("true".equals(arguments.getString("cryptoSmoke"))) {
                result.putString("result",smoke().toString());finish(Activity.RESULT_OK,result);return;
            }
            if(!"true".equals(arguments.getString("cryptoProbe"))) {result.putString("result","Use cryptoProbe=true for the isolated device fixture.");finish(Activity.RESULT_OK,result);return;}
            String role=arguments.getString("role","alice");
            if(!role.equals("alice")&&!role.equals("bob"))throw new IOException("Invalid fixture role");
            directory=new File(getTargetContext().getFilesDir(),"crypto-probe");directory.mkdirs();
            backend=fixture(role);
            write(new File(directory,"ready.json"),new JSONObject().put("role",role).put("package",getTargetContext().getPackageName()).put("sdk",android.os.Build.VERSION.SDK_INT));
            long deadline=System.currentTimeMillis()+45*60*1000L;
            while(!done&&System.currentTimeMillis()<deadline) {
                File input=new File(directory,"request.json");
                if(!input.exists()){Thread.sleep(100);continue;}
                JSONObject request=read(input);input.delete();
                String id=request.getString("id");
                JSONObject response=new JSONObject().put("id",id);
                try {response.put("result",command(request)).put("ok",true);}
                catch(Exception error){response.put("ok",false).put("error",(error.getMessage()==null?error.getClass().getSimpleName():error.getMessage())+(backend.providerFailure.isEmpty()?"":" ["+backend.providerFailure+"]"));}
                write(new File(directory,"response-"+id+".json"),response);
            }
            result.putString("result","Fixture stopped");
        }catch(Exception error){result.putString("error",android.util.Log.getStackTraceString(error));}
        finally {
            if(backend!=null){backend.getOtrService().shutdown();backend.getOxService().shutdown();}
            if(provider!=null)provider.unbindFromService();
        }
        finish(Activity.RESULT_OK,result);
    }
    private static JSONObject read(File file)throws Exception {
        if(file.length()>1024*1024)throw new IOException("Fixture input too large");
        byte[] bytes=new byte[(int)file.length()];
        try(FileInputStream input=new FileInputStream(file)){int offset=0,count;while(offset<bytes.length&&(count=input.read(bytes,offset,bytes.length-offset))>0)offset+=count;if(offset!=bytes.length)throw new IOException("Incomplete fixture input");}
        return new JSONObject(new String(bytes,StandardCharsets.UTF_8));
    }
    private static void write(File file,JSONObject value)throws Exception {
        File temp=new File(file.getParentFile(),file.getName()+".tmp");
        try(FileOutputStream output=new FileOutputStream(temp)){output.write(value.toString().getBytes(StandardCharsets.UTF_8));}
        if(!temp.renameTo(file))throw new IOException("Could not publish fixture result");
    }
    private void barrier()throws Exception {barrier(backend);}
    private void barrier(Fixture fixture)throws Exception {
        java.lang.reflect.Field field=OtrService.class.getDeclaredField("worker");field.setAccessible(true);
        ((ExecutorService)field.get(fixture.getOtrService())).submit(()->{}).get(25,TimeUnit.SECONDS);
    }
    private Fixture fixture(String role)throws Exception {
        AtomicReference<Fixture> value=new AtomicReference<>();AtomicReference<Exception> failure=new AtomicReference<>();
        runOnMainSync(()->{try{value.set(new Fixture(getTargetContext(),role));}catch(Exception error){failure.set(error);}});
        if(failure.get()!=null)throw failure.get();return value.get();
    }
    private int relay(Fixture sender,Fixture receiver)throws Exception {
        barrier(sender);int count=0;String xml;
        while((xml=sender.outgoing.poll())!=null) {
            MessagePacket packet=packet(xml.replaceFirst("<message", "<message xmlns='jabber:client'"));
            if(!receiver.getOtrService().receive(receiver.account,packet,false))throw new IOException("Unrecognized OTR fixture frame");
            barrier(receiver);count++;
        }
        return count;
    }
    private void pump(Fixture alice,Fixture bob)throws Exception {
        for(int i=0;i<32;i++)if(relay(alice,bob)+relay(bob,alice)==0)return;
        throw new IOException("OTR fixture did not settle");
    }
    private static void require(boolean value,String error)throws IOException {if(!value)throw new IOException(error);}
    private JSONObject smoke()throws Exception {
        Fixture alice=fixture("alice"),bob=fixture("bob");
        try {
            alice.conversation.next=Message.ENCRYPTION_NONE;
            MessagePacket offer=new MessagePacket();offer.setType(MessagePacket.TYPE_CHAT);offer.setFrom(alice.peer);offer.setTo(alice.account.getJid());offer.setBody("?OTRv23?");
            alice.getOtrService().receive(alice.account,offer,false);alice.conversation.next=Message.ENCRYPTION_OTR;
            otr(callback->alice.getOtrService().start(alice.conversation,alice.peer,callback));pump(alice,bob);
            OtrService.Status a=alice.getOtrService().snapshot(alice.conversation),b=bob.getOtrService().snapshot(bob.conversation);
            require(a.secure&&b.secure,"Native handshake failed");require(a.ownFingerprint.equals(b.peerFingerprint)&&b.ownFingerprint.equals(a.peerFingerprint),"Fingerprint mismatch");
            require(!a.verified&&!b.verified,"Unexpected fixture trust");
            final OtrService.Status expectedA=a;
            otr(callback->alice.getOtrService().authenticate(alice.conversation,expectedA,"Ephemeral fixture","blabber-fixture-shared-secret".getBytes(StandardCharsets.UTF_8),false,callback));pump(alice,bob);
            final OtrService.Status expectedB=bob.getOtrService().snapshot(bob.conversation);
            require("answer".equals(expectedB.smp),"SMP question missing");
            otr(callback->bob.getOtrService().authenticate(bob.conversation,expectedB,"Ephemeral fixture","blabber-fixture-shared-secret".getBytes(StandardCharsets.UTF_8),true,callback));pump(alice,bob);
            require(alice.getOtrService().snapshot(alice.conversation).verified&&bob.getOtrService().snapshot(bob.conversation).verified,"SMP did not verify both peers");
            String text="Android JNI: Grüße 👋";
            Message message=new Message(alice.conversation,text,Message.ENCRYPTION_OTR);
            otr(callback->alice.getOtrService().send(message,callback));pump(alice,bob);
            List<Message> received=new ArrayList<>();bob.conversation.populateWithMessages(received);
            boolean found=false;for(Message value:received)if(text.equals(value.getBody()))found=true;
            require(found,"Authenticated text missing");
            return new JSONObject().put("nativeHandshake",true).put("smpBothPeers",true).put("unicodeText",true).put("ownFingerprint",a.ownFingerprint).put("sdk",android.os.Build.VERSION.SDK_INT);
        }finally {
            for(Fixture value:new Fixture[]{alice,bob}) {
                value.getOtrService().forgetAccount(value.account);barrier(value);value.getOxService().forgetAccount(value.account);
                value.getOtrService().shutdown();value.getOxService().shutdown();
            }
        }
    }
    private JSONObject snapshot()throws Exception {
        barrier();OtrService.Status status=backend.getOtrService().snapshot(backend.conversation);
        JSONObject result=new JSONObject().put("own",backend.account.getJid().toEscapedString()).put("peer",backend.peer.toEscapedString())
                .put("secure",status.secure).put("verified",status.verified).put("ownFingerprint",status.ownFingerprint)
                .put("peerFingerprint",status.peerFingerprint).put("epoch",status.epoch).put("smp",status.smp).put("question",status.question);
        JSONArray outgoing=new JSONArray();String packet;while((packet=backend.outgoing.poll())!=null)outgoing.put(packet);result.put("outgoing",outgoing);
        List<Message> messages=new ArrayList<>();backend.conversation.populateWithMessages(messages);JSONArray displayed=new JSONArray();
        for(Message message:messages)displayed.put(new JSONObject().put("text",message.getBody()).put("encryption",message.getEncryption()).put("status",message.getStatus()));
        result.put("messages",displayed);return result;
    }
    private interface OtrAction {void run(OtrService.Callback callback);}
    private void otr(OtrAction action)throws Exception {
        CountDownLatch ready=new CountDownLatch(1);AtomicReference<String> error=new AtomicReference<>();
        action.run(new OtrService.Callback(){public void success(OtrService.Status ignored){ready.countDown();}public void error(String value){error.set(value);ready.countDown();}});
        if(!ready.await(30,TimeUnit.SECONDS))throw new IOException("OTR fixture timed out");if(error.get()!=null)throw new IOException(error.get());
    }
    private void bindProvider()throws Exception {
        if(pgp!=null)return;
        CountDownLatch ready=new CountDownLatch(1);AtomicReference<String> error=new AtomicReference<>();
        provider=new OpenPgpServiceConnection(getTargetContext(),"org.sufficientlysecure.keychain",new OpenPgpServiceConnection.OnBound(){
            public void onBound(IOpenPgpService2 service){pgp=service;backend.pgp=service;ready.countDown();}
            public void onError(Exception failure){error.set(failure.getMessage());ready.countDown();}
        });
        runOnMainSync(()->provider.bindToService());
        if(!ready.await(10,TimeUnit.SECONDS)||pgp==null)throw new IOException("OpenKeychain connection: "+error.get());
    }
    private interface OxAction<T>{void run(OxService.Callback<T> callback);}
    private <T> T ox(OxAction<T> action)throws Exception {
        bindProvider();pending=null;CountDownLatch ready=new CountDownLatch(1);AtomicReference<T> value=new AtomicReference<>();AtomicReference<String> error=new AtomicReference<>();
        action.run(new OxService.Callback<T>(){
            public void success(T result){value.set(result);ready.countDown();}
            public void error(String result){error.set(result);ready.countDown();}
            public void interaction(PendingIntent intent){pending=intent;ready.countDown();}
        });
        if(!ready.await(60,TimeUnit.SECONDS))throw new IOException("OpenPGP fixture timed out");
        if(pending!=null)throw new IOException("PROVIDER_INTERACTION_REQUIRED");if(error.get()!=null)throw new IOException(error.get());return value.get();
    }
    private JSONObject command(JSONObject request)throws Exception {
        switch(request.getString("operation")) {
            case "status":return snapshot();
            case "otr-start":
                backend.conversation.next=Message.ENCRYPTION_NONE;
                MessagePacket offered=new MessagePacket();offered.setType(MessagePacket.TYPE_CHAT);offered.setFrom(backend.peer);offered.setTo(backend.account.getJid());offered.setBody("?OTRv23?");
                backend.getOtrService().receive(backend.account,offered,false);backend.conversation.next=Message.ENCRYPTION_OTR;
                otr(callback->backend.getOtrService().start(backend.conversation,backend.peer,callback));return snapshot();
            case "otr-deliver":
                backend.conversation.next=Message.ENCRYPTION_OTR;
                backend.getOtrService().receive(backend.account,packet(request.getString("packet")),request.optBoolean("forwarded",false));return snapshot();
            case "otr-send":
                backend.conversation.next=Message.ENCRYPTION_OTR;
                Message text=new Message(backend.conversation,request.getString("text"),Message.ENCRYPTION_OTR);
                otr(callback->backend.getOtrService().send(text,callback));return snapshot();
            case "otr-approve":
                OtrService.Status expected=backend.getOtrService().snapshot(backend.conversation);
                otr(callback->backend.getOtrService().approve(backend.conversation,expected,callback));return snapshot();
            case "otr-authenticate":case "otr-answer":
                OtrService.Status current=backend.getOtrService().snapshot(backend.conversation);
                byte[] secret=request.getString("secret").getBytes(StandardCharsets.UTF_8);
                otr(callback->backend.getOtrService().authenticate(backend.conversation,current,request.optString("question",""),secret,"otr-answer".equals(request.optString("operation")),callback));return snapshot();
            case "otr-disconnect":
                backend.account.online=false;backend.getOtrService().accountState(backend.account);return snapshot();
            case "otr-reconnect":
                backend.account.online=true;backend.getOtrService().accountState(backend.account);return snapshot();
            case "otr-peer-offline":backend.getOtrService().peerUnavailable(backend.account,backend.peer);return snapshot();
            case "otr-end":backend.getOtrService().end(backend.conversation);return snapshot();
            case "configure-ox":
                backend.account.setPgpSignId(Long.parseUnsignedLong(request.getString("ownKeyId"),16));
                JSONArray keys=request.getJSONArray("keys");for(int i=0;i<keys.length();i++)backend.register(keys.getJSONObject(i));
                return new JSONObject().put("configured",true);
            case "ox-prepare":
                backend.conversation.next=Message.ENCRYPTION_OX;
                OxService.Setup setup=this.<OxService.Setup>ox(callback->backend.getOxService().prepare(backend.conversation,callback));
                backend.getOxService().trust(backend.conversation,setup);
                return new JSONObject().put("approvedPeerKeys",setup.peerKeys.size()).put("approvedOwnKeys",setup.ownKeys.size());
            case "ox-send":
                backend.conversation.next=Message.ENCRYPTION_OX;
                Message message=new Message(backend.conversation,request.getString("text"),Message.ENCRYPTION_OX);
                this.<Message>ox(callback->backend.getOxService().encrypt(message,null,callback));return snapshot();
            case "ox-deliver":
                bindProvider();MessagePacket packet=packet(request.getString("packet"));
                Message incoming=new Message(backend.conversation,packet.findChildContent("openpgp",OxPayload.NS),Message.ENCRYPTION_OX,Message.STATUS_RECEIVED);
                incoming.setCounterpart(packet.getFrom());incoming.setTime(request.optLong("time",System.currentTimeMillis()));
                String body=backend.getOxService().decrypt(incoming,null);return new JSONObject().put("text",body);
            case "foreground":
                startActivitySync(new Intent(getTargetContext(),ConversationsActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));return new JSONObject().put("started",true);
            case "provider-interaction":
                if(pending==null)throw new IOException("No pending provider action");
                runOnMainSync(()->{try{pending.send();}catch(Exception error){throw new IllegalStateException(error);}});return new JSONObject().put("started",true);
            case "provider-import":
                File key=new File(getTargetContext().getCacheDir(),"crypto-probe-import/"+request.getString("file"));
                if(!key.isFile()||key.length()>512*1024)throw new IOException("Missing fixture import file");
                Intent intent=new Intent(Intent.ACTION_VIEW).setPackage("org.sufficientlysecure.keychain")
                        .setDataAndType(FileProvider.getUriForFile(getTargetContext(),getTargetContext().getPackageName()+".files",key),"application/pgp-keys")
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_GRANT_READ_URI_PERMISSION);
                runOnMainSync(()->getTargetContext().startActivity(intent));return new JSONObject().put("started",true);
            case "cleanup":backend.getOtrService().forgetAccount(backend.account);backend.getOxService().forgetAccount(backend.account);barrier();return new JSONObject().put("removedFixtureIdentity",true);
            case "finish":done=true;return new JSONObject().put("stopped",true);
            default:throw new IOException("Unknown fixture operation");
        }
    }
    static Element element(String xml)throws Exception {
        if(xml.getBytes(StandardCharsets.UTF_8).length>1024*1024)throw new IOException("Fixture XML too large");
        XmlReader reader=new XmlReader();reader.setInputStream(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));return reader.readElement(reader.readTag());
    }
    static MessagePacket packet(String xml)throws Exception {
        Element element=element(xml);if(!"message".equals(element.getName()))throw new IOException("Not a message packet");
        MessagePacket packet=new MessagePacket();packet.setAttributes(element.getAttributes());packet.getChildren().addAll(element.getChildren());return packet;
    }
    static final class Actor extends Account {
        volatile boolean online=true;
        Actor(String role)throws Exception {
            super(Jid.of(role+"@blabber-probe.invalid/Android"),"");
            java.lang.reflect.Field uuid=eu.siacs.conversations.entities.AbstractEntity.class.getDeclaredField("uuid");uuid.setAccessible(true);
            uuid.set(this,role.equals("alice")?"ffffffff-0000-0000-0000-000000000001":"ffffffff-0000-0000-0000-000000000002");
        }
        @Override public boolean isOnlineAndConnected(){return online;}
        @Override public State getStatus(){return online?State.ONLINE:State.OFFLINE;}
    }
    static final class Chat extends Conversation {
        volatile int next=Message.ENCRYPTION_OTR;
        Chat(Actor account,Jid peer){super("Crypto Probe",account,peer.asBareJid(),Conversation.MODE_SINGLE);}
        @Override public int getNextEncryption(){return next;}
    }
    static final class Fixture extends XmppConnectionService {
        final Actor account;final Jid peer;final Chat conversation;
        final ConcurrentLinkedQueue<String> outgoing=new ConcurrentLinkedQueue<>();
        final Map<String,String> nodes=new HashMap<>();
        IOpenPgpService2 pgp;
        volatile String providerFailure="";
        final NotificationService notifications;
        Fixture(Context context,String role)throws Exception {
            attachBaseContext(context);account=new Actor(role);peer=Jid.of((role.equals("alice")?"bob":"alice")+"@blabber-probe.invalid/Android");conversation=new Chat(account,peer);
            notifications=new NotificationService(this){@Override public void push(Message message){}};
        }
        @Override public Conversation find(Account ignored,Jid jid){return jid.asBareJid().equals(peer.asBareJid())?conversation:null;}
        @Override public void updateConversationUi(){}
        @Override public NotificationService getNotificationService(){return notifications;}
        @Override public boolean indicateReceived(){return false;}
        @Override public OpenPgpApi getOpenPgpApi(){return pgp==null?null:new OpenPgpApi(this,pgp){
            @Override public Intent executeApi(Intent request,java.io.InputStream input,java.io.OutputStream output) {
                Intent result=super.executeApi(request,input,output);
                org.openintents.openpgp.OpenPgpError error=result.getParcelableExtra(OpenPgpApi.RESULT_ERROR);
                providerFailure=error==null?"":request.getAction()+"/"+error.getErrorId()+": "+error.getMessage();return result;
            }
        };}
        @Override public void sendMessagePacket(Account ignored,MessagePacket packet){outgoing.add(packet.toString());}
        @Override public void sendMessage(Message message){MessagePacket packet=new MessageGenerator(this).generateOxChat(message);if(packet==null)throw new IllegalStateException("No encrypted OX packet");outgoing.add(packet.toString());}
        synchronized void register(JSONObject key)throws Exception {
            String owner=key.getString("jid"),fp=key.getString("fingerprint");
            Element data=new Element("pubkey",OxPayload.NS);data.addChild("data",OxPayload.NS).setContent(key.getString("data"));nodes.put(owner+"/"+OxPayload.KEYS+":"+fp,data.toString());
            String current=nodes.get(owner+"/"+OxPayload.KEYS);Element list=current==null?new Element("public-keys-list",OxPayload.NS):element(current);
            list.addChild("pubkey-metadata",OxPayload.NS).setAttribute("v4-fingerprint",fp).setAttribute("date",AbstractGenerator.getTimestamp(System.currentTimeMillis()));nodes.put(owner+"/"+OxPayload.KEYS,list.toString());
        }
        @Override public synchronized void sendIqPacket(Account ignored,IqPacket request,OnIqPacketReceived callback) {
            IqPacket response=new IqPacket(IqPacket.TYPE.RESULT);response.setFrom(request.getTo());response.setTo(account.getJid());response.setId(request.getId());
            try {
                String owner=request.getTo().asBareJid().toEscapedString();Element pubsub=request.findChild("pubsub","http://jabber.org/protocol/pubsub");
                Element items=pubsub.findChild("items");Element publish=pubsub.findChild("publish");
                if(items!=null) {
                    String node=items.getAttribute("node"),payload=nodes.get(owner+"/"+node);
                    if(payload==null)throw new IOException("item-not-found");
                    response.addChild("pubsub","http://jabber.org/protocol/pubsub").addChild("items").setAttribute("node",node).addChild("item").setAttribute("id","current").addChild(element(payload));
                }else if(publish!=null) {
                    String node=publish.getAttribute("node");Element value=publish.findChild("item").getChildren().get(0);
                    if(OxPayload.KEYS.equals(node))for(Element key:value.getChildren())if(!nodes.containsKey(owner+"/"+OxPayload.KEYS+":"+key.getAttribute("v4-fingerprint")))throw new IOException("data-before-metadata");
                    nodes.put(owner+"/"+node,value.toString());
                }else throw new IOException("unsupported");
            }catch(Exception error){response=new IqPacket(IqPacket.TYPE.ERROR);response.setFrom(request.getTo());response.addChild("error").setAttribute("type","cancel").addChild("item-not-found","urn:ietf:params:xml:ns:xmpp-stanzas");}
            callback.onIqPacketReceived(account,response);
        }
    }
}
