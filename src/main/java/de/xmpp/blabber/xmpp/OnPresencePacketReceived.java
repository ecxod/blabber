package de.xmpp.blabber.xmpp;

import de.xmpp.blabber.entities.Account;
import de.xmpp.blabber.xmpp.stanzas.PresencePacket;

public interface OnPresencePacketReceived extends PacketReceived {
    public void onPresencePacketReceived(Account account, PresencePacket packet);
}
