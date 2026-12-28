package de.xmpp.blabber.ui;

import static org.junit.Assert.*;
import android.app.Application;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.preference.CheckBoxPreference;
import android.preference.ListPreference;
import android.preference.PreferenceManager;
import android.text.SpannableStringBuilder;
import android.text.style.URLSpan;
import android.widget.FrameLayout;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.os.LocaleListCompat;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import de.xmpp.blabber.R;
import de.xmpp.blabber.persistance.FileBackend;
import de.xmpp.blabber.ui.util.LanguageSettings;
import de.xmpp.blabber.ui.util.MyLinkify;
import de.xmpp.blabber.utils.StorageHelper;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = {23, 36}, application = Application.class, qualifiers = "en")
public class ClearSettingsTest {
    public static class Host extends AppCompatActivity {
        @Override public void onCreate(Bundle state) {
            setTheme(R.style.ConversationsTheme);
            super.onCreate(state);
            FrameLayout frame = new FrameLayout(this);
            frame.setId(R.id.settings_content);
            setContentView(frame);
            if (state == null) getFragmentManager().beginTransaction()
                    .add(R.id.settings_content, new SettingsFragment(), "settings").commit();
            getFragmentManager().executePendingTransactions();
        }
        SettingsFragment settings() { return (SettingsFragment) getFragmentManager().findFragmentByTag("settings"); }
    }

    @After public void cleanup() {
        AppCompatDelegate.setApplicationLocales(LocaleListCompat.getEmptyLocaleList());
        FileBackend.switchStorage(false);
    }

    @Test public void setupShowsLanguageAndOptInPreviewsWithoutInvidious() {
        try (org.robolectric.android.controller.ActivityController<Host> controller = Robolectric.buildActivity(Host.class).setup()) {
            Host host = controller.get();
            assertNotNull(host.settings().findPreference("app_language"));
            android.view.View form = host.getLayoutInflater().inflate(R.layout.activity_edit_account, null);
            assertEquals(android.view.View.VISIBLE, form.findViewById(R.id.name_port).getVisibility());
            assertNotNull(form.findViewById(R.id.hostname));
            assertNotNull(form.findViewById(R.id.port));
            assertFalse(((CheckBoxPreference) host.settings().findPreference("show_links_inside")).isChecked());
            assertNull(host.settings().findPreference("use_invidious"));
            assertNull(host.settings().findPreference("invidious_host"));
            assertNull(host.settings().findPreference("show_foreground_service"));
            assertNull(host.settings().findPreference("enable_multi_accounts"));
            assertNull(host.settings().findPreference("show_connection_options"));
            assertNull(host.settings().findPreference("use_tor"));
        }
    }

    @Test public void languageSelectionChangesResourcesAndCanFollowSystemAgain() {
        try (org.robolectric.android.controller.ActivityController<Host> controller = Robolectric.buildActivity(Host.class).setup()) {
            ListPreference preference = (ListPreference) controller.get().settings().findPreference("app_language");
            LanguageSettings.configure(preference);
            assertFalse(preference.isPersistent());
            assertTrue(java.util.Arrays.asList(preference.getEntryValues()).contains("de-DE"));
            assertTrue(java.util.Arrays.asList(preference.getEntryValues()).contains("ro-RO"));
            assertTrue(preference.getOnPreferenceChangeListener().onPreferenceChange(preference, "de-DE"));
            Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
            controller.recreate();
            assertEquals("de-DE", LanguageSettings.selectedTag());
            // Robolectric stores API-33+ LocaleManager choices but does not dispatch
            // the system configuration update; older AppCompat updates resources itself.
            if (android.os.Build.VERSION.SDK_INT < 33)
                assertEquals("Sprache der App", controller.get().getString(R.string.pref_app_language));
            LanguageSettings.select("ro-RO");
            Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
            controller.recreate();
            assertEquals("ro-RO", LanguageSettings.selectedTag());
            if (android.os.Build.VERSION.SDK_INT < 33)
                assertEquals("Limba aplicației", controller.get().getString(R.string.pref_app_language));
            org.robolectric.RuntimeEnvironment.setQualifiers("en");
            LanguageSettings.select("");
            Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
            controller.recreate();
            assertEquals("", LanguageSettings.selectedTag());
        }
    }

    @Test public void unrelatedPreferenceChangesDoNotSilentlySelectPrivateStorage() {
        SettingsActivity activity = Robolectric.buildActivity(SettingsActivity.class).get();
        SharedPreferences preferences = PreferenceManager.getDefaultSharedPreferences(activity);
        FileBackend.switchStorage(false);
        activity.onSharedPreferenceChanged(preferences, "unrelated_setting");
        assertEquals(0, FileBackend.STORAGE_INDEX.get());
        preferences.edit().putBoolean(SettingsActivity.USE_INNER_STORAGE, true).commit();
        activity.onSharedPreferenceChanged(preferences, SettingsActivity.USE_INNER_STORAGE);
        assertEquals(1, FileBackend.STORAGE_INDEX.get());
        assertTrue(StorageHelper.getAppMediaDirectory(activity, "Images").startsWith(activity.getFilesDir().getAbsolutePath()));
    }

    @Test public void multipleProfilesStayAvailableEvenWithTheOldOptOutPreference() {
        de.xmpp.blabber.services.XmppConnectionService service = Robolectric.buildService(
                de.xmpp.blabber.services.XmppConnectionService.class).get();
        PreferenceManager.getDefaultSharedPreferences(service).edit()
                .putBoolean("enable_multi_accounts", false).commit();
        assertTrue(service.multipleAccounts());
        PreferenceManager.getDefaultSharedPreferences(service).edit()
                .putBoolean("show_connection_options", false).commit();
        assertTrue(service.showExtendedConnectionOptions());
    }

    @Test public void youtubeLinksRemainOrdinaryUnchangedClickableLinks() {
        SpannableStringBuilder text = new SpannableStringBuilder("https://youtu.be/abcdefghijk");
        MyLinkify.addLinks(text, false, false);
        URLSpan[] links = text.getSpans(0, text.length(), URLSpan.class);
        assertEquals(1, links.length);
        assertEquals("https://youtu.be/abcdefghijk", links[0].getURL());
    }
}
