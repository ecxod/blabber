package de.xmpp.blabber.ui;

import static org.junit.Assert.*;
import android.app.Application;
import android.view.Menu;
import android.view.MenuInflater;
import androidx.appcompat.view.menu.MenuBuilder;
import java.lang.reflect.Field;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import de.xmpp.blabber.R;
import de.xmpp.blabber.entities.Account;
import de.xmpp.blabber.entities.Conversation;
import de.xmpp.blabber.ui.util.ConversationMenuConfigurator;
import de.xmpp.blabber.xmpp.Jid;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = {23, 36}, application = Application.class)
public class ConversationMenuLifecycleTest {
    private Conversation conversation() {
        return new Conversation("Fixture", new Account(Jid.of("own@example.invalid"), ""),
                Jid.of("peer@example.invalid"), Conversation.MODE_SINGLE);
    }

    @Test public void menuClearedDuringSelfNavigationCanBeUpdatedAndInflatedAgain() {
        try (org.robolectric.android.controller.ActivityController<ProfileWorkspaceTest.Host> controller =
                     Robolectric.buildActivity(ProfileWorkspaceTest.Host.class).create().visible()) {
            ProfileWorkspaceTest.Host host = controller.get();
            Menu menu = new MenuBuilder(host);
            new MenuInflater(host).inflate(R.menu.fragment_conversation, menu);
            Conversation conversation = conversation();
            ConversationMenuConfigurator.configureAttachmentMenu(conversation, menu, false, false);
            assertTrue(menu.findItem(R.id.action_attach_file).isVisible());
            menu.clear();
            // Same menu object, but the Activity removed its chat items while showing Self.
            ConversationMenuConfigurator.configureAttachmentMenu(conversation, menu, true, false);
            ConversationMenuConfigurator.configureAttachmentMenu(conversation, menu, false, true);
            ConversationMenuConfigurator.configureQuickShareAttachmentMenu(conversation, menu, false);
            new MenuInflater(host).inflate(R.menu.fragment_conversation, menu);
            ConversationMenuConfigurator.configureAttachmentMenu(conversation, menu, true, false);
            assertFalse(menu.findItem(R.id.action_attach_file).isVisible());
            ConversationMenuConfigurator.configureAttachmentMenu(conversation, menu, true, true);
            assertTrue(menu.findItem(R.id.action_attach_file).isVisible());
        }
    }

    @Test public void fragmentReleasesTheActivityMenuWhenItsOptionsAreDestroyed() throws Exception {
        ConversationFragment fragment = new ConversationFragment();
        Field options = ConversationFragment.class.getDeclaredField("mOptionsMenu");
        options.setAccessible(true);
        options.set(fragment, new MenuBuilder(org.robolectric.RuntimeEnvironment.getApplication()));
        fragment.onDestroyOptionsMenu();
        assertNull(options.get(fragment));
    }
}
