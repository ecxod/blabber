package de.xmpp.blabber.ui;

import static org.junit.Assert.*;
import android.app.Application;
import android.os.Bundle;
import android.widget.Button;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.ColorUtils;
import com.google.android.material.button.MaterialButton;
import java.lang.reflect.Field;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import de.xmpp.blabber.R;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = {23, 36}, application = Application.class)
public class ActionButtonContrastTest {
    public static class Host extends AppCompatActivity {
        int theme;
        @Override public void onCreate(Bundle state) {
            setTheme(theme);
            super.onCreate(state);
            setContentView(R.layout.activity_app_update);
        }
    }

    @Test public void filledUpdateButtonsHaveReadableTextInEveryTheme() throws Exception {
        int checked = 0;
        for (Field field : R.style.class.getFields()) {
            if (!field.getName().startsWith("ConversationsTheme") || field.getName().contains("FullScreen")) continue;
            try (org.robolectric.android.controller.ActivityController<Host> controller = Robolectric.buildActivity(Host.class)) {
                controller.get().theme = field.getInt(null);
                Host host = controller.setup().get();
                for (int id : new int[]{R.id.github_update_check, R.id.github_update_action, R.id.github_update_cancel, R.id.github_update_release}) {
                    Button button = host.findViewById(id);
                    assertTrue(field.getName(), button instanceof MaterialButton);
                    android.content.res.ColorStateList tint = ((MaterialButton) button).getBackgroundTintList();
                    assertNotNull(tint);
                    int background = tint.getColorForState(button.getDrawableState(), tint.getDefaultColor());
                    double contrast = ColorUtils.calculateContrast(button.getCurrentTextColor(), background);
                    assertTrue(field.getName() + " contrast=" + contrast, contrast >= 4.5);
                }
                checked++;
            }
        }
        assertTrue("Test must cover all color families and light/dark variants", checked >= 15);
    }
}
