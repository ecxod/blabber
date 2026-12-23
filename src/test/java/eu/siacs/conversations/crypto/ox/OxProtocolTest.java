package eu.siacs.conversations.crypto.ox;

import static org.junit.Assert.*;
import android.app.Application;
import android.content.Intent;
import android.util.Base64;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.security.KeyPairGenerator;
import java.security.SecureRandom;
import java.util.Collections;
import java.util.Date;
import org.bouncycastle.bcpg.HashAlgorithmTags;
import org.bouncycastle.bcpg.SymmetricKeyAlgorithmTags;
import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.bouncycastle.openpgp.*;
import org.bouncycastle.openpgp.operator.jcajce.*;
import org.junit.BeforeClass;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.openintents.openpgp.OpenPgpDecryptionResult;
import org.openintents.openpgp.OpenPgpSignatureResult;
import org.openintents.openpgp.util.OpenPgpApi;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import eu.siacs.conversations.entities.Message;
import eu.siacs.conversations.xml.Element;

@RunWith(RobolectricTestRunner.class)
@Config(sdk={23,36}, application=Application.class)
public class OxProtocolTest {
    private static byte[] publicKey;
    private static PGPKeyPair pair;
    private static final String ALICE="alice@example.org";
    private static final long NOW=1800000000000L;
    private static final BouncyCastleProvider BC=new BouncyCastleProvider();
    @BeforeClass public static void key() throws Exception {
        KeyPairGenerator generator=KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        pair=new JcaPGPKeyPair(PGPPublicKey.RSA_GENERAL,generator.generateKeyPair(),new Date(NOW-86400000L));
        PGPSignatureGenerator signer=new PGPSignatureGenerator(new JcaPGPContentSignerBuilder(PGPPublicKey.RSA_GENERAL,HashAlgorithmTags.SHA256).setProvider(BC));
        signer.init(PGPSignature.POSITIVE_CERTIFICATION,pair.getPrivateKey());
        PGPPublicKey certified=PGPPublicKey.addCertification(pair.getPublicKey(),"xmpp:"+ALICE,signer.generateCertification("xmpp:"+ALICE,pair.getPublicKey()));
        publicKey=new PGPPublicKeyRing(Collections.singletonList(certified)).getEncoded();
    }
    private interface Checked { void run() throws Exception; }
    private void rejected(Checked action) throws Exception {
        try { action.run(); fail("Invalid OX input was accepted"); } catch (IOException expected) { }
    }
    private byte[] content(String body) throws IOException {
        return OxPayload.encode(body,Collections.singleton(ALICE),NOW);
    }
    @Test public void signedEnvelopeRoundTripsUnicodeAndXmlCharacters() throws Exception {
        String text="<Hello> & Grüße 🤝 \"quoted\"\nsecond line";
        assertEquals(text,OxPayload.decode(content(text),ALICE+"/Phone",NOW));
    }
    @Test public void serverNamespaceBodyIsAccepted() throws Exception {
        String encoded=new String(content("from server namespace"),StandardCharsets.UTF_8).replace("jabber:client","jabber:server");
        assertEquals("from server namespace",OxPayload.decode(encoded.getBytes(StandardCharsets.UTF_8),ALICE,NOW));
    }
    @Test public void encryptedPayloadCannotMoveToAnotherRecipient() throws Exception {
        rejected(()->OxPayload.decode(content("private"),"bob@example.org",NOW));
    }
    @Test public void unsignedAndDuplicatePayloadsAreRejected() throws Exception {
        String encoded=new String(content("secret"),StandardCharsets.UTF_8);
        rejected(()->OxPayload.decode(encoded.replace("signcrypt","crypt").getBytes(StandardCharsets.UTF_8),ALICE,NOW));
        rejected(()->OxPayload.decode(encoded.replace("</signcrypt>","<payload xmlns='urn:xmpp:openpgp:0'/></signcrypt>").getBytes(StandardCharsets.UTF_8),ALICE,NOW));
    }
    @Test public void xmlHasLimitsAndDoesNotExpandEntities() throws Exception {
        rejected(()->OxPayload.xml("<!DOCTYPE x [<!ENTITY leak SYSTEM 'file:///etc/passwd'>]><x>&leak;</x>".getBytes(StandardCharsets.UTF_8)));
        rejected(()->OxPayload.xml("<a/><b/>".getBytes(StandardCharsets.UTF_8)));
        rejected(()->OxPayload.xml(new byte[]{(byte)0xC0,(byte)0x80}));
        String deep="";for(int i=0;i<20;i++)deep+="<x>";for(int i=0;i<20;i++)deep+="</x>";
        final byte[] nesting=deep.getBytes(StandardCharsets.UTF_8);rejected(()->OxPayload.xml(nesting));
    }
    @Test public void timestampSupportsArchivesAndOffsetsButRejectsFutureAndInvalidDates() throws Exception {
        assertEquals("old",OxPayload.decode(OxPayload.encode("old",Collections.singleton(ALICE),NOW-86400000L),ALICE,NOW-86400000L));
        rejected(()->OxPayload.decode(content("future"),ALICE,NOW-3600000L));
        assertEquals(OxPayload.timestamp("2026-12-23T12:00:00Z"),OxPayload.timestamp("2026-12-23T14:00:00+02:00"));
        rejected(()->OxPayload.timestamp("2026-02-31T12:00:00Z"));
    }
    @Test public void publicKeyNeedsCertifiedXmppIdentityAndExactFingerprint() throws Exception {
        OxPublicKey valid=new OxPublicKey(publicKey,ALICE,null);
        assertEquals(40,valid.fingerprint.length());
        assertEquals(valid.id,new OxPublicKey(publicKey,ALICE,valid.fingerprint.toLowerCase(java.util.Locale.ROOT)).id);
        rejected(()->new OxPublicKey(publicKey,"bob@example.org",null));
        rejected(()->new OxPublicKey(publicKey,ALICE,"0000000000000000000000000000000000000000"));
        rejected(()->new OxPublicKey(pair.getPublicKey().getEncoded(),ALICE,null));
    }
    private Intent result(int signatureResult,int encryptionResult) {
        OpenPgpSignatureResult signature=new OpenPgpSignatureResult();signature.setResult(signatureResult);signature.setSignatureOnly(false);
        OpenPgpDecryptionResult decryption=new OpenPgpDecryptionResult();decryption.setResult(encryptionResult);
        return new Intent().putExtra(OpenPgpApi.RESULT_CODE,OpenPgpApi.RESULT_CODE_SUCCESS).putExtra(OpenPgpApi.RESULT_SIGNATURE,signature).putExtra(OpenPgpApi.RESULT_DECRYPTION,decryption);
    }
    @Test public void providerSuccessAloneDoesNotAuthenticateOrEstablishEncryption() throws Exception {
        rejected(()->OxService.authenticatedSignature(result(OpenPgpSignatureResult.RESULT_NO_SIGNATURE,OpenPgpDecryptionResult.RESULT_ENCRYPTED)));
        rejected(()->OxService.authenticatedSignature(result(OpenPgpSignatureResult.RESULT_VALID_CONFIRMED,OpenPgpDecryptionResult.RESULT_NOT_ENCRYPTED)));
        rejected(()->OxService.authenticatedSignature(result(OpenPgpSignatureResult.RESULT_INVALID_SIGNATURE,OpenPgpDecryptionResult.RESULT_ENCRYPTED)));
        rejected(()->OxService.authenticatedSignature(result(OpenPgpSignatureResult.RESULT_INVALID_KEY_REVOKED,OpenPgpDecryptionResult.RESULT_ENCRYPTED)));
        Intent bad=result(OpenPgpSignatureResult.RESULT_VALID_CONFIRMED,OpenPgpDecryptionResult.RESULT_ENCRYPTED).putExtra(OpenPgpApi.RESULT_CODE,OpenPgpApi.RESULT_CODE_ERROR);
        rejected(()->OxService.authenticatedSignature(bad));
        assertNotNull(OxService.authenticatedSignature(result(OpenPgpSignatureResult.RESULT_VALID_UNCONFIRMED,OpenPgpDecryptionResult.RESULT_ENCRYPTED)));
    }
    @Test public void plaintextAndEncodedPlaintextAreNotOutgoingOxCiphertext() throws Exception {
        assertFalse(OxService.isCiphertext("This must never be sent as ciphertext"));
        assertFalse(OxService.isCiphertext(Base64.encodeToString(content("plaintext"),Base64.NO_WRAP)));
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        PGPEncryptedDataGenerator encryptor=new PGPEncryptedDataGenerator(new JcePGPDataEncryptorBuilder(SymmetricKeyAlgorithmTags.AES_256).setWithIntegrityPacket(true).setSecureRandom(new SecureRandom()).setProvider(BC));
        encryptor.addMethod(new JcePublicKeyKeyEncryptionMethodGenerator(pair.getPublicKey()).setProvider(BC));
        try(OutputStream encrypted=encryptor.open(bytes,new byte[4096])) {
            PGPLiteralDataGenerator literal=new PGPLiteralDataGenerator();
            try(OutputStream data=literal.open(encrypted,PGPLiteralData.BINARY,"",new Date(NOW),new byte[4096])) { data.write(content("actually encrypted")); }
        }
        assertTrue(OxService.isCiphertext(Base64.encodeToString(bytes.toByteArray(),Base64.NO_WRAP)));
    }
    @Test public void strictBase64RejectsAmbiguousAndOversizedInput() throws Exception {
        assertArrayEquals(new byte[]{1,2,3},OxService.binary("AQID\n",10));
        rejected(()->OxService.binary("AQID!",10));
        rejected(()->OxService.binary("AR==",10));
        rejected(()->OxService.binary("AQID",2));
    }
}
