package de.xmpp.blabber.ui;

import android.app.Fragment;
import android.content.Intent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import com.google.android.material.button.MaterialButton;
import java.util.ArrayList;
import java.util.List;
import de.xmpp.blabber.R;
import de.xmpp.blabber.entities.Account;
import de.xmpp.blabber.services.XmppConnectionService;
import de.xmpp.blabber.ui.adapter.AccountAdapter;
import de.xmpp.blabber.ui.util.StyledAttributes;

/** The tablet Self flow: accounts on the right, then accounts left/editor right. */
public final class ProfileWorkspace {
    public static final String EXTRA_COLUMNS = "de.xmpp.blabber.PROFILE_COLUMNS";
    private ProfileWorkspace() {}

    public interface NavigationGuard { void beforeProfileNavigation(Runnable action); }
    interface Select { void account(Account account); }

    static void openProfile(XmppActivity activity, Account account) {
        if (account != null && activity instanceof EditAccountActivity &&
                account.getJid().asBareJid().toEscapedString().equals(activity.getIntent().getStringExtra("jid"))) return;
        Runnable action = () -> {
            Intent intent = new Intent(activity, EditAccountActivity.class)
                    .putExtra(EXTRA_COLUMNS, true).putExtra(FloatingNavigation.EXTRA_ROOT, true);
            if (account != null) intent.putExtra("jid", account.getJid().asBareJid().toEscapedString());
            activity.startActivity(intent);
            activity.overridePendingTransition(0, 0);
            if (activity instanceof EditAccountActivity) activity.finish();
        };
        if (activity instanceof NavigationGuard) ((NavigationGuard) activity).beforeProfileNavigation(action);
        else action.run();
    }

    static final class Accounts extends LinearLayout implements XmppConnectionService.OnAccountUpdate {
        private final XmppActivity activity;
        private final List<Account> accounts = new ArrayList<>();
        private final AccountAdapter adapter;
        private final ListView list;
        private XmppConnectionService registered;
        Accounts(XmppActivity activity, Select select) {
            super(activity);
            this.activity = activity;
            setId(R.id.profile_accounts_root);
            setOrientation(VERTICAL);
            setBackgroundColor(StyledAttributes.getColor(activity, R.attr.color_background_primary));
            int padding = Math.round(16 * getResources().getDisplayMetrics().density);
            TextView title = new TextView(activity);
            title.setId(R.id.profile_accounts_title);
            title.setText(R.string.profile_accounts);
            title.setTextAppearance(activity, R.style.TextAppearance_Conversations_Title);
            title.setPadding(padding, padding, padding, padding);
            addView(title, new LayoutParams(-1, -2));
            list = new ListView(activity);
            list.setId(R.id.profile_accounts_list);
            list.setChoiceMode(ListView.CHOICE_MODE_SINGLE);
            adapter = new AccountAdapter(activity, accounts, false);
            list.setAdapter(adapter);
            list.setOnItemClickListener((parent, view, position, id) -> select.account(accounts.get(position)));
            addView(list, new LayoutParams(-1, 0, 1));
            MaterialButton add = new MaterialButton(activity);
            add.setId(R.id.profile_add_account);
            add.setText(R.string.profile_add);
            add.setOnClickListener(v -> select.account(null));
            LayoutParams addLayout = new LayoutParams(-1, -2);
            addLayout.setMargins(padding, padding / 2, padding, padding / 2);
            addView(add, addLayout);
            MaterialButton settings = new MaterialButton(activity);
            settings.setId(R.id.profile_settings);
            settings.setText(R.string.action_settings);
            settings.setOnClickListener(v -> activity.startActivity(new Intent(activity, SettingsActivity.class)));
            LayoutParams settingsLayout = new LayoutParams(-1, -2);
            settingsLayout.setMargins(padding, 0, padding, padding);
            addView(settings, settingsLayout);
        }
        @Override public void onAccountUpdate() { post(this::refresh); }
        @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); refresh(); }
        @Override protected void onDetachedFromWindow() { unbind(); super.onDetachedFromWindow(); }
        @Override protected void onWindowVisibilityChanged(int visibility) {
            super.onWindowVisibilityChanged(visibility);
            if (activity == null) return;
            if (visibility == VISIBLE) refresh(); else unbind();
        }
        private void unbind() {
            if (registered != null) registered.removeOnAccountListChangedListener(this);
            registered = null;
        }
        void refresh() {
            XmppConnectionService service = activity.xmppConnectionService;
            if (registered != null && registered != service) unbind();
            if (service == null) return;
            if (registered == null && getWindowToken() != null && getWindowVisibility() == VISIBLE) {
                registered = service;
                service.setOnAccountListChangedListener(this);
            }
            accounts.clear(); accounts.addAll(service.getAccounts());
            adapter.notifyDataSetChanged();
            String jid = activity.getIntent().getStringExtra("jid");
            for (int i = 0; i < accounts.size(); i++) {
                if (accounts.get(i).getJid().asBareJid().toEscapedString().equals(jid)) list.setItemChecked(i, true);
            }
        }
    }

    static final class RightPanel {
        private final XmppActivity activity;
        private final LinearLayout parent;
        private final View detail;
        private final int originalVisibility;
        private Accounts accounts;
        private Fragment detached;
        RightPanel(XmppActivity activity, LinearLayout parent, View detail) {
            this.activity = activity; this.parent = parent; this.detail = detail;
            originalVisibility = detail.getVisibility();
        }
        boolean isOpen() { return accounts != null; }
        void show() {
            if (isOpen()) return;
            accounts = new Accounts(activity, account -> openProfile(activity, account));
            parent.addView(accounts, parent.indexOfChild(detail) + 1,
                    new LinearLayout.LayoutParams((LinearLayout.LayoutParams) detail.getLayoutParams()));
            detail.setVisibility(View.GONE);
            activity.getIntent().putExtra(FloatingNavigation.EXTRA_SELF_PANEL, true);
            refresh();
        }
        void refresh() {
            if (!isOpen()) return;
            Fragment fragment = activity.getFragmentManager().findFragmentById(R.id.secondary_fragment);
            if (fragment instanceof ConversationFragment && activity.canChangeProfileFragments()) {
                detached = fragment;
                if (fragment.isAdded() && !fragment.isDetached()) {
                    activity.getFragmentManager().beginTransaction().detach(fragment).commit();
                    activity.getFragmentManager().executePendingTransactions();
                }
            }
            accounts.refresh();
        }
        void hide() {
            if (!isOpen()) return;
            parent.removeView(accounts); accounts = null;
            detail.setVisibility(originalVisibility);
            activity.getIntent().removeExtra(FloatingNavigation.EXTRA_SELF_PANEL);
            if (detached != null && detached.isDetached()) {
                activity.getFragmentManager().beginTransaction().attach(detached).commit();
                activity.getFragmentManager().executePendingTransactions();
            }
            detached = null;
        }
    }

    static RightPanel rightPanel(XmppActivity activity, View left, int selected) {
        if (left == null || selected == R.id.main_nav_you || !activity.getResources().getBoolean(R.bool.main_navigation_two_pane)) return null;
        if (!(left.getParent() instanceof LinearLayout)) return null;
        LinearLayout parent = (LinearLayout) left.getParent();
        if (parent.getOrientation() != LinearLayout.HORIZONTAL || parent.getChildCount() != 2) return null;
        View detail = parent.getChildAt(parent.getChildAt(0) == left ? 1 : 0);
        return new RightPanel(activity, parent, detail);
    }

    static void refreshAccounts(XmppActivity activity) {
        View view = activity.findViewById(R.id.profile_accounts_root);
        if (view instanceof Accounts) ((Accounts) view).refresh();
    }

    static void attachEditor(XmppActivity activity, View content) {
        if (!activity.getIntent().getBooleanExtra(EXTRA_COLUMNS, false)) return;
        if (!activity.getResources().getBoolean(R.bool.main_navigation_two_pane)) {
            FloatingNavigation.attach(activity, R.id.main_nav_you);
            return;
        }
        ViewGroup parent = (ViewGroup) content.getParent();
        ViewGroup.LayoutParams layout = content.getLayoutParams();
        int index = parent.indexOfChild(content);
        parent.removeView(content);
        LinearLayout columns = new LinearLayout(activity);
        columns.setId(R.id.profile_workspace_columns);
        columns.setOrientation(LinearLayout.HORIZONTAL);
        Accounts accounts = new Accounts(activity, account -> openProfile(activity, account));
        columns.addView(accounts, new LinearLayout.LayoutParams(0, -1, 1000));
        columns.addView(content, new LinearLayout.LayoutParams(0, -1, 1618));
        parent.addView(columns, index, layout);
        FloatingNavigation.attach(activity, R.id.main_nav_you, accounts);
    }
}
