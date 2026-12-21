package eu.siacs.conversations.xmpp.jingle;

import static org.junit.Assert.*;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.Test;

public class RtpSourceGroupsTest {
    private Map<String, String> sources(String repairMsid) {
        Map<String, String> result = new LinkedHashMap<>();
        result.put("111", "stream video-track-0123");
        result.put("222", repairMsid);
        result.put("333", "another-stream separate-track");
        return result;
    }
    @Test public void truncatedRepairTrackUsesItsFidPrimaryIdentityWithoutMutatingInput() {
        Map<String, String> input = sources("stream video-track-012");
        Map<String, String> output = RtpSourceGroups.normalizeFidMsids(input,
                Collections.singletonList(Arrays.asList("111", "222")));
        assertEquals(input.keySet(), output.keySet());
        assertEquals(input.get("111"), output.get("222"));
        assertEquals(input.get("333"), output.get("333"));
        assertEquals("stream video-track-012", input.get("222"));
    }
    @Test public void independentSourcesRemainSeparateWithoutAnExplicitFidGroup() {
        Map<String, String> input = sources("stream separate-track");
        assertEquals(input, RtpSourceGroups.normalizeFidMsids(input, Collections.emptyList()));
    }
    @Test public void missingRepairMsidIsAssociatedOnlyWhenItsSourceExists() {
        Map<String, String> input = sources(null);
        assertEquals(input.get("111"), RtpSourceGroups.normalizeFidMsids(input,
                Collections.singletonList(Arrays.asList("111", "222"))).get("222"));
        assertEquals(input, RtpSourceGroups.normalizeFidMsids(input,
                Collections.singletonList(Arrays.asList("111", "999"))));
    }
    @Test public void missingOrInvalidPrimaryIdentityIsNotGuessed() {
        for (String msid : new String[]{null, "", "stream-only", "stream track extra", "stream\r\ntrack"}) {
            Map<String, String> input = sources("stream separate-track");
            input.put("111", msid);
            assertEquals(input, RtpSourceGroups.normalizeFidMsids(input,
                    Collections.singletonList(Arrays.asList("111", "222"))));
        }
    }
    @Test public void ambiguousAndUnsupportedGroupsAreLeftForNativeValidation() {
        Map<String, String> input = sources("stream separate-track");
        assertEquals(input, RtpSourceGroups.normalizeFidMsids(input,
                Arrays.asList(Arrays.asList("111", "222"), Arrays.asList("333", "222"))));
        assertEquals(input, RtpSourceGroups.normalizeFidMsids(input,
                Collections.singletonList(Arrays.asList("111", "222", "333"))));
        assertEquals(input, RtpSourceGroups.normalizeFidMsids(input,
                Collections.singletonList(Arrays.asList("111", "111"))));
    }
    @Test public void alreadyConsistentSourcesAreUnchanged() {
        Map<String, String> input = sources("stream video-track-0123");
        assertEquals(input, RtpSourceGroups.normalizeFidMsids(input,
                Collections.singletonList(Arrays.asList("111", "222"))));
    }
}
