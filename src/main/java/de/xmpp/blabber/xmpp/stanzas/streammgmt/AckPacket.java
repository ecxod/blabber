package de.xmpp.blabber.xmpp.stanzas.streammgmt;

import de.xmpp.blabber.xml.Namespace;
import de.xmpp.blabber.xmpp.stanzas.AbstractStanza;

public class AckPacket extends AbstractStanza {

	public AckPacket(final int sequence) {
        super("a");
		this.setAttribute("xmlns", Namespace.STREAM_MANAGEMENT);
        this.setAttribute("h", Integer.toString(sequence));
    }

}
