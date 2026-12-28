package de.xmpp.blabber.ui.util;

import android.content.Context;
import android.preference.ListPreference;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.os.LocaleListCompat;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import de.xmpp.blabber.R;

/** Uses the same locale preference as Android system settings, with pre-33 storage. */
public final class LanguageSettings {
    private LanguageSettings() {}

    private static String[] tags(Context context) {
        List<String> tags = new ArrayList<>();
        for (String tag : context.getResources().getStringArray(R.array.app_language_tags)) tags.add(tag);
        tags.sort(Comparator.comparing(LanguageSettings::nativeName, String.CASE_INSENSITIVE_ORDER));
        tags.add(0, "");
        return tags.toArray(new String[0]);
    }

    private static String nativeName(String tag) {
        Locale locale = Locale.forLanguageTag(tag);
        return locale.getDisplayName(locale);
    }

    private static String[] labels(Context context, String[] tags) {
        String[] labels = new String[tags.length];
        labels[0] = context.getString(R.string.pref_system_language);
        for (int i = 1; i < tags.length; i++) labels[i] = nativeName(tags[i]);
        return labels;
    }

    public static String selectedTag() {
        LocaleListCompat locales = AppCompatDelegate.getApplicationLocales();
        return locales.isEmpty() ? "" : locales.get(0).toLanguageTag();
    }

    public static void select(String tag) {
        AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(tag));
    }

    public static void configure(ListPreference preference) {
        if (preference == null) return;
        String[] values = tags(preference.getContext());
        preference.setPersistent(false);
        preference.setEntryValues(values);
        preference.setEntries(labels(preference.getContext(), values));
        preference.setValue(selectedTag());
        CharSequence entry = preference.getEntry();
        preference.setSummary(entry == null ? nativeName(selectedTag()) : entry);
        preference.setOnPreferenceChangeListener((p, value) -> {
            select(value.toString());
            return true;
        });
    }

    public static void showPicker(Context context) {
        String[] values = tags(context);
        int selected = java.util.Arrays.asList(values).indexOf(selectedTag());
        new AlertDialog.Builder(context).setTitle(R.string.pref_app_language)
                .setSingleChoiceItems(labels(context, values), selected, (dialog, index) -> {
                    dialog.dismiss();
                    select(values[index]);
                }).setNegativeButton(android.R.string.cancel, null).show();
    }
}
