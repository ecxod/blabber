package de.xmpp.blabber.ui;

public interface UiInformableCallback<T> extends UiCallback<T> {
    void inform(String text);
}