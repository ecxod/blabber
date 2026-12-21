package eu.siacs.conversations.xmpp.jingle;

import org.webrtc.PeerConnection;
import java.net.InetAddress;
import java.net.UnknownHostException;

/** Converts XEP-0215 services to URI forms supported by libwebrtc. */
public final class IceServerFactory {
    private IceServerFactory() {}

    public static PeerConnection.IceServer create(String type, String host, String portText,
                                                  String transport, String username, String password) {
        if (type == null || host == null || host.isEmpty() || portText == null || transport == null) return null;
        final boolean stun = "stun".equals(type);
        final boolean turn = "turn".equals(type) || "turns".equals(type);
        if (!stun && !turn) return null;
        // libwebrtc's STUN address set carries UDP endpoints only. Do not turn
        // TCP or encrypted STUN services into plaintext UDP services.
        if (stun && !"udp".equals(transport)) return null;
        if (!"udp".equals(transport) && !"tcp".equals(transport)) return null;
        if ("turns".equals(type) && !"tcp".equals(transport)) return null;
        if (turn && (username == null || username.isEmpty() || password == null || password.isEmpty())) return null;
        final int port;
        try { port = Integer.parseInt(portText); }
        catch (NumberFormatException ignored) { return null; }
        if (port < 1 || port > 65535) return null;
        for (int i=0;i<host.length();i++) {
            char c=host.charAt(i);
            if (Character.isWhitespace(c) || Character.isISOControl(c) || c=='\\' || c=='/' || c=='?' || c=='#' || c=='@' || c=='%') return null;
        }
        String address=host;
        boolean bracketed=address.startsWith("[") || address.endsWith("]");
        if (bracketed) {
            if (!address.startsWith("[") || !address.endsWith("]")) return null;
            address=address.substring(1,address.length()-1);
        }
        if (address.isEmpty() || address.contains("[") || address.contains("]")) return null;
        if (bracketed && address.indexOf(':')<0) return null;
        if (address.indexOf(':')>=0) {
            // Numeric IPv6 literals are parsed locally; this does not resolve a hostname.
            try { InetAddress.getByName(address); }
            catch (UnknownHostException ignored) { return null; }
            address="["+address+"]";
        }
        String uri=type+":"+address+":"+port;
        // RFC 7064 STUN URIs have no query component. TURN URI transport is
        // retained; encrypted TURN services keep the turns scheme.
        if (turn) uri+="?transport="+transport;
        PeerConnection.IceServer.Builder builder=PeerConnection.IceServer.builder(uri)
                .setTlsCertPolicy(PeerConnection.TlsCertPolicy.TLS_CERT_POLICY_SECURE);
        if (turn) builder.setUsername(username).setPassword(password);
        return builder.createIceServer();
    }
}
