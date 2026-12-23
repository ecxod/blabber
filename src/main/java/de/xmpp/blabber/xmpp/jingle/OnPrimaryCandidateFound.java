package de.xmpp.blabber.xmpp.jingle;

public interface OnPrimaryCandidateFound {
    void onPrimaryCandidateFound(boolean success, JingleCandidate canditate);
}
