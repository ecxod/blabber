package eu.siacs.conversations.crypto.ox;

import org.bouncycastle.openpgp.PGPObjectFactory;
import org.bouncycastle.openpgp.PGPPublicKey;
import org.bouncycastle.openpgp.PGPPublicKeyRing;
import org.bouncycastle.openpgp.PGPSignature;
import org.bouncycastle.openpgp.operator.bc.BcKeyFingerprintCalculator;
import org.bouncycastle.openpgp.operator.bc.BcPGPContentVerifierBuilderProvider;
import java.io.IOException;
import java.util.Iterator;

/** Public-key inspection and certified XMPP identity binding using Bouncy Castle. */
public final class OxPublicKey {
    public final String fingerprint;
    public final long id;
    public final byte[] data;

    public OxPublicKey(byte[] data, String jid, String expected) throws IOException {
        if (data.length == 0 || data.length > 256 * 1024) throw new IOException("Invalid OX public key size");
        try {
            PGPObjectFactory factory = new PGPObjectFactory(data, new BcKeyFingerprintCalculator());
            Object object = factory.nextObject();
            if (!(object instanceof PGPPublicKeyRing) || factory.nextObject() != null) throw new IOException("Expected one OpenPGP public key");
            PGPPublicKey primary = ((PGPPublicKeyRing) object).getPublicKey();
            if (primary.getVersion() != 4 || primary.hasRevocation()) throw new IOException("OX requires a non-revoked version 4 key");
            StringBuilder hex = new StringBuilder();
            for (byte value : primary.getFingerprint()) hex.append(String.format(java.util.Locale.ROOT, "%02X", value & 255));
            this.fingerprint = OxPayload.fingerprint(hex.toString());
            if (expected != null && !fingerprint.equals(OxPayload.fingerprint(expected))) throw new IOException("The published OX key fingerprint does not match");
            String identity = "xmpp:" + OxPayload.bare(jid);
            boolean certified = false;
            Iterator<String> identities = primary.getUserIDs();
            while (identities.hasNext()) {
                String user = identities.next();
                if (!identity.equals(user)) continue;
                Iterator<PGPSignature> signatures = primary.getSignaturesForID(user);
                while (signatures.hasNext()) {
                    PGPSignature signature = signatures.next();
                    if (!PGPSignature.isCertification(signature.getSignatureType())) continue;
                    signature.init(new BcPGPContentVerifierBuilderProvider(), primary);
                    if (signature.verifyCertification(user, primary)) certified = true;
                }
            }
            if (!certified) throw new IOException("The OpenPGP key needs a certified User ID: " + identity);
            this.id = primary.getKeyID();
            this.data = data.clone();
        } catch (IOException error) { throw error; }
        catch (Exception error) { throw new IOException("Invalid OX public key", error); }
    }
}
