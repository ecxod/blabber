package de.xmpp.blabber.services;

import java.util.List;

/** Provider selection is mandatory and Google wins whenever its embedded distributor works. */
public final class PushPolicy {
    private PushPolicy() {}
    public static String select(String ownPackage, List<String> distributors, String saved) {
        if (distributors.contains(ownPackage)) return ownPackage;
        if (saved != null && distributors.contains(saved)) return saved;
        return distributors.size() == 1 ? distributors.get(0) : null;
    }
    public static boolean fresh(long sent, long now) {
        return sent > 0 && sent <= now + 300_000L && sent >= now - 7 * 86400_000L;
    }
}
