package eu.siacs.conversations.crypto;

import static org.junit.Assert.*;
import android.app.Application;
import java.math.BigInteger;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.cert.X509Certificate;
import java.util.Date;
import org.bouncycastle.asn1.ASN1Encodable;
import org.bouncycastle.asn1.ASN1ObjectIdentifier;
import org.bouncycastle.asn1.DERIA5String;
import org.bouncycastle.asn1.DERSequence;
import org.bouncycastle.asn1.DERTaggedObject;
import org.bouncycastle.asn1.DERUTF8String;
import org.bouncycastle.asn1.x500.X500Name;
import org.bouncycastle.asn1.x509.Extension;
import org.bouncycastle.asn1.x509.GeneralName;
import org.bouncycastle.asn1.x509.GeneralNames;
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder;
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter;
import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder;
import org.junit.BeforeClass;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=28,application=Application.class)
public class XmppCertificateNamesTest {
    private static KeyPair key;
    @BeforeClass public static void key()throws Exception {KeyPairGenerator generator=KeyPairGenerator.getInstance("RSA");generator.initialize(2048);key=generator.generateKeyPair();}
    private X509Certificate certificate(GeneralName... names)throws Exception {
        BouncyCastleProvider bc=new BouncyCastleProvider();
        JcaX509v3CertificateBuilder certificate=new JcaX509v3CertificateBuilder(new X500Name("CN=Test CA"),BigInteger.ONE,new Date(0),new Date(2000000000000L),new X500Name("CN=unrelated.invalid"),key.getPublic());
        certificate.addExtension(Extension.subjectAlternativeName,false,new GeneralNames(names));
        return new JcaX509CertificateConverter().setProvider(bc).getCertificate(certificate.build(new JcaContentSignerBuilder("SHA256withRSA").setProvider(bc).build(key.getPrivate())));
    }
    @Test public void bouncyCastleUpgradePreservesXmppAndSrvOtherNames()throws Exception {
        GeneralName xmpp=new GeneralName(GeneralName.otherName,new DERSequence(new ASN1Encodable[]{new ASN1ObjectIdentifier("1.3.6.1.5.5.7.8.5"),new DERTaggedObject(true,0,new DERUTF8String("xmpp.example.org"))}));
        GeneralName srv=new GeneralName(GeneralName.otherName,new DERSequence(new ASN1Encodable[]{new ASN1ObjectIdentifier("1.3.6.1.5.5.7.8.7"),new DERTaggedObject(true,0,new DERIA5String("_xmpp-client.example.org"))}));
        XmppDomainVerifier.ValidDomains parsed=XmppDomainVerifier.parseValidDomains(certificate(xmpp,srv));
        assertTrue(parsed.xmppAddrs.contains("xmpp.example.org"));assertTrue(parsed.srvNames.contains("_xmpp-client.example.org"));
        assertFalse(parsed.domains.contains("unrelated.invalid"));
    }
    @Test public void dnsSubjectAlternativeNamesRemainDistinctFromTheCommonName()throws Exception {
        XmppDomainVerifier.ValidDomains parsed=XmppDomainVerifier.parseValidDomains(certificate(new GeneralName(GeneralName.dNSName,"server.example.org")));
        assertTrue(XmppDomainVerifier.matchDomain("server.example.org",parsed.domains));assertFalse(XmppDomainVerifier.matchDomain("unrelated.invalid",parsed.domains));assertFalse(XmppDomainVerifier.matchDomain("wrong.example.org",parsed.domains));
    }
}
