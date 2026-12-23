package de.xmpp.blabber.xmpp;

import de.xmpp.blabber.entities.Contact;

public interface OnContactStatusChanged {
    public void onContactStatusChanged(final Contact contact, final boolean online);
}
