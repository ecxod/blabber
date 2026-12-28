package de.xmpp.blabber.utils;

import java.net.UnknownHostException;
import java.util.Locale;

/** Rejects legacy destinations whose transport is no longer supported, before DNS. */
public final class NetworkAddressPolicy {
    private NetworkAddressPolicy() {}

    public static void requireSupportedHost(String host) throws UnknownHostException {
        if (host == null || host.trim().isEmpty()) throw new UnknownHostException("Host required");
        String normalized = host.toLowerCase(Locale.ROOT);
        while (normalized.endsWith(".")) normalized = normalized.substring(0, normalized.length() - 1);
        if (normalized.equals("onion") || normalized.endsWith(".onion"))
            throw new UnknownHostException("Unsupported destination transport");
    }
}
