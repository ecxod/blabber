package de.xmpp.blabber.xmpp.stanzas;

public class PresencePacket extends AbstractAcknowledgeableStanza {

    public PresencePacket() {
        super("presence");
    }
}
