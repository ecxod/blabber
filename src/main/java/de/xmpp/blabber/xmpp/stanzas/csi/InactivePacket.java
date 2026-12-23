package de.xmpp.blabber.xmpp.stanzas.csi;

import de.xmpp.blabber.xml.Namespace;
import de.xmpp.blabber.xmpp.stanzas.AbstractStanza;

public class InactivePacket extends AbstractStanza {
    public InactivePacket() {
        super("inactive");
		setAttribute("xmlns", Namespace.CSI);
    }
}
