package eu.siacs.conversations.crypto.ox;

import android.util.Xml;
import org.xmlpull.v1.XmlPullParser;
import java.io.IOException;
import java.io.StringReader;
import java.nio.ByteBuffer;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.text.ParsePosition;
import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Date;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.TimeZone;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import eu.siacs.conversations.generator.AbstractGenerator;
import eu.siacs.conversations.xml.Element;
import eu.siacs.conversations.xmpp.Jid;

/** XEP-0373/0374 framing only. Message cryptography remains in OpenKeychain. */
public final class OxPayload {
    public static final String NS = "urn:xmpp:openpgp:0";
    public static final String IM = "urn:xmpp:openpgp:im:0";
    public static final String KEYS = NS + ":public-keys";
    public static final int MAX_BYTES = 1024 * 1024;
    public static final int MAX_KEYS = 32;
    private static final Pattern DATE = Pattern.compile("(\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2})(?:\\.(\\d{1,9}))?(Z|[+-]\\d{2}:\\d{2})");
    private static final SecureRandom RANDOM = new SecureRandom();
    private OxPayload() {}

    public static String bare(String jid) throws IOException {
        try { return Jid.of(jid).asBareJid().toEscapedString(); }
        catch (RuntimeException error) { throw new IOException("Invalid XMPP address", error); }
    }

    public static String fingerprint(String value) throws IOException {
        if (value == null || !value.matches("[0-9A-Fa-f]{40}")) throw new IOException("Invalid OpenPGP fingerprint");
        return value.toUpperCase(Locale.ROOT);
    }

    public static long timestamp(String value) throws IOException {
        Matcher match = DATE.matcher(value == null ? "" : value);
        if (!match.matches()) throw new IOException("Invalid OX timestamp");
        String fraction = ((match.group(2) == null ? "" : match.group(2)) + "000").substring(0, 3);
        String offset = match.group(3).equals("Z") ? "+0000" : match.group(3).replace(":", "");
        String normalized = match.group(1) + "." + fraction + offset;
        SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSSZ", Locale.US);
        format.setLenient(false);
        ParsePosition position = new ParsePosition(0);
        Date date = format.parse(normalized, position);
        if (date == null || position.getIndex() != normalized.length()) throw new IOException("Invalid OX timestamp");
        return date.getTime();
    }

    public static byte[] encode(String body, Set<String> recipients, long time) throws IOException {
        if (body == null || recipients.isEmpty() || recipients.size() > 64) throw new IOException("Missing OX recipients");
        Element content = new Element("signcrypt", NS);
        for (String recipient : recipients) content.addChild("to", NS).setAttribute("jid", bare(recipient));
        content.addChild("time", NS).setAttribute("stamp", AbstractGenerator.getTimestamp(time));
        byte[] padding = new byte[32 + RANDOM.nextInt(224)];
        RANDOM.nextBytes(padding);
        content.addChild("rpad", NS).setContent(android.util.Base64.encodeToString(padding, android.util.Base64.NO_WRAP));
        content.addChild("payload", NS).addChild("body", "jabber:client").setContent(body);
        byte[] bytes = content.toString().getBytes(StandardCharsets.UTF_8);
        if (bytes.length > MAX_BYTES) throw new IOException("OX message is too large");
        return bytes;
    }

    /** Bounded parser: no DTDs/entities, mixed content, trailing roots or deep trees. */
    public static Element xml(byte[] bytes) throws IOException {
        if (bytes.length == 0 || bytes.length > MAX_BYTES) throw new IOException("Invalid OX content size");
        try {
            String text = StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString();
            if (text.contains("<!DOCTYPE") || text.contains("<!ENTITY")) throw new IOException("OX document declarations are forbidden");
            XmlPullParser parser = Xml.newPullParser();
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true);
            parser.setInput(new StringReader(text));
            ArrayDeque<Element> stack = new ArrayDeque<>();
            Element root = null;
            int nodes = 0;
            for (int event = parser.nextToken(); event != XmlPullParser.END_DOCUMENT; event = parser.nextToken()) {
                if (event == XmlPullParser.DOCDECL) throw new IOException("OX entity declarations are forbidden");
                if (event == XmlPullParser.START_TAG) {
                    if (++nodes > 2048 || stack.size() >= 16) throw new IOException("OX XML is too complex");
                    Element element = new Element(parser.getName(), parser.getNamespace());
                    for (int i = 0; i < parser.getAttributeCount(); i++) {
                        String namespace = parser.getAttributeNamespace(i);
                        if ("http://www.w3.org/XML/1998/namespace".equals(namespace) && "lang".equals(parser.getAttributeName(i))) {
                            element.setAttribute("xml:lang", parser.getAttributeValue(i));
                        } else {
                            if (namespace != null && !namespace.isEmpty()) throw new IOException("Unsupported OX attribute namespace");
                            element.setAttribute(parser.getAttributeName(i), parser.getAttributeValue(i));
                        }
                    }
                    if (stack.isEmpty()) {
                        if (root != null) throw new IOException("Multiple OX roots");
                        root = element;
                    } else {
                        Element parent = stack.peek();
                        if (parent.getContent() != null && !parent.getContent().trim().isEmpty()) throw new IOException("OX mixed content");
                        parent.addChild(element);
                    }
                    stack.push(element);
                } else if (event == XmlPullParser.END_TAG) {
                    if (stack.isEmpty()) throw new IOException("Invalid OX nesting");
                    stack.pop();
                } else if (event == XmlPullParser.TEXT || event == XmlPullParser.CDSECT || event == XmlPullParser.IGNORABLE_WHITESPACE || event == XmlPullParser.ENTITY_REF) {
                    String value = parser.getText();
                    if (event == XmlPullParser.ENTITY_REF && (value == null || !(Arrays.asList("amp", "lt", "gt", "quot", "apos").contains(parser.getName()) || parser.getName().startsWith("#")))) throw new IOException("OX entity declarations are forbidden");
                    if (stack.isEmpty()) {
                        if (!value.trim().isEmpty()) throw new IOException("Trailing OX content");
                    } else {
                        Element element = stack.peek();
                        if (!element.getChildren().isEmpty() && !value.trim().isEmpty()) throw new IOException("OX mixed content");
                        if (element.getChildren().isEmpty()) element.setContent((element.getContent() == null ? "" : element.getContent()) + value);
                    }
                }
            }
            if (root == null || !stack.isEmpty()) throw new IOException("Incomplete OX content");
            return root;
        } catch (IOException error) { throw error; }
        catch (Exception error) { throw new IOException("Invalid OX XML", error); }
    }

    public static String decode(byte[] plaintext, String recipient, long receivedTime) throws IOException {
        Element content = xml(plaintext);
        if (!"signcrypt".equals(content.getName()) || !NS.equals(content.getNamespace())) throw new IOException("OX requires signed and encrypted content");
        Element payload = null;
        Element time = null;
        Set<String> recipients = new HashSet<>();
        for (Element child : content.getChildren()) {
            if (!NS.equals(child.getNamespace())) throw new IOException("Invalid OX content namespace");
            switch (child.getName()) {
                case "to":
                    if (!child.getChildren().isEmpty() || !recipients.add(bare(child.getAttribute("jid")))) throw new IOException("Invalid OX recipients");
                    break;
                case "time":
                    if (time != null || !child.getChildren().isEmpty()) throw new IOException("Duplicate OX timestamp");
                    time = child;
                    break;
                case "payload":
                    if (payload != null) throw new IOException("Duplicate OX payload");
                    payload = child;
                    break;
                case "rpad":
                    if (!child.getChildren().isEmpty()) throw new IOException("Invalid OX padding");
                    break;
                default: throw new IOException("Unknown OX content element");
            }
        }
        if (payload == null || time == null || !recipients.contains(bare(recipient))) throw new IOException("OX recipient does not match this conversation");
        long signedTime = timestamp(time.getAttribute("stamp"));
        // The archive/offline delay timestamp, rather than today's clock, is used for history.
        if (signedTime > receivedTime + 15 * 60 * 1000L) throw new IOException("OX timestamp is in the future");
        Element body = null;
        Set<String> languages = new HashSet<>();
        for (Element child : payload.getChildren()) {
            if ("body".equals(child.getName()) && ("jabber:client".equals(child.getNamespace()) || "jabber:server".equals(child.getNamespace()))) {
                String language = child.getAttribute("xml:lang");
                if (!languages.add(language == null ? "" : language) || !child.getChildren().isEmpty()) throw new IOException("Invalid OX message body");
                if (body == null || language == null || language.isEmpty()) body = child;
            }
        }
        if (body == null) throw new IOException("OX message has no text body");
        return body.getContent() == null ? "" : body.getContent();
    }
}
