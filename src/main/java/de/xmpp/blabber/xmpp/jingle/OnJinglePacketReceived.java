package de.xmpp.blabber.xmpp.jingle;

import de.xmpp.blabber.entities.Account;
import de.xmpp.blabber.xmpp.PacketReceived;
import de.xmpp.blabber.xmpp.jingle.stanzas.JinglePacket;

public interface OnJinglePacketReceived extends PacketReceived {
    void onJinglePacketReceived(Account account, JinglePacket packet);
}
