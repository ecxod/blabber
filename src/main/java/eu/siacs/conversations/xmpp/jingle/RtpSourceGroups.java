package eu.siacs.conversations.xmpp.jingle;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Track identity for explicitly associated RTP retransmission sources. */
public final class RtpSourceGroups {
    private RtpSourceGroups() { }

    public static Map<String, String> normalizeFidMsids(
            final Map<String, String> sources, final List<List<String>> fidGroups) {
        final Map<String, String> result = new LinkedHashMap<>(sources);
        final Set<String> seen = new HashSet<>();
        final Set<String> overlapping = new HashSet<>();
        for (List<String> group : fidGroups) {
            for (String id : group) {
                if (!seen.add(id)) overlapping.add(id);
            }
        }
        for (List<String> group : fidGroups) {
            if (group.size() != 2) continue;
            final String primary = group.get(0);
            final String retransmission = group.get(1);
            if (primary.equals(retransmission) || overlapping.contains(primary)
                    || overlapping.contains(retransmission)
                    || !sources.containsKey(retransmission)) continue;
            final String msid = sources.get(primary);
            if (msid == null || !msid.matches("[^\\s]+ [^\\s]+")) continue;
            // FID explicitly associates this repair source with the primary track.
            // Some peers truncate the repair source's track ID during SDP/Jingle
            // conversion. Preserve every SSRC and group; use the primary identity.
            result.put(retransmission, msid);
        }
        return result;
    }
}
