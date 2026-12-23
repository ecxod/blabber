package de.xmpp.blabber.xmpp;

import de.xmpp.blabber.entities.Account;

public interface OnMessageAcknowledged {
    boolean onMessageAcknowledged(Account account, Jid to, String id);
}
