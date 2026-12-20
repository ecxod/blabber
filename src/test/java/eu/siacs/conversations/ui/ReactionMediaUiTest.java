package eu.siacs.conversations.ui;

import static org.junit.Assert.*;
import android.app.Application;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.appcompat.app.AlertDialog;
import androidx.recyclerview.widget.RecyclerView;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.shadows.ShadowAlertDialog;
import org.robolectric.annotation.Config;
import eu.siacs.conversations.R;
import eu.siacs.conversations.reactions.ReactionManagerTest;
import eu.siacs.conversations.reactions.ReactionUi;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=36,application=Application.class)
public class ReactionMediaUiTest {
    ReactionManagerTest fixture; AudioPlayerTest.PlayerActivity activity; LinearLayout row; ImageView photo;
    @Before public void setup(){
        fixture=new ReactionManagerTest();fixture.setup();
        activity=Robolectric.buildActivity(AudioPlayerTest.PlayerActivity.class).get();
        activity.setTheme(R.style.ConversationsTheme);activity.xmppConnectionService=fixture.service;
        row=new LinearLayout(activity);row.setId(R.id.message_box);row.setOrientation(LinearLayout.VERTICAL);
        photo=new ImageView(activity);photo.setId(R.id.message_image);row.addView(photo);
        TextView badge=new TextView(activity);badge.setId(R.id.message_reactions);row.addView(badge);
        ReactionUi.bind(activity,fixture.message,row,()->{});
    }
    @After public void cleanup(){fixture.close();}
    @Test public void longPressingPhotoOpensQuickReactionsAndSearchableFullPicker(){
        assertTrue(photo.performLongClick());
        AlertDialog menu=(AlertDialog)ShadowAlertDialog.getLatestDialog();
        assertNotNull(menu.findViewById(R.id.message_quick_reactions));
        assertNotNull(menu.findViewById(R.id.message_quick_reactions).findViewWithTag("reaction_👍"));
        menu.findViewById(R.id.reaction_choose_emoji).performClick();
        AlertDialog picker=(AlertDialog)ShadowAlertDialog.getLatestDialog();
        RecyclerView grid=picker.findViewById(R.id.reaction_emoji_grid);
        int all=grid.getAdapter().getItemCount();assertTrue(all>3500);
        ((EditText)picker.findViewById(R.id.reaction_emoji_search)).setText("hund");
        assertTrue(grid.getAdapter().getItemCount()>0);assertTrue(grid.getAdapter().getItemCount()<all);
    }
    @Test public void receivedReactionAppearsOnMediaAndBadgeOpensItsDetails(){
        fixture.service.reactions.consume(fixture.conversation.getAccount(),fixture.conversation,
                fixture.packet("peer@example.invalid/iphone","own@example.invalid/android"),100,false);
        ReactionUi.bind(activity,fixture.message,row,()->{});
        TextView badge=row.findViewById(R.id.message_reactions);
        assertEquals(android.view.View.VISIBLE,badge.getVisibility());assertEquals("👍 1",badge.getText().toString());
        badge.performClick();assertNotNull(ShadowAlertDialog.getLatestDialog());
    }
}
