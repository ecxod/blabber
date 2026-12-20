package eu.siacs.conversations.reactions;

import android.content.Context;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** The same offline Unicode catalog and German search terms as Blabber on iPhone. */
public final class EmojiCatalog {
    private static volatile EmojiCatalog instance;
    public final List<Entry> entries;
    private final Set<String> sequences = new HashSet<>();
    public static final class Entry {
        public final String emoji, name, germanName, search;
        Entry(JSONObject value) {
            emoji = value.optString("emoji"); name = value.optString("name");
            germanName = value.optString("germanName");
            search = fold(emoji + " " + name + " " + germanName + " " + value.optString("keywords"));
        }
        public String title() { return Locale.getDefault().getLanguage().equals("de") ? germanName : name; }
    }
    private EmojiCatalog(Context context) {
        List<Entry> items = new ArrayList<>();
        try (InputStream stream = context.getAssets().open("reactions/EmojiCatalog.json");
             InputStreamReader reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
            StringBuilder json = new StringBuilder(); char[] buffer = new char[8192]; int n;
            while ((n = reader.read(buffer)) != -1) json.append(buffer, 0, n);
            JSONObject document = new JSONObject(json.toString());
            JSONArray groups = document.getJSONArray("groups");
            for (int i = 0; i < groups.length(); i++) {
                JSONArray values = groups.getJSONObject(i).getJSONArray("emojis");
                for (int j = 0; j < values.length(); j++) {
                    Entry entry = new Entry(values.getJSONObject(j)); items.add(entry); sequences.add(entry.emoji);
                }
            }
            JSONArray aliases = document.getJSONArray("aliases");
            for (int i = 0; i < aliases.length(); i++) sequences.add(aliases.getString(i));
        } catch (Exception error) { throw new IllegalStateException("Unable to load emoji catalog", error); }
        entries = Collections.unmodifiableList(items);
    }
    public static EmojiCatalog get(Context context) {
        if (instance == null) synchronized (EmojiCatalog.class) {
            if (instance == null) instance = new EmojiCatalog(context.getApplicationContext());
        }
        return instance;
    }
    public boolean contains(String emoji) { return emoji != null && sequences.contains(emoji); }
    public List<Entry> search(String query) {
        String[] words = fold(query).trim().split("\\s+"); List<Entry> result = new ArrayList<>();
        for (Entry entry : entries) {
            boolean matches = true;
            for (String word : words) if (!entry.search.contains(word)) { matches = false; break; }
            if (matches) result.add(entry);
        }
        return result;
    }
    private static String fold(String value) {
        return Normalizer.normalize(value == null ? "" : value.replace("\uFE0F", ""), Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
    }
}
