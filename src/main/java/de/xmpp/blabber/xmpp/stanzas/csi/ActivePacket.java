package de.xmpp.blabber.xmpp.stanzas.csi;

import de.xmpp.blabber.xml.Namespace;
import de.xmpp.blabber.xmpp.stanzas.AbstractStanza;

public class ActivePacket extends AbstractStanza {
    public ActivePacket() {
        super("active");
		setAttribute("xmlns", Namespace.CSI);
    }
}
