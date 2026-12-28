package de.xmpp.blabber.ui;

import android.content.pm.PackageManager;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ImageView;
import android.widget.ListView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import de.xmpp.blabber.R;
import de.xmpp.blabber.entities.Account;
import de.xmpp.blabber.entities.CallHistoryEntry;
import de.xmpp.blabber.entities.CallHistoryGroups;
import de.xmpp.blabber.entities.Contact;
import de.xmpp.blabber.entities.Conversation;
import de.xmpp.blabber.entities.RtpSessionStatus;
import de.xmpp.blabber.services.XmppConnectionService;
import de.xmpp.blabber.ui.util.CallManager;
import de.xmpp.blabber.ui.util.StyledAttributes;
import de.xmpp.blabber.ui.util.AvatarWorkerTask;
import de.xmpp.blabber.utils.ThemeHelper;
import de.xmpp.blabber.utils.UIHelper;
import de.xmpp.blabber.xmpp.Jid;
import me.drakeet.support.toast.ToastCompat;

public class CallHistoryActivity extends XmppActivity implements XmppConnectionService.OnConversationUpdate, XmppConnectionService.OnAccountUpdate {
    private final ExecutorService loader = Executors.newSingleThreadExecutor();
    private final List<CallHistoryEntry> calls = new ArrayList<>();
    private final List<CallHistoryEntry> allCalls = new ArrayList<>();
    private final List<CallHistoryEntry> people = new ArrayList<>();
    private final CallsAdapter adapter = new CallsAdapter();
    private final PeopleAdapter peopleAdapter = new PeopleAdapter();
    private ListView peopleList;
    private String selectedPerson;
    private int generation;
    private Conversation pendingCall;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_call_history);
        setSupportActionBar(findViewById(R.id.toolbar));
        if (getSupportActionBar() != null) {
            getSupportActionBar().setTitle(R.string.main_nav_calls);
            getSupportActionBar().setDisplayHomeAsUpEnabled(false);
        }
        ListView list = findViewById(R.id.call_history_list);
        list.setAdapter(adapter);
        list.setEmptyView(findViewById(R.id.call_history_empty));
        selectedPerson = state == null ? getPreferences().getString("main_navigation_call_person", null) : state.getString("selected_call_person");
        peopleList = findViewById(R.id.call_history_people);
        if (peopleList != null) {
            peopleList.setAdapter(peopleAdapter);
            peopleList.setEmptyView(findViewById(R.id.call_history_people_empty));
            peopleList.setOnItemClickListener((parent, view, position, id) -> {
                FloatingNavigation.consumeBack(this);
                selectedPerson = CallHistoryGroups.key(people.get(position));
                getPreferences().edit().putString("main_navigation_call_person", selectedPerson).apply();
                updateSelection();
                list.setSelection(0);
            });
        }
        FloatingNavigation.attach(this, R.id.main_nav_calls, findViewById(R.id.tablet_navigation_pane));
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        state.putString("selected_call_person", selectedPerson);
        super.onSaveInstanceState(state);
    }

    @Override void onBackendConnected() { refreshUiReal(); }
    @Override public void onConversationUpdate() { refreshUi(); }
    @Override public void onAccountUpdate() { refreshUi(); }

    @Override protected void refreshUiReal() {
        if (xmppConnectionService == null || loader.isShutdown()) return;
        final XmppConnectionService service = xmppConnectionService;
        final int request = ++generation;
        loader.execute(() -> {
            List<CallHistoryEntry> entries = service.databaseBackend.getRecentCalls(500);
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed() || request != generation || xmppConnectionService != service) return;
                allCalls.clear();
                for (CallHistoryEntry entry : entries) {
                    if (service.findAccountByUuid(entry.accountUuid) == null) continue;
                    try { Jid.ofEscaped(entry.peer); allCalls.add(entry); } catch (IllegalArgumentException ignored) { }
                }
                people.clear();
                people.addAll(CallHistoryGroups.people(allCalls));
                if (!people.isEmpty() && people.stream().noneMatch(entry -> CallHistoryGroups.key(entry).equals(selectedPerson))) {
                    selectedPerson = CallHistoryGroups.key(people.get(0));
                }
                updateSelection();
            });
        });
    }

    private void updateSelection() {
        calls.clear();
        calls.addAll(peopleList == null ? allCalls : CallHistoryGroups.forPerson(allCalls, selectedPerson));
        if (peopleList != null) {
            String title = getString(R.string.main_nav_select_person);
            for (int i = 0; i < people.size(); i++) {
                CallHistoryEntry person = people.get(i);
                if (CallHistoryGroups.key(person).equals(selectedPerson)) {
                    title = name(person);
                    peopleList.setItemChecked(i, true);
                    break;
                }
            }
            ((TextView) findViewById(R.id.call_history_peer)).setText(title);
        }
        adapter.notifyDataSetChanged();
        peopleAdapter.notifyDataSetChanged();
    }

    private String name(CallHistoryEntry entry) {
        Account account = xmppConnectionService == null ? null : xmppConnectionService.findAccountByUuid(entry.accountUuid);
        return account == null ? entry.peer : account.getRoster().getContact(Jid.ofEscaped(entry.peer).asBareJid()).getDisplayName();
    }

    private Conversation conversation(CallHistoryEntry entry) {
        if (xmppConnectionService == null) return null;
        Account account = xmppConnectionService.findAccountByUuid(entry.accountUuid);
        if (account == null) return null;
        return xmppConnectionService.findOrCreateConversation(account, Jid.ofEscaped(entry.peer).asBareJid(), false, true);
    }

    private void call(CallHistoryEntry entry) {
        Conversation conversation = conversation(entry);
        if (conversation == null) return;
        if (xmppConnectionService.getJingleConnectionManager().getOngoingRtpConnection(conversation.getContact()).isPresent()) {
            CallManager.returnToOngoingCall(this, conversation);
            return;
        }
        if (!conversation.getAccount().isEnabled()) {
            ToastCompat.makeText(this, R.string.account_status_disabled, ToastCompat.LENGTH_SHORT).show();
            return;
        }
        pendingCall = conversation;
        CallManager.checkPermissionAndTriggerAudioCall(this, conversation);
    }

    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        if (requestCode == ConversationFragment.REQUEST_START_AUDIO_CALL) {
            Conversation requested = pendingCall;
            pendingCall = null;
            if (requested != null && results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED && xmppConnectionService != null) {
                CallManager.checkPermissionAndTriggerAudioCall(this, requested);
            }
        }
    }

    @Override protected void onDestroy() {
        ++generation;
        loader.shutdownNow();
        pendingCall = null;
        super.onDestroy();
    }

    private final class CallsAdapter extends BaseAdapter {
        @Override public int getCount() { return calls.size(); }
        @Override public CallHistoryEntry getItem(int position) { return calls.get(position); }
        @Override public long getItemId(int position) { return position; }
        @Override public View getView(int position, View recycled, ViewGroup parent) {
            View row = recycled == null ? LayoutInflater.from(CallHistoryActivity.this).inflate(R.layout.call_history_row, parent, false) : recycled;
            CallHistoryEntry entry = getItem(position);
            // A focusable call button suppresses ListView's item-click callback.
            // Give the row its own chat action while keeping the button accessible.
            row.setFocusable(true);
            row.setOnClickListener(v -> {
                Conversation target = conversation(entry);
                if (target != null) switchToConversation(target);
            });
            Account account = xmppConnectionService == null ? null : xmppConnectionService.findAccountByUuid(entry.accountUuid);
            Contact contact = account == null ? null : account.getRoster().getContact(Jid.ofEscaped(entry.peer).asBareJid());
            String name = contact == null ? entry.peer : contact.getDisplayName();
            ((TextView) row.findViewById(R.id.call_history_name)).setText(name);
            int kind = entry.received ? (entry.session.successful ? R.string.incoming_call : R.string.missed_call) : R.string.outgoing_call;
            String description = getString(kind) + " · " + UIHelper.readableTimeDifferenceFull(CallHistoryActivity.this, entry.timestamp);
            if (entry.session.duration > 0) {
                long seconds = entry.session.duration / 1000;
                description += String.format(Locale.getDefault(), " · %d:%02d", seconds / 60, seconds % 60);
            }
            if (account != null && xmppConnectionService.getAccounts().size() > 1) description += "\n" + account.getJid().asBareJid();
            ((TextView) row.findViewById(R.id.call_history_description)).setText(description);
            ((ImageView) row.findViewById(R.id.call_history_direction)).setImageResource(RtpSessionStatus.getDrawable(entry.received, entry.session.successful, ThemeHelper.isDark(findTheme())));
            ImageView action = row.findViewById(R.id.call_history_call);
            action.setColorFilter(StyledAttributes.getColor(CallHistoryActivity.this, R.attr.colorAccent));
            action.setContentDescription(getString(R.string.main_nav_call_contact, name));
            action.setEnabled(account != null);
            action.setOnClickListener(v -> call(entry));
            return row;
        }
    }

    private final class PeopleAdapter extends BaseAdapter {
        @Override public int getCount() { return people.size(); }
        @Override public CallHistoryEntry getItem(int position) { return people.get(position); }
        @Override public long getItemId(int position) { return position; }
        @Override public View getView(int position, View recycled, ViewGroup parent) {
            View row = recycled == null ? LayoutInflater.from(CallHistoryActivity.this).inflate(R.layout.call_history_person_row, parent, false) : recycled;
            CallHistoryEntry entry = getItem(position);
            row.setBackgroundColor(StyledAttributes.getColor(CallHistoryActivity.this,
                    CallHistoryGroups.key(entry).equals(selectedPerson) ? R.attr.color_background_tertiary : R.attr.color_background_secondary));
            ((TextView) row.findViewById(R.id.call_person_name)).setText(name(entry));
            Account account = xmppConnectionService == null ? null : xmppConnectionService.findAccountByUuid(entry.accountUuid);
            String description = UIHelper.readableTimeDifferenceFull(CallHistoryActivity.this, entry.timestamp);
            if (account != null && xmppConnectionService.getAccounts().size() > 1) description += "\n" + account.getJid().asBareJid();
            ((TextView) row.findViewById(R.id.call_person_description)).setText(description);
            ImageView avatar = row.findViewById(R.id.call_person_avatar);
            if (account != null) AvatarWorkerTask.loadAvatar(account.getRoster().getContact(Jid.ofEscaped(entry.peer).asBareJid()), avatar, R.dimen.avatar);
            else avatar.setImageDrawable(null);
            return row;
        }
    }
}
