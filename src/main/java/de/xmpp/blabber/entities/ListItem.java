package de.xmpp.blabber.entities;

import android.content.Context;

import java.util.List;

import de.xmpp.blabber.services.AvatarService;
import de.xmpp.blabber.xmpp.Jid;

public interface ListItem extends Comparable<ListItem>, AvatarService.Avatarable  {
    String getDisplayName();

    int getOffline();

    Jid getJid();

    Account getAccount();

    List<Tag> getTags(Context context);

    boolean getActive();

    final class Tag {
        private final String name;
        private final int color;
        private final int offline;
        private final Account account;
        private final boolean active;

        public Tag(final String name, final int color, final int offline, final Account account, final boolean active) {
            this.name = name;
            this.color = color;
            this.offline = offline;
            this.account = account;
            this.active = active;
        }

        public int getColor() {
            return this.color;
        }

        public String getName() {
            return this.name;
        }

        public int getOffline() {
            return this.offline;
        }

        public Account getAccount() {
            return this.account;
        }

        public boolean getActive() {
            return this.active;
        }
    }

    boolean match(Context context, final String needle);
}
