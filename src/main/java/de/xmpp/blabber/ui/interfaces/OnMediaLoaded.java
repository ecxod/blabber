package de.xmpp.blabber.ui.interfaces;

import java.util.List;

import de.xmpp.blabber.ui.util.Attachment;

public interface OnMediaLoaded {

    void onMediaLoaded(List<Attachment> attachments);
}