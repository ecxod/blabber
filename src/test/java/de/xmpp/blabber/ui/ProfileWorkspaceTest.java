package de.xmpp.blabber.ui;

import static org.junit.Assert.*;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import androidx.appcompat.app.AppCompatActivity;
import com.google.android.material.bottomnavigation.BottomNavigationView;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import de.xmpp.blabber.R;
import de.xmpp.blabber.entities.Account;
import de.xmpp.blabber.xmpp.Jid;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = {23, 36}, application = android.app.Application.class, qualifiers = "en-w1200dp-h800dp")
public class ProfileWorkspaceTest {
    public static class Host extends XmppActivity implements ProfileWorkspace.NavigationGuard {
        LinearLayout columns;
        View left, detail;
        boolean defer;
        Runnable pending;
        @Override public void onCreate(Bundle state) {
            setTheme(R.style.ConversationsTheme);
            super.onCreate(state);
            if (getIntent().getBooleanExtra("editor", false)) {
                detail = new FrameLayout(this);
                setContentView(detail);
                ProfileWorkspace.attachEditor(this, detail);
            } else {
                columns = new LinearLayout(this);
                columns.setOrientation(LinearLayout.HORIZONTAL);
                left = new FrameLayout(this); left.setId(R.id.tablet_navigation_pane);
                detail = new FrameLayout(this); detail.setId(R.id.secondary_fragment);
                columns.addView(left, new LinearLayout.LayoutParams(0, -1, 1000));
                columns.addView(detail, new LinearLayout.LayoutParams(0, -1, 1618));
                setContentView(columns);
                FloatingNavigation.attach(this, R.id.main_nav_chats, left);
            }
        }
        @Override protected void refreshUiReal() {}
        @Override void onBackendConnected() {}
        @Override public void onWindowFocusChanged(boolean focused) {}
        @Override public void beforeProfileNavigation(Runnable action) { if (defer) pending = action; else action.run(); }
    }

    private boolean inside(View child, View parent) {
        for (android.view.ViewParent current = child.getParent(); current != null; current = current.getParent())
            if (current == parent) return true;
        return false;
    }

    @Test public void selfOpensAccountsOnTheRightAndBackRestoresThePreviousDetail() {
        try (org.robolectric.android.controller.ActivityController<Host> controller = Robolectric.buildActivity(Host.class).create().visible()) {
            Host host = controller.get();
            ((BottomNavigationView) host.findViewById(R.id.main_navigation)).setSelectedItemId(R.id.main_nav_you);
            View accounts = host.findViewById(R.id.profile_accounts_root);
            assertNotNull(accounts);
            assertSame(host.columns, accounts.getParent());
            assertEquals(2, host.columns.indexOfChild(accounts));
            assertEquals(View.GONE, host.detail.getVisibility());
            assertTrue(inside(host.findViewById(R.id.main_navigation_card), host.columns.getChildAt(0)));
            assertNull(Shadows.shadowOf(host).getNextStartedActivity());
            assertTrue(FloatingNavigation.consumeBack(host));
            assertEquals(View.VISIBLE, host.detail.getVisibility());
            assertNull(host.findViewById(R.id.profile_accounts_root));
            assertEquals(2, host.columns.getChildCount());
            assertFalse(FloatingNavigation.consumeBack(host));
        }
    }

    @Test public void profileEditorPlacesTheListAndNavigationOnTheLeft() {
        Intent intent = new Intent().putExtra("editor", true).putExtra(ProfileWorkspace.EXTRA_COLUMNS, true);
        try (org.robolectric.android.controller.ActivityController<Host> controller = Robolectric.buildActivity(Host.class, intent).create().visible()) {
            Host host = controller.get();
            LinearLayout columns = host.findViewById(R.id.profile_workspace_columns);
            assertNotNull(columns);
            assertSame(host.detail, columns.getChildAt(1));
            assertTrue(inside(host.findViewById(R.id.profile_accounts_root), columns.getChildAt(0)));
            assertTrue(inside(host.findViewById(R.id.main_navigation_card), columns.getChildAt(0)));
            assertEquals(1000f, ((LinearLayout.LayoutParams) columns.getChildAt(0).getLayoutParams()).weight, 0f);
            assertEquals(1618f, ((LinearLayout.LayoutParams) columns.getChildAt(1).getLayoutParams()).weight, 0f);
        }
    }

    @Test public void theRightHandAccountPanelSurvivesRecreation() {
        Bundle saved = new Bundle();
        try (org.robolectric.android.controller.ActivityController<Host> controller = Robolectric.buildActivity(Host.class).create().visible()) {
            Host host = controller.get();
            ((BottomNavigationView) host.findViewById(R.id.main_navigation)).setSelectedItemId(R.id.main_nav_you);
            FloatingNavigation.saveSelfState(host, saved);
        }
        try (org.robolectric.android.controller.ActivityController<Host> controller = Robolectric.buildActivity(Host.class).create(saved).visible()) {
            Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
            assertNotNull(controller.get().findViewById(R.id.profile_accounts_root));
            assertEquals(View.GONE, controller.get().detail.getVisibility());
        }
    }

    @Test public void profileSelectionUsesTheSameLayoutAndHonorsUnsavedChangeGuards() {
        try (org.robolectric.android.controller.ActivityController<Host> controller = Robolectric.buildActivity(Host.class).create().visible()) {
            Host host = controller.get(); host.defer = true;
            ProfileWorkspace.openProfile(host, new Account(Jid.of("own@example.invalid"), ""));
            assertNull(Shadows.shadowOf(host).getNextStartedActivity());
            assertNotNull(host.pending); host.pending.run();
            Intent opened = Shadows.shadowOf(host).getNextStartedActivity();
            assertEquals(EditAccountActivity.class.getName(), opened.getComponent().getClassName());
            assertEquals("own@example.invalid", opened.getStringExtra("jid"));
            assertTrue(opened.getBooleanExtra(ProfileWorkspace.EXTRA_COLUMNS, false));
        }
    }

    @Test @Config(qualifiers = "en-w400dp-h800dp")
    public void narrowProfileEditorsKeepAFullWidthLayout() {
        Intent intent = new Intent().putExtra("editor", true).putExtra(ProfileWorkspace.EXTRA_COLUMNS, true);
        try (org.robolectric.android.controller.ActivityController<Host> controller = Robolectric.buildActivity(Host.class, intent).create().visible()) {
            assertNull(controller.get().findViewById(R.id.profile_workspace_columns));
            assertNull(controller.get().findViewById(R.id.profile_accounts_root));
            assertNotNull(controller.get().findViewById(R.id.main_navigation));
        }
    }
    @Test public void wideSelfRootsReturnToTheInlineAccountPanel() {
        Intent intent = new Intent().putExtra(FloatingNavigation.EXTRA_ROOT, true);
        try (org.robolectric.android.controller.ActivityController<ManageAccountActivity> controller =
                     Robolectric.buildActivity(ManageAccountActivity.class, intent).create()) {
            Intent opened = Shadows.shadowOf(controller.get()).getNextStartedActivity();
            assertNotNull(opened);
            assertEquals(ConversationsActivity.class.getName(), opened.getComponent().getClassName());
            assertTrue(opened.getBooleanExtra(FloatingNavigation.EXTRA_SELF_PANEL, false));
            assertTrue(controller.get().isFinishing());
        }
    }

    @Test public void returningToSelfOpensInlineAndReselectingChatsRestoresItsDetail() {
        try (org.robolectric.android.controller.ActivityController<Host> controller = Robolectric.buildActivity(Host.class).create().visible()) {
            Host host = controller.get();
            FloatingNavigation.showSelf(host);
            Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
            assertNotNull(host.findViewById(R.id.profile_accounts_root));
            assertTrue(host.getIntent().getBooleanExtra(FloatingNavigation.EXTRA_SELF_PANEL, false));
            ((BottomNavigationView) host.findViewById(R.id.main_navigation)).setSelectedItemId(R.id.main_nav_chats);
            assertNull(host.findViewById(R.id.profile_accounts_root));
            assertEquals(View.VISIBLE, host.detail.getVisibility());
            assertNull(Shadows.shadowOf(host).getNextStartedActivity());
        }
    }

}
