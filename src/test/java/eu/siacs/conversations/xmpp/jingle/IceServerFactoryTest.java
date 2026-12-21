package eu.siacs.conversations.xmpp.jingle;

import static org.junit.Assert.*;
import org.junit.Test;
import org.webrtc.PeerConnection;

public class IceServerFactoryTest {
    @Test public void stunUsesTheQueryFreeUriAcceptedByLibwebrtc() {
        PeerConnection.IceServer server=IceServerFactory.create("stun","example.invalid","3478","udp",null,null);
        assertNotNull(server);
        assertEquals("stun:example.invalid:3478",server.urls.get(0));
    }
    @Test public void turnPreservesTransportAndCredentials() {
        for(String transport:new String[]{"udp","tcp"}) {
            PeerConnection.IceServer server=IceServerFactory.create("turn","example.invalid","3478",transport,"test-user","test-value");
            assertNotNull(server);
            assertEquals("turn:example.invalid:3478?transport="+transport,server.urls.get(0));
            assertEquals("test-user",server.username);assertEquals("test-value",server.password);
        }
    }
    @Test public void encryptedRelayKeepsTlsAndCertificateVerification() {
        PeerConnection.IceServer server=IceServerFactory.create("turns","example.invalid","5349","tcp","test-user","test-value");
        assertNotNull(server);
        assertEquals("turns:example.invalid:5349?transport=tcp",server.urls.get(0));
        assertEquals(PeerConnection.TlsCertPolicy.TLS_CERT_POLICY_SECURE,server.tlsCertPolicy);
        assertNull(IceServerFactory.create("turns","example.invalid","5349","udp","test-user","test-value"));
    }
    @Test public void unsupportedStunTransportsAreNotRewrittenAsPlaintextUdp() {
        assertNull(IceServerFactory.create("stun","example.invalid","3478","tcp",null,null));
        assertNull(IceServerFactory.create("stuns","example.invalid","5349","tcp",null,null));
    }
    @Test public void missingRelayCredentialsAndInvalidEndpointsAreExcluded() {
        for(String[] credentials:new String[][]{{null,null},{"","value"},{"user",""}})
            assertNull(IceServerFactory.create("turn","example.invalid","3478","udp",credentials[0],credentials[1]));
        for(String port:new String[]{"0","65536","-1","invalid"})
            assertNull(IceServerFactory.create("stun","example.invalid",port,"udp",null,null));
        assertNull(IceServerFactory.create("stun","host?query","3478","udp",null,null));
        assertNull(IceServerFactory.create("stun","host/name","3478","udp",null,null));
        assertNull(IceServerFactory.create("stun","[example.invalid]","3478","udp",null,null));
        assertNull(IceServerFactory.create("stun","invalid:ipv6","3478","udp",null,null));
    }
    @Test public void ipv6AddressesHaveOnePairOfBrackets() {
        for(String host:new String[]{"2001:db8::1","[2001:db8::1]"})
            assertEquals("stun:[2001:db8::1]:3478",IceServerFactory.create("stun",host,"3478","udp",null,null).urls.get(0));
    }
}
