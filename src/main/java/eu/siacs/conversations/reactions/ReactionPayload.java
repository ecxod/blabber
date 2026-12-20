package eu.siacs.conversations.reactions;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;
import eu.siacs.conversations.xml.Element;

/** XEP-0444 replaces a sender's complete set, including an empty removal. */
public final class ReactionPayload {
    public static final String NAMESPACE = "urn:xmpp:reactions:0";
    public static final String[] SUGGESTIONS = {"👍", "❤️", "😂", "😮", "😢", "🙏"};
    public final String target;
    public final List<String> emojis;
    public ReactionPayload(String target, List<String> emojis) {
        this.target = target; this.emojis = new ArrayList<>(new TreeSet<>(emojis));
    }
    public Element element() {
        Element result = new Element("reactions");
        result.setAttribute("xmlns", NAMESPACE); result.setAttribute("id", target);
        for (String emoji : emojis) result.addChild("reaction").setContent(emoji);
        return result;
    }
    public static ReactionPayload read(Element packet, EmojiCatalog catalog) {
        Element reactions = null;
        for (Element child : packet.getChildren()) {
            if (child.getName().equals("reactions") && NAMESPACE.equals(child.getNamespace())) {
                if (reactions != null) return null;
                reactions = child;
            }
        }
        if (reactions == null || !validId(reactions.getAttribute("id")) || reactions.getChildren().size() > 32) return null;
        List<String> values = new ArrayList<>();
        for (Element child : reactions.getChildren()) {
            String value = child.getContent(), ns = child.getNamespace();
            if (child.getName().equals("reaction") && (ns == null || NAMESPACE.equals(ns))
                    && child.getChildren().isEmpty() && value != null
                    && value.getBytes(StandardCharsets.UTF_8).length <= 64 && catalog.contains(value)) values.add(value);
        }
        if (!reactions.getChildren().isEmpty() && values.isEmpty()) return null;
        return new ReactionPayload(reactions.getAttribute("id"), values);
    }
    public static boolean validId(String value) {
        return value != null && !value.isEmpty() && value.getBytes(StandardCharsets.UTF_8).length <= 1024;
    }
    public static boolean newer(long timestamp, String event, long oldTime, String oldEvent) {
        return !event.equals(oldEvent) && (timestamp > oldTime || (timestamp == oldTime && event.compareTo(oldEvent) > 0));
    }
}
