package de.xmpp.blabber.ui;

import static org.junit.Assert.*;
import android.app.Application;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import androidx.appcompat.app.AppCompatActivity;
import com.google.android.material.bottomnavigation.BottomNavigationView;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import de.xmpp.blabber.R;

@RunWith(org.robolectric.RobolectricTestRunner.class)
@Config(sdk={23,36},application=Application.class)
public class FloatingNavigationTest {
    public static class Host extends AppCompatActivity {
        FloatingNavigation navigation;
        View original;
        @Override public void onCreate(Bundle state) {
            setTheme(R.style.ConversationsTheme);
            super.onCreate(state);
            original = new FrameLayout(this);
            setContentView(original);
            navigation = FloatingNavigation.attach(this, getIntent().getIntExtra("tab", R.id.main_nav_chats));
        }
    }
    public static class PaneHost extends AppCompatActivity {
        FrameLayout left, right;
        LinearLayout columns;
        FloatingNavigation navigation;
        @Override public void onCreate(Bundle state) {
            setTheme(R.style.ConversationsTheme);
            super.onCreate(state);
            columns = new LinearLayout(this);
            left = new FrameLayout(this);
            right = new FrameLayout(this);
            columns.addView(left, new LinearLayout.LayoutParams(0,-1,1000));
            columns.addView(right, new LinearLayout.LayoutParams(0,-1,1618));
            setContentView(columns);
            navigation = FloatingNavigation.attach(this,R.id.main_nav_chats,left);
        }
    }
    @Test public void tabletNavigationReservesOnlyTheLeftColumn() {
        try (org.robolectric.android.controller.ActivityController<PaneHost> controller=Robolectric.buildActivity(PaneHost.class).setup()) {
            PaneHost host=controller.get();
            assertEquals(2,host.columns.getChildCount());
            assertSame(host.columns,host.right.getParent());
            assertEquals(1000f,((LinearLayout.LayoutParams)((View)host.left.getParent()).getLayoutParams()).weight,0);
            assertEquals(1618f,((LinearLayout.LayoutParams)host.right.getLayoutParams()).weight,0);
            assertEquals(0,((LinearLayout.LayoutParams)host.right.getLayoutParams()).bottomMargin);
            assertTrue(((FrameLayout.LayoutParams)host.left.getLayoutParams()).bottomMargin>0);
            host.navigation.setVisible(false);
            assertEquals(0,((FrameLayout.LayoutParams)host.left.getLayoutParams()).bottomMargin);
        }
    }
    @Test public void menuOrderAndReselectPreserveRoot() {
        try (org.robolectric.android.controller.ActivityController<Host> controller=Robolectric.buildActivity(Host.class).setup()) {
            Host host=controller.get();BottomNavigationView bar=host.findViewById(R.id.main_navigation);
            int[] order={R.id.main_nav_calls,R.id.main_nav_chats,R.id.main_nav_contacts,R.id.main_nav_you};
            assertEquals(4,bar.getMenu().size());
            for(int i=0;i<4;i++)assertEquals(order[i],bar.getMenu().getItem(i).getItemId());
            assertEquals(R.id.main_nav_chats,bar.getSelectedItemId());
            bar.setSelectedItemId(R.id.main_nav_chats);
            assertNull(Shadows.shadowOf(host).getNextStartedActivity());
            assertFalse(host.isFinishing());
        }
    }
    @Test public void contactsOpensAsRootWithoutClosingChats() {
        try (org.robolectric.android.controller.ActivityController<Host> controller=Robolectric.buildActivity(Host.class).setup()) {
            Host host=controller.get();((BottomNavigationView)host.findViewById(R.id.main_navigation)).setSelectedItemId(R.id.main_nav_contacts);
            Intent intent=Shadows.shadowOf(host).getNextStartedActivity();
            assertEquals(StartConversationActivity.class.getName(),intent.getComponent().getClassName());
            assertTrue(intent.getBooleanExtra(FloatingNavigation.EXTRA_ROOT,false));
            assertFalse(host.isFinishing());
            assertEquals(R.id.main_nav_chats, ((BottomNavigationView)host.findViewById(R.id.main_navigation)).getSelectedItemId());
        }
    }
    @Test public void returningToChatsDoesNotAccumulateAuxiliaryActivities() {
        Intent launch=new Intent().putExtra("tab",R.id.main_nav_calls);
        try (org.robolectric.android.controller.ActivityController<Host> controller=Robolectric.buildActivity(Host.class,launch).setup()) {
            Host host=controller.get();((BottomNavigationView)host.findViewById(R.id.main_navigation)).setSelectedItemId(R.id.main_nav_chats);
            Intent intent=Shadows.shadowOf(host).getNextStartedActivity();
            assertEquals(ConversationsActivity.class.getName(),intent.getComponent().getClassName());
            assertTrue((intent.getFlags()&Intent.FLAG_ACTIVITY_CLEAR_TOP)!=0);
            assertTrue(intent.getBooleanExtra(FloatingNavigation.EXTRA_OVERVIEW,false));
            assertTrue(host.isFinishing());
        }
    }
    @Test public void hidingForChatReleasesComposerSpace() {
        try (org.robolectric.android.controller.ActivityController<Host> controller=Robolectric.buildActivity(Host.class).setup()) {
            Host host=controller.get();
            assertTrue(((FrameLayout.LayoutParams)host.original.getLayoutParams()).bottomMargin>0);
            host.navigation.setVisible(false);
            assertEquals(View.GONE,host.findViewById(R.id.main_navigation_card).getVisibility());
            assertEquals(0,((FrameLayout.LayoutParams)host.original.getLayoutParams()).bottomMargin);
            host.navigation.setVisible(true);
            assertEquals(View.VISIBLE,host.findViewById(R.id.main_navigation_card).getVisibility());
            assertTrue(((FrameLayout.LayoutParams)host.original.getLayoutParams()).bottomMargin>0);
        }
    }
}
