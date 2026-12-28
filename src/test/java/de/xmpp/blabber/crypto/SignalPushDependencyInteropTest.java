package de.xmpp.blabber.crypto;

import static org.junit.Assert.*;
import java.nio.charset.StandardCharsets;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.whispersystems.libsignal.IdentityKeyPair;
import org.whispersystems.libsignal.SessionBuilder;
import org.whispersystems.libsignal.SessionCipher;
import org.whispersystems.libsignal.SignalProtocolAddress;
import org.whispersystems.libsignal.fingerprint.Fingerprint;
import org.whispersystems.libsignal.fingerprint.NumericFingerprintGenerator;
import org.whispersystems.libsignal.protocol.CiphertextMessage;
import org.whispersystems.libsignal.protocol.PreKeySignalMessage;
import org.whispersystems.libsignal.protocol.SignalMessage;
import org.whispersystems.libsignal.state.PreKeyBundle;
import org.whispersystems.libsignal.state.PreKeyRecord;
import org.whispersystems.libsignal.state.SignedPreKeyRecord;
import org.whispersystems.libsignal.state.impl.InMemorySignalProtocolStore;
import org.whispersystems.libsignal.util.KeyHelper;

/** Exercises real Signal storage/messages on the same classpath as the push SDK. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk={23,36},application=android.app.Application.class)
public class SignalPushDependencyInteropTest {
    @Test public void existingSignalRecordsAndTwoWayUtf8MessagesRemainCompatible() throws Exception {
        IdentityKeyPair aliceIdentity=KeyHelper.generateIdentityKeyPair(),bobIdentity=KeyHelper.generateIdentityKeyPair();
        assertArrayEquals(aliceIdentity.serialize(),new IdentityKeyPair(aliceIdentity.serialize()).serialize());
        InMemorySignalProtocolStore alice=new InMemorySignalProtocolStore(aliceIdentity,KeyHelper.generateRegistrationId(false));
        InMemorySignalProtocolStore bob=new InMemorySignalProtocolStore(bobIdentity,KeyHelper.generateRegistrationId(false));
        PreKeyRecord pre=KeyHelper.generatePreKeys(1,1).get(0);
        SignedPreKeyRecord signed=KeyHelper.generateSignedPreKey(bobIdentity,1);
        bob.storePreKey(pre.getId(),new PreKeyRecord(pre.serialize()));
        bob.storeSignedPreKey(signed.getId(),new SignedPreKeyRecord(signed.serialize()));
        PreKeyBundle bundle=new PreKeyBundle(bob.getLocalRegistrationId(),1,pre.getId(),pre.getKeyPair().getPublicKey(),
                signed.getId(),signed.getKeyPair().getPublicKey(),signed.getSignature(),bobIdentity.getPublicKey());
        SignalProtocolAddress bobAddress=new SignalProtocolAddress("bob-fixture",1),aliceAddress=new SignalProtocolAddress("alice-fixture",1);
        new SessionBuilder(alice,bobAddress).process(bundle);
        SessionCipher sender=new SessionCipher(alice,bobAddress),receiver=new SessionCipher(bob,aliceAddress);
        byte[] text="Grüße ÄÖÜ äöü ß – Straße ✅".getBytes(StandardCharsets.UTF_8);
        CiphertextMessage message=sender.encrypt(text);
        assertEquals(CiphertextMessage.PREKEY_TYPE,message.getType());
        assertArrayEquals(text,receiver.decrypt(new PreKeySignalMessage(message.serialize())));
        CiphertextMessage reply=receiver.encrypt(text);
        assertArrayEquals(text,sender.decrypt(new SignalMessage(reply.serialize())));
    }
    @Test public void fingerprintSerializationStillWorksWithThePushLibraryPresent() throws Exception {
        IdentityKeyPair alice=KeyHelper.generateIdentityKeyPair(),bob=KeyHelper.generateIdentityKeyPair();
        String a="alice-fixture",b="bob-fixture";
        NumericFingerprintGenerator generator=new NumericFingerprintGenerator(5200);
        Fingerprint left=generator.createFor(a,alice.getPublicKey(),b,bob.getPublicKey());
        Fingerprint right=generator.createFor(b,bob.getPublicKey(),a,alice.getPublicKey());
        assertEquals(left.getDisplayableFingerprint().getDisplayText(),right.getDisplayableFingerprint().getDisplayText());
        assertTrue(left.getScannableFingerprint().compareTo(right.getScannableFingerprint().getSerialized()));
    }
}
