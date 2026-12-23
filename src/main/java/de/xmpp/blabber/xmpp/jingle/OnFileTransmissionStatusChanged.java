package de.xmpp.blabber.xmpp.jingle;

import de.xmpp.blabber.entities.DownloadableFile;

public interface OnFileTransmissionStatusChanged {
    void onFileTransmitted(DownloadableFile file);

    void onFileTransferAborted();
}
