package de.xmpp.blabber.xmpp;

import de.xmpp.blabber.entities.Account;
import de.xmpp.blabber.xmpp.stanzas.MessagePacket;

public interface OnMessagePacketReceived extends PacketReceived {
    public void onMessagePacketReceived(Account account, MessagePacket packet);
}
