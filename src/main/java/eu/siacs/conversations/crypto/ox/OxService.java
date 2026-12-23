package eu.siacs.conversations.crypto.ox;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.util.Base64;
import androidx.core.content.FileProvider;
import org.json.JSONArray;
import org.json.JSONObject;
import org.openintents.openpgp.OpenPgpDecryptionResult;
import org.openintents.openpgp.OpenPgpSignatureResult;
import org.openintents.openpgp.util.OpenPgpApi;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import eu.siacs.conversations.entities.Account;
import eu.siacs.conversations.entities.Conversation;
import eu.siacs.conversations.entities.Message;
import eu.siacs.conversations.generator.AbstractGenerator;
import eu.siacs.conversations.services.XmppConnectionService;
import eu.siacs.conversations.xml.Element;
import eu.siacs.conversations.xmpp.Jid;
import eu.siacs.conversations.xmpp.stanzas.IqPacket;

/** PEP discovery/publication and OpenKeychain integration. Private keys never leave the provider. */
public final class OxService {
    private static final String PUBSUB = "http://jabber.org/protocol/pubsub";
    private final XmppConnectionService service;
    private final SharedPreferences preferences;
    private final ExecutorService worker = Executors.newFixedThreadPool(2);

    public interface Callback<T> {
        void success(T value);
        void error(String message);
        void interaction(PendingIntent intent);
    }

    public static final class NeedsInteraction extends IOException {
        public final PendingIntent intent;
        NeedsInteraction(PendingIntent intent) { super("Unlock or authorize OpenKeychain to continue."); this.intent = intent; }
    }

    public OxService(XmppConnectionService service) {
        this.service = service;
        this.preferences = service.getSharedPreferences("openpgp-ox-public-keys", Context.MODE_PRIVATE);
    }

    private interface Operation<T> { T run() throws Exception; }
    private <T> void execute(Operation<T> operation, Callback<T> callback) {
        worker.execute(() -> {
            try { callback.success(operation.run()); }
            catch (NeedsInteraction error) { callback.interaction(error.intent); }
            catch (Exception error) { callback.error(error.getMessage() == null ? "OpenPGP/OX operation failed." : error.getMessage()); }
        });
    }

    private static final class LimitedOutput extends OutputStream {
        private final ByteArrayOutputStream data = new ByteArrayOutputStream();
        private final int limit;
        LimitedOutput(int limit) { this.limit = limit; }
        @Override public void write(int value) throws IOException {
            if (data.size() >= limit) throw new IOException("OpenPGP result is too large");
            data.write(value);
        }
        @Override public void write(byte[] bytes, int offset, int length) throws IOException {
            if (length > limit - data.size()) throw new IOException("OpenPGP result is too large");
            data.write(bytes, offset, length);
        }
        byte[] bytes() { return data.toByteArray(); }
    }

    private Intent api(Intent params, byte[] input, LimitedOutput output) throws IOException {
        OpenPgpApi api = service.getOpenPgpApi();
        if (api == null) throw new IOException("OpenKeychain is not connected. Open it and authorize Blabber.");
        Intent result = api.executeApi(params, input == null ? null : new ByteArrayInputStream(input), output);
        int code = result.getIntExtra(OpenPgpApi.RESULT_CODE, OpenPgpApi.RESULT_CODE_ERROR);
        if (code == OpenPgpApi.RESULT_CODE_USER_INTERACTION_REQUIRED) {
            PendingIntent intent = result.getParcelableExtra(OpenPgpApi.RESULT_INTENT);
            if (intent == null) throw new IOException("OpenKeychain did not supply an authorization request.");
            throw new NeedsInteraction(intent);
        }
        if (code != OpenPgpApi.RESULT_CODE_SUCCESS) throw new IOException("OpenKeychain could not complete this operation. Check the selected key and its permissions.");
        return result;
    }

    private OxPublicKey export(Account account, String owner, long id, String expected) throws IOException {
        Intent request = new Intent(OpenPgpApi.ACTION_GET_KEY);
        request.putExtra(OpenPgpApi.EXTRA_KEY_ID, id);
        request.putExtra(OpenPgpApi.EXTRA_REQUEST_ASCII_ARMOR, false);
        LimitedOutput output = new LimitedOutput(256 * 1024);
        api(request, null, output);
        return new OxPublicKey(output.bytes(), owner, expected);
    }

    private IqPacket request(Account account, IqPacket packet, String owner, boolean missingAllowed) throws IOException {
        if (!account.isOnlineAndConnected()) throw new IOException("Connect this XMPP account before setting up or sending OpenPGP/OX.");
        AtomicReference<IqPacket> result = new AtomicReference<>();
        CountDownLatch ready = new CountDownLatch(1);
        service.sendIqPacket(account, packet, (ignored, response) -> { result.set(response); ready.countDown(); });
        try {
            if (!ready.await(20, TimeUnit.SECONDS)) throw new IOException("The OpenPGP/OX key request timed out.");
            IqPacket response = result.get();
            Jid from = response.getFrom();
            if (from != null && !OxPayload.bare(from.toEscapedString()).equals(OxPayload.bare(owner))) throw new IOException("Unexpected OX key response sender");
            if (from == null && !OxPayload.bare(owner).equals(account.getJid().asBareJid().toEscapedString())) throw new IOException("Missing OX key response sender");
            if (response.getType() != IqPacket.TYPE.RESULT) {
                Element error = response.findChild("error");
                if (missingAllowed && error != null && error.hasChild("item-not-found", "urn:ietf:params:xml:ns:xmpp-stanzas")) return null;
                throw new IOException("The XMPP server could not retrieve or publish the OpenPGP/OX keys.");
            }
            return response;
        } catch (IOException error) { throw error; }
        catch (Exception error) { throw new IOException("The OpenPGP/OX key request timed out.", error); }
    }

    private Element items(Account account, String owner, String node, boolean missingAllowed) throws IOException {
        IqPacket packet = new IqPacket(IqPacket.TYPE.GET);
        packet.setTo(Jid.of(owner).asBareJid());
        packet.addChild("pubsub", PUBSUB).addChild("items").setAttribute("node", node).setAttribute("max_items", "1");
        IqPacket response = request(account, packet, owner, missingAllowed);
        if (response == null) return null;
        Element pubsub = response.findChild("pubsub", PUBSUB);
        Element items = pubsub == null ? null : pubsub.findChild("items");
        if (items == null || !node.equals(items.getAttribute("node"))) throw new IOException("Invalid OX key response");
        if (items.getChildren().isEmpty()) return null;
        if (items.getChildren().size() != 1 || !"item".equals(items.getChildren().get(0).getName())) throw new IOException("Ambiguous OX key response");
        return items.getChildren().get(0);
    }

    private List<Element> metadata(Account account, String owner, boolean missingAllowed) throws IOException {
        Element item = items(account, owner, OxPayload.KEYS, missingAllowed);
        if (item == null) return Collections.emptyList();
        Element list = item.findChild("public-keys-list", OxPayload.NS);
        if (list == null || item.getChildren().size() != 1 || list.getChildren().size() > OxPayload.MAX_KEYS) throw new IOException("Invalid OX public key list");
        Set<String> seen = new HashSet<>();
        List<Element> entries = new ArrayList<>();
        for (Element entry : list.getChildren()) {
            if (!"pubkey-metadata".equals(entry.getName()) || !OxPayload.NS.equals(entry.getNamespace())) throw new IOException("Invalid OX key metadata");
            String fingerprint = OxPayload.fingerprint(entry.getAttribute("v4-fingerprint"));
            if (!seen.add(fingerprint)) throw new IOException("Duplicate OX fingerprint");
            OxPayload.timestamp(entry.getAttribute("date"));
            entries.add(entry);
        }
        return entries;
    }

    private List<OxPublicKey> fetch(Account account, String owner) throws IOException {
        List<OxPublicKey> keys = new ArrayList<>();
        int size = 0;
        for (Element entry : metadata(account, owner, false)) {
            String fingerprint = OxPayload.fingerprint(entry.getAttribute("v4-fingerprint"));
            Element item = items(account, owner, OxPayload.KEYS + ":" + fingerprint, false);
            Element pubkey = item == null ? null : item.findChild("pubkey", OxPayload.NS);
            Element data = pubkey == null ? null : pubkey.findChild("data", OxPayload.NS);
            String encoded = data == null ? null : data.getContent();
            if (encoded == null || encoded.length() > 384 * 1024) throw new IOException("Invalid OX public key data");
            byte[] binary = binary(encoded, 256 * 1024);
            size += binary.length;
            if (size > 4 * 1024 * 1024) throw new IOException("Too much OX public key data");
            keys.add(new OxPublicKey(binary, owner, fingerprint));
        }
        if (keys.isEmpty()) throw new IOException("This contact has not published an OpenPGP/OX key.");
        return keys;
    }

    private void publish(Account account, String node, String id, Element payload) throws IOException {
        String owner = account.getJid().asBareJid().toEscapedString();
        IqPacket packet = new IqPacket(IqPacket.TYPE.SET);
        packet.setTo(account.getJid().asBareJid());
        Element pubsub = packet.addChild("pubsub", PUBSUB);
        pubsub.addChild("publish").setAttribute("node", node).addChild("item").setAttribute("id", id).addChild(payload);
        Element form = pubsub.addChild("publish-options").addChild("x", "jabber:x:data").setAttribute("type", "submit");
        form.addChild("field").setAttribute("var", "FORM_TYPE").setAttribute("type", "hidden").addChild("value").setContent(PUBSUB + "#publish-options");
        form.addChild("field").setAttribute("var", "pubsub#access_model").addChild("value").setContent("open");
        form.addChild("field").setAttribute("var", "pubsub#persist_items").addChild("value").setContent("true");
        form.addChild("field").setAttribute("var", "pubsub#max_items").addChild("value").setContent("1");
        request(account, packet, owner, false);
    }

    private OxPublicKey publishOwn(Account account) throws IOException {
        if (account.getPgpId() == 0) throw new IOException("Choose an OpenPGP signing key for this account first.");
        String owner = account.getJid().asBareJid().toEscapedString();
        OxPublicKey own = export(account, owner, account.getPgpId(), null);
        List<Element> previous = metadata(account, owner, true);
        Element data = new Element("pubkey", OxPayload.NS);
        data.addChild("data", OxPayload.NS).setContent(Base64.encodeToString(own.data, Base64.NO_WRAP));
        String now = AbstractGenerator.getTimestamp(System.currentTimeMillis());
        publish(account, OxPayload.KEYS + ":" + own.fingerprint, now, data);
        Element list = new Element("public-keys-list", OxPayload.NS);
        for (Element entry : previous) {
            if (!own.fingerprint.equalsIgnoreCase(entry.getAttribute("v4-fingerprint"))) list.addChild(entry);
        }
        if (list.getChildren().size() >= OxPayload.MAX_KEYS) throw new IOException("Too many published OX keys. Remove an unused key before publishing another.");
        list.addChild("pubkey-metadata", OxPayload.NS).setAttribute("v4-fingerprint", own.fingerprint).setAttribute("date", now);
        publish(account, OxPayload.KEYS, "current", list);
        remember(account, owner, Collections.singletonList(own));
        return own;
    }

    private String prefix(Account account, String owner) throws IOException {
        return account.getUuid() + "/" + OxPayload.bare(owner) + "/";
    }

    private void remember(Account account, String owner, List<OxPublicKey> keys) throws IOException {
        SharedPreferences.Editor editor = preferences.edit();
        for (OxPublicKey key : keys) editor.putString(prefix(account, owner) + key.fingerprint, Base64.encodeToString(key.data, Base64.NO_WRAP));
        editor.apply();
    }

    public synchronized void trust(Account account, String owner, List<OxPublicKey> keys) throws IOException {
        if (keys.isEmpty() || keys.size() > OxPayload.MAX_KEYS) throw new IOException("Invalid OX trust selection");
        Set<String> approved = new HashSet<>(preferences.getStringSet(prefix(account, owner) + "trusted", Collections.emptySet()));
        for (OxPublicKey key : keys) approved.add(key.fingerprint);
        if (approved.size() > 128) throw new IOException("Too many approved OX keys for this contact.");
        remember(account, owner, keys);
        preferences.edit().putStringSet(prefix(account, owner) + "trusted", approved).apply();
    }

    private void requireTrusted(Account account, String owner, List<OxPublicKey> keys) throws IOException {
        Set<String> approved = preferences.getStringSet(prefix(account, owner) + "trusted", Collections.emptySet());
        for (OxPublicKey key : keys) {
            if (!approved.contains(key.fingerprint)) throw new IOException("New or changed OpenPGP/OX key. Review the fingerprints in the chat's OpenPGP/OX setup before continuing.");
        }
    }

    public static final class Setup {
        public final List<OxPublicKey> peerKeys;
        public final List<OxPublicKey> ownKeys;
        Setup(List<OxPublicKey> peerKeys, List<OxPublicKey> ownKeys) { this.peerKeys = peerKeys; this.ownKeys = ownKeys; }
        public List<OxPublicKey> allKeys() {
            List<OxPublicKey> keys = new ArrayList<>(peerKeys);
            keys.addAll(ownKeys);
            return keys;
        }
    }

    public void trust(Conversation conversation, Setup setup) throws IOException {
        Account account = conversation.getAccount();
        trust(account, conversation.getJid().asBareJid().toEscapedString(), setup.peerKeys);
        trust(account, account.getJid().asBareJid().toEscapedString(), setup.ownKeys);
    }

    public void prepare(Conversation conversation, Callback<Setup> callback) {
        execute(() -> {
            if (conversation.getMode() != Conversation.MODE_SINGLE) throw new IOException("OpenPGP/OX setup currently requires a direct chat.");
            publishOwn(conversation.getAccount());
            return new Setup(fetch(conversation.getAccount(), conversation.getJid().asBareJid().toEscapedString()),
                    fetch(conversation.getAccount(), conversation.getAccount().getJid().asBareJid().toEscapedString()));
        }, callback);
    }

    /** User-reviewed PEP keys are imported through OpenKeychain's public file import UI. */
    public Intent importKeys(List<OxPublicKey> keys) throws IOException {
        File directory = new File(service.getCacheDir(), "ox-public-keys");
        if (!directory.exists() && !directory.mkdirs()) throw new IOException("Could not prepare public key import.");
        File file = File.createTempFile("contact-", ".pgp", directory);
        try (FileOutputStream stream = new FileOutputStream(file)) {
            for (OxPublicKey key : keys) stream.write(key.data);
        }
        Uri uri = FileProvider.getUriForFile(service, service.getPackageName() + ".files", file);
        Intent intent = new Intent(Intent.ACTION_VIEW).setPackage("org.sufficientlysecure.keychain");
        intent.setDataAndType(uri, "application/pgp-keys");
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        return intent;
    }

    public void encrypt(Message message, Intent continuation, Callback<Message> callback) {
        execute(() -> {
            Conversation conversation = (Conversation) message.getConversation();
            Account account = conversation.getAccount();
            if (conversation.getMode() != Conversation.MODE_SINGLE || message.getType() != Message.TYPE_TEXT) throw new IOException("OpenPGP/OX currently supports text in direct chats.");
            String owner = account.getJid().asBareJid().toEscapedString();
            String peer = conversation.getJid().asBareJid().toEscapedString();
            OxPublicKey own = publishOwn(account);
            List<OxPublicKey> remote = fetch(account, peer);
            requireTrusted(account, peer, remote);
            // Encrypt to every announced peer key, our active key, and approved keys on our other devices.
            List<OxPublicKey> recipients = new ArrayList<>(remote);
            recipients.add(own);
            for (OxPublicKey key : fetch(account, owner)) {
                if (!key.fingerprint.equals(own.fingerprint)) {
                    requireTrusted(account, owner, Collections.singletonList(key));
                    recipients.add(key);
                }
            }
            LinkedHashSet<Long> ids = new LinkedHashSet<>();
            for (OxPublicKey key : recipients) {
                // A short key ID alone is insufficient: compare the full exported fingerprint.
                export(account, key == own || owner.equals(peer) ? owner : (remote.contains(key) ? peer : owner), key.id, key.fingerprint);
                ids.add(key.id);
            }
            long[] keyIds = new long[ids.size()];
            int index = 0;
            for (long id : ids) keyIds[index++] = id;
            Set<String> addresses = new LinkedHashSet<>(Arrays.asList(peer, owner));
            byte[] plaintext = OxPayload.encode(message.getBody(), addresses, message.getTimeSent());
            Intent request = continuation == null ? new Intent() : new Intent(continuation);
            request.setAction(OpenPgpApi.ACTION_SIGN_AND_ENCRYPT);
            request.putExtra(OpenPgpApi.EXTRA_KEY_IDS, keyIds);
            request.putExtra(OpenPgpApi.EXTRA_SIGN_KEY_ID, account.getPgpId());
            request.putExtra(OpenPgpApi.EXTRA_REQUEST_ASCII_ARMOR, false);
            request.putExtra(OpenPgpApi.EXTRA_ENABLE_COMPRESSION, false);
            LimitedOutput output = new LimitedOutput(OxPayload.MAX_BYTES);
            api(request, plaintext, output);
            if (output.bytes().length == 0) throw new IOException("OpenKeychain returned an empty OX message.");
            message.setEncryptedBody(Base64.encodeToString(output.bytes(), Base64.NO_WRAP));
            message.setEncryption(Message.ENCRYPTION_OX_DECRYPTED);
            service.sendMessage(message);
            return message;
        }, callback);
    }

    public String decrypt(Message message, Intent continuation) throws IOException {
        Conversation conversation = (Conversation) message.getConversation();
        if (conversation.getMode() != Conversation.MODE_SINGLE) throw new IOException("OpenPGP/OX group messages are not supported yet.");
        Account account = conversation.getAccount();
        boolean outgoing = message.getStatus() != Message.STATUS_RECEIVED;
        String owner = account.getJid().asBareJid().toEscapedString();
        String sender = outgoing ? owner : message.getCounterpart().asBareJid().toEscapedString();
        String recipient = outgoing ? conversation.getJid().asBareJid().toEscapedString() : owner;
        Intent request = continuation == null ? new Intent() : new Intent(continuation);
        request.setAction(OpenPgpApi.ACTION_DECRYPT_VERIFY);
        LimitedOutput output = new LimitedOutput(OxPayload.MAX_BYTES);
        Intent result = api(request, binary(message.getBody(), OxPayload.MAX_BYTES), output);
        OpenPgpSignatureResult signature = authenticatedSignature(result);
        OxPublicKey signing = export(account, sender, signature.getKeyId(), null);
        if (!outgoing && account.isOnlineAndConnected()) {
            boolean announced = false;
            for (OxPublicKey key : fetch(account, sender)) {
                if (key.fingerprint.equals(signing.fingerprint)) announced = true;
            }
            if (!announced) throw new IOException("The signing key is no longer announced by this contact. Review the OX keys before continuing.");
        }
        if (outgoing && signing.id == account.getPgpId()) {
            remember(account, owner, Collections.singletonList(signing));
        } else {
            requireTrusted(account, sender, Collections.singletonList(signing));
        }
        return OxPayload.decode(output.bytes(), recipient, message.getTimeSent());
    }

    public static OpenPgpSignatureResult authenticatedSignature(Intent result) throws IOException {
        OpenPgpSignatureResult signature = result.getParcelableExtra(OpenPgpApi.RESULT_SIGNATURE);
        OpenPgpDecryptionResult decryption = result.getParcelableExtra(OpenPgpApi.RESULT_DECRYPTION);
        if (result.getIntExtra(OpenPgpApi.RESULT_CODE, OpenPgpApi.RESULT_CODE_ERROR) != OpenPgpApi.RESULT_CODE_SUCCESS || signature == null || decryption == null || signature.isSignatureOnly()
                || decryption.getResult() != OpenPgpDecryptionResult.RESULT_ENCRYPTED
                || (signature.getResult() != OpenPgpSignatureResult.RESULT_VALID_CONFIRMED
                    && signature.getResult() != OpenPgpSignatureResult.RESULT_VALID_UNCONFIRMED)) {
            throw new IOException("The OX message must be encrypted and have a valid signature.");
        }
        return signature;
    }

    public static boolean isCiphertext(String text) {
        try {
            byte[] binary = binary(text, OxPayload.MAX_BYTES);
            org.bouncycastle.openpgp.PGPObjectFactory packets = new org.bouncycastle.openpgp.PGPObjectFactory(binary, new org.bouncycastle.openpgp.operator.bc.BcKeyFingerprintCalculator());
            Object first = packets.nextObject();
            if (first instanceof org.bouncycastle.openpgp.PGPMarker) first = packets.nextObject();
            if (!(first instanceof org.bouncycastle.openpgp.PGPEncryptedDataList)) return false;
            org.bouncycastle.openpgp.PGPEncryptedDataList encrypted = (org.bouncycastle.openpgp.PGPEncryptedDataList) first;
            return encrypted.size() > 0 && encrypted.get(0) instanceof org.bouncycastle.openpgp.PGPPublicKeyEncryptedData;
        } catch (Exception error) { return false; }
    }

    public void forgetAccount(Account account) {
        SharedPreferences.Editor editor=preferences.edit();
        for(String key:preferences.getAll().keySet())if(key.startsWith(account.getUuid()+"/"))editor.remove(key);
        editor.apply();
    }
    public void shutdown() { worker.shutdownNow(); }

    public static byte[] binary(String text, int limit) throws IOException {
        if (text == null || text.length() > limit * 3 / 2) throw new IOException("Invalid OX data size");
        String normalized = text.replaceAll("[\\r\\n\\t ]", "");
        if (!normalized.matches("[A-Za-z0-9+/]*={0,2}") || normalized.length() % 4 != 0) throw new IOException("Invalid OX base64 data");
        try {
            byte[] bytes = Base64.decode(normalized, Base64.NO_WRAP);
            if (bytes.length == 0 || bytes.length > limit || !Base64.encodeToString(bytes, Base64.NO_WRAP).equals(normalized)) throw new IOException("Invalid OX base64 data");
            return bytes;
        } catch (IllegalArgumentException error) { throw new IOException("Invalid OX base64 data", error); }
    }
}
