package de.xmpp.blabber.xmpp.stanzas.streammgmt;

import de.xmpp.blabber.xml.Namespace;
import de.xmpp.blabber.xmpp.stanzas.AbstractStanza;

public class EnablePacket extends AbstractStanza {

	public EnablePacket() {
        super("enable");
		this.setAttribute("xmlns", Namespace.STREAM_MANAGEMENT);
        this.setAttribute("resume", "true");
    }

}
