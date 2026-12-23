package de.xmpp.blabber.xmpp;

import de.xmpp.blabber.entities.Account;

public interface OnStatusChanged {
    public void onStatusChanged(Account account);
}
