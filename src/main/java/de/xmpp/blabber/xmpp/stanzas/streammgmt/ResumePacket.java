package de.xmpp.blabber.xmpp.stanzas.streammgmt;

import de.xmpp.blabber.xml.Namespace;
import de.xmpp.blabber.xmpp.stanzas.AbstractStanza;

public class ResumePacket extends AbstractStanza {

	public ResumePacket(final String id, final int sequence) {
        super("resume");
		this.setAttribute("xmlns", Namespace.STREAM_MANAGEMENT);
        this.setAttribute("previd", id);
        this.setAttribute("h", Integer.toString(sequence));
    }

}
