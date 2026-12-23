package de.xmpp.blabber.xmpp;

import de.xmpp.blabber.crypto.axolotl.AxolotlService;

public interface OnKeyStatusUpdated {
    public void onKeyStatusUpdated(AxolotlService.FetchStatus report);
}
