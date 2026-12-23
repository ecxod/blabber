package de.xmpp.blabber.xmpp.stanzas.streammgmt;

import de.xmpp.blabber.xml.Namespace;
import de.xmpp.blabber.xmpp.stanzas.AbstractStanza;

public class RequestPacket extends AbstractStanza {

	public RequestPacket() {
        super("r");
		this.setAttribute("xmlns", Namespace.STREAM_MANAGEMENT);
    }

}
