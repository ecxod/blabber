package de.xmpp.blabber.xmpp.jingle;

import de.xmpp.blabber.entities.Account;
import de.xmpp.blabber.xmpp.Jid;

public interface OngoingRtpSession {
    Account getAccount();
    Jid getWith();
    String getSessionId();
}
