package de.xmpp.blabber.entities;

import de.xmpp.blabber.xmpp.Jid;

public interface Blockable {
    boolean isBlocked();

    boolean isDomainBlocked();

    Jid getBlockedJid();

    Jid getJid();

    Account getAccount();
}
