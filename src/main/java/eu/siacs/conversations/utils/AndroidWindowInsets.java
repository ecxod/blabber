package eu.siacs.conversations.utils;

import android.app.Activity;
import android.os.Build;
import android.view.View;

import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import eu.siacs.conversations.R;

/** Preserve usable content and keyboard space with enforced edge-to-edge windows. */
public final class AndroidWindowInsets {
    private AndroidWindowInsets() {}

    public static void apply(Activity activity) {
        if (Build.VERSION.SDK_INT < 35) {
            return;
        }
        final View content = activity.findViewById(android.R.id.content);
        if (content == null || content.getTag(R.id.android_window_insets_applied) != null) {
            return;
        }
        content.setTag(R.id.android_window_insets_applied, Boolean.TRUE);
        final int left = content.getPaddingLeft();
        final int top = content.getPaddingTop();
        final int right = content.getPaddingRight();
        final int bottom = content.getPaddingBottom();
        ViewCompat.setOnApplyWindowInsetsListener(content, (view, windowInsets) -> {
            final Insets insets = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout() | WindowInsetsCompat.Type.ime());
            view.setPadding(left + insets.left, top + insets.top,
                    right + insets.right, bottom + insets.bottom);
            return WindowInsetsCompat.CONSUMED;
        });
        ViewCompat.requestApplyInsets(content);
    }
}
