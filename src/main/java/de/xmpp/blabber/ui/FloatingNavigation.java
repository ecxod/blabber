package de.xmpp.blabber.ui;

import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.ColorUtils;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.android.material.card.MaterialCardView;
import de.xmpp.blabber.R;
import de.xmpp.blabber.ui.util.StyledAttributes;

/** Shared top-level navigation; the XMPP/call service remains independent of it. */
public final class FloatingNavigation {
    public static final String EXTRA_ROOT = "de.xmpp.blabber.MAIN_NAVIGATION";
    public static final String EXTRA_OVERVIEW = "de.xmpp.blabber.OPEN_CHAT_OVERVIEW";
    private final AppCompatActivity activity;
    private final int selected;
    private final FrameLayout root;
    private final View content;
    private final MaterialCardView card;
    private boolean requestedVisible = true;

    public static FloatingNavigation attach(AppCompatActivity activity, int selected) {
        return new FloatingNavigation(activity, selected, null);
    }

    public static FloatingNavigation attach(AppCompatActivity activity, int selected, View pane) {
        return new FloatingNavigation(activity, selected, pane);
    }

    private FloatingNavigation(AppCompatActivity activity, int selected, View pane) {
        this.activity = activity;
        this.selected = selected;
        ViewGroup parent = pane == null ? activity.findViewById(android.R.id.content) : (ViewGroup) pane.getParent();
        content = pane == null ? parent.getChildAt(0) : pane;
        int index = parent.indexOfChild(content);
        ViewGroup.LayoutParams originalLayout = content.getLayoutParams();
        parent.removeView(content);
        root = new FrameLayout(activity);
        root.setId(R.id.main_navigation_root);
        root.setBackgroundColor(StyledAttributes.getColor(activity, R.attr.color_background_secondary));
        root.addView(content, new FrameLayout.LayoutParams(-1, -1));
        parent.addView(root, index, originalLayout);

        card = new MaterialCardView(activity);
        card.setId(R.id.main_navigation_card);
        card.setRadius(dp(32));
        card.setCardElevation(dp(8));
        card.setCardBackgroundColor(StyledAttributes.getColor(activity, R.attr.color_background_primary));
        card.setStrokeWidth(dp(1));
        card.setStrokeColor(StyledAttributes.getColor(activity, R.attr.color_background_secondary));
        FrameLayout.LayoutParams floating = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        floating.setMargins(dp(16), 0, dp(16), dp(12));
        root.addView(card, floating);

        BottomNavigationView bar = new BottomNavigationView(activity);
        bar.setId(R.id.main_navigation);
        bar.setBackgroundColor(Color.TRANSPARENT);
        bar.setItemHorizontalTranslationEnabled(false);
        bar.setLabelVisibilityMode(1); // LABEL_VISIBILITY_LABELED
        int background = StyledAttributes.getColor(activity, R.attr.color_background_primary);
        int accent = accessibleAccent(StyledAttributes.getColor(activity, R.attr.colorAccent), background);
        int normal = StyledAttributes.getColor(activity, android.R.attr.textColorSecondary);
        ColorStateList colors = new ColorStateList(new int[][]{new int[]{android.R.attr.state_checked}, new int[]{}}, new int[]{accent, normal});
        bar.setItemIconTintList(colors);
        bar.setItemTextColor(colors);
        bar.inflateMenu(R.menu.main_navigation);
        bar.setSelectedItemId(selected);
        // The activity's existing window-inset handling already reserves system bars.
        ViewCompat.setOnApplyWindowInsetsListener(bar, (view, insets) -> WindowInsetsCompat.CONSUMED);
        bar.setPadding(0, 0, 0, 0);
        int height = dp(72 + Math.max(0, (activity.getResources().getConfiguration().fontScale - 1) * 16));
        card.addView(bar, new FrameLayout.LayoutParams(-1, height));
        bar.setOnItemSelectedListener(item -> {
            if (item.getItemId() == selected) return true;
            navigate(item.getItemId());
            // This activity remains the Chats back-stack root; keep its own tab selected.
            return false;
        });
        ViewTreeObserver.OnGlobalLayoutListener listener = this::refresh;
        root.getViewTreeObserver().addOnGlobalLayoutListener(listener);
        root.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View view) { refresh(); }
            @Override public void onViewDetachedFromWindow(View view) {
                root.getViewTreeObserver().removeOnGlobalLayoutListener(listener);
            }
        });
        refresh();
    }

    public void setVisible(boolean visible) {
        requestedVisible = visible;
        refresh();
    }

    private int dp(float value) { return Math.round(value * activity.getResources().getDisplayMetrics().density); }

    private static int accessibleAccent(int accent, int background) {
        int opaque = ColorUtils.compositeColors(accent, background);
        int endpoint = ColorUtils.calculateLuminance(background) > 0.5 ? Color.BLACK : Color.WHITE;
        for (int step = 0; step <= 20; step++) {
            int candidate = ColorUtils.blendARGB(opaque, endpoint, step / 20f);
            if (ColorUtils.calculateContrast(candidate, background) >= 4.5) return candidate;
        }
        return endpoint;
    }

    private void refresh() {
        WindowInsetsCompat insets = ViewCompat.getRootWindowInsets(root);
        boolean keyboard = insets != null && insets.isVisible(WindowInsetsCompat.Type.ime());
        boolean visible = requestedVisible && !keyboard;
        int visibility = visible ? View.VISIBLE : View.GONE;
        if (card.getVisibility() != visibility) card.setVisibility(visibility);
        int available = root.getWidth() - dp(32);
        FrameLayout.LayoutParams floating = (FrameLayout.LayoutParams) card.getLayoutParams();
        int width = Math.min(dp(520), available);
        if (available > 0 && floating.width != width) {
            floating.width = width;
            card.setLayoutParams(floating);
        }
        FrameLayout.LayoutParams space = (FrameLayout.LayoutParams) content.getLayoutParams();
        int bottom = visible ? Math.max(card.getMeasuredHeight(), dp(72)) + dp(24) : 0;
        if (space.bottomMargin != bottom) {
            space.bottomMargin = bottom;
            content.setLayoutParams(space);
        }
    }

    private void navigate(int destination) {
        Class<?> target;
        if (destination == R.id.main_nav_calls) target = CallHistoryActivity.class;
        else if (destination == R.id.main_nav_contacts) target = StartConversationActivity.class;
        else if (destination == R.id.main_nav_you) target = ManageAccountActivity.class;
        else target = ConversationsActivity.class;
        Intent intent = new Intent(activity, target).putExtra(EXTRA_ROOT, true);
        if (destination == R.id.main_nav_chats) {
            intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            intent.putExtra(EXTRA_OVERVIEW, true);
        }
        activity.startActivity(intent);
        activity.overridePendingTransition(0, 0);
        // Keep the existing Chats activity as the base; never accumulate tab roots.
        if (selected != R.id.main_nav_chats) activity.finish();
    }
}
