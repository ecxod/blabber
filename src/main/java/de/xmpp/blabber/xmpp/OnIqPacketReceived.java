package de.xmpp.blabber.xmpp;

import de.xmpp.blabber.entities.Account;
import de.xmpp.blabber.xmpp.stanzas.IqPacket;

public interface OnIqPacketReceived extends PacketReceived {
    void onIqPacketReceived(Account account, IqPacket packet);
}
