package de.xmpp.blabber.utils;

import static org.junit.Assert.*;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.UnknownHostException;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import de.xmpp.blabber.http.HttpConnectionManager;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = {23, 36}, application = android.app.Application.class)
public class NetworkAddressPolicyTest {
    @Test public void removedTransportDestinationsAreRejectedBeforeDns() throws Exception {
        for (String host : new String[]{"hidden.onion", "HIDDEN.ONION.", "onion"}) {
            try {
                HttpConnectionManager.OK_HTTP_CLIENT.dns().lookup(host);
                fail("Unsupported destination must not reach DNS");
            } catch (UnknownHostException expected) {
                assertEquals("Unsupported destination transport", expected.getMessage());
            }
        }
        NetworkAddressPolicy.requireSupportedHost("xmpp.de");
        NetworkAddressPolicy.requireSupportedHost("node.i2p");
    }

    @Test public void customPortWorksWithoutRequiringAHostnameOverride() {
        de.xmpp.blabber.entities.Account account = new de.xmpp.blabber.entities.Account(
                de.xmpp.blabber.xmpp.Jid.of("own@example.invalid"), "");
        assertFalse(account.hasConnectionOverride());
        account.setPort(5223);
        assertTrue(account.hasConnectionOverride());
        assertEquals("example.invalid", account.getConnectionHostname());
        account.setHostname("chat.example.invalid");
        assertEquals("chat.example.invalid", account.getConnectionHostname());
    }

    @Test public void remainingI2pProxyUsesItsOwnPort() {
        Proxy proxy = HttpConnectionManager.getProxy();
        InetSocketAddress address = (InetSocketAddress) proxy.address();
        assertTrue(address.getAddress().isLoopbackAddress());
        if (android.os.Build.VERSION.SDK_INT >= 24) {
            assertEquals(Proxy.Type.SOCKS, proxy.type());
            assertEquals(4447, address.getPort());
        } else {
            assertEquals(Proxy.Type.HTTP, proxy.type());
            assertEquals(4444, address.getPort());
        }
    }
}
