package de.xmpp.blabber.entities;

/** A read-only view of the existing RTP session messages, across accounts. */
public final class CallHistoryEntry {
    public final String accountUuid;
    public final String peer;
    public final long timestamp;
    public final boolean received;
    public final RtpSessionStatus session;

    public CallHistoryEntry(String accountUuid, String peer, long timestamp, boolean received, String body) {
        this.accountUuid = accountUuid;
        this.peer = peer;
        this.timestamp = timestamp;
        this.received = received;
        this.session = RtpSessionStatus.of(body);
    }
}
