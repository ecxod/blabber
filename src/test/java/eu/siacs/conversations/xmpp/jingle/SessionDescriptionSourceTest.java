package eu.siacs.conversations.xmpp.jingle;

import static org.junit.Assert.*;
import android.app.Application;
import java.util.Arrays;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import eu.siacs.conversations.xml.Element;
import eu.siacs.conversations.xml.XmlReader;
import eu.siacs.conversations.xmpp.jingle.stanzas.JinglePacket;
import eu.siacs.conversations.xmpp.stanzas.IqPacket;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 36, application = Application.class)
public class SessionDescriptionSourceTest {
    private SessionDescription original(boolean fid) {
        return SessionDescription.parse(String.join("\r\n", Arrays.asList(
                "v=0", "o=- 1 1 IN IP4 127.0.0.1", "s=-", "t=0 0",
                "a=group:BUNDLE video", "a=msid-semantic: WMS stream",
                "m=video 9 UDP/TLS/RTP/SAVPF 96 97", "c=IN IP4 0.0.0.0",
                "a=mid:video", "a=sendrecv", "a=rtcp-mux",
                "a=ice-ufrag:synthetic", "a=ice-pwd:synthetic-test-value-only",
                "a=fingerprint:sha-256 00:11:22:33", "a=setup:actpass",
                "a=rtpmap:96 VP8/90000", "a=rtpmap:97 rtx/90000", "a=fmtp:97 apt=96",
                fid ? "a=ssrc-group:FID 111 222" : "a=ssrc-group:SIM 111 222",
                "a=ssrc:111 cname:synthetic", "a=ssrc:111 msid:stream video-track-0123",
                "a=ssrc:222 cname:synthetic", "a=ssrc:222 msid:stream video-track-012", "")));
    }
    private SessionDescription fromWire(SessionDescription original) throws Exception {
        String wire = RtpContentMap.of(original).toJinglePacket(JinglePacket.Action.SESSION_INITIATE, "synthetic-session").toString();
        try (XmlReader reader = new XmlReader()) {
            reader.setInputStream(new ByteArrayInputStream(wire.getBytes(StandardCharsets.UTF_8)));
            Element element = reader.readElement(reader.readTag());
            IqPacket iq = new IqPacket();
            iq.setAttributes(element.getAttributes());
            iq.setChildren(element.getChildren());
            return SessionDescription.of(RtpContentMap.of(JinglePacket.upgrade(iq)));
        }
    }
    @Test public void jingleToSdpKeepsRepairSourceOnPrimaryTrackAndPreservesTransportAndCodecs() throws Exception {
        SessionDescription original = original(true);
        SessionDescription result = fromWire(original);
        assertTrue(result.media.get(0).attributes.get("ssrc").contains("222 msid:stream video-track-0123"));
        assertFalse(result.media.get(0).attributes.get("ssrc").contains("222 msid:stream video-track-012"));
        for (String attribute : new String[]{"ssrc-group", "ice-ufrag", "ice-pwd", "fingerprint", "setup", "rtpmap", "fmtp"}) {
            assertEquals(attribute, original.media.get(0).attributes.get(attribute), result.media.get(0).attributes.get(attribute));
        }
        assertTrue(result.media.get(0).attributes.containsKey("rtcp-mux"));
        assertTrue(result.media.get(0).attributes.get("ssrc").contains("111 cname:synthetic"));
        assertTrue(result.media.get(0).attributes.get("ssrc").contains("222 cname:synthetic"));
    }
    @Test public void otherGroupingSemanticsDoNotMergeDifferentTrackIdentities() throws Exception {
        SessionDescription original = original(false);
        original.media.get(0).attributes.put("ssrc", "111 msid:second-stream video-track-0123");
        SessionDescription result = fromWire(original);
        assertTrue(result.media.get(0).attributes.get("ssrc").contains("222 msid:stream video-track-012"));
        assertTrue(result.media.get(0).attributes.get("ssrc").contains("111 msid:stream video-track-0123"));
        assertTrue(result.media.get(0).attributes.get("ssrc").contains("111 msid:second-stream video-track-0123"));
    }
}
