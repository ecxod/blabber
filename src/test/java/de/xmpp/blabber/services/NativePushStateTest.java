package de.xmpp.blabber.services;

import static org.junit.Assert.*;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.unifiedpush.android.connector.data.PushEndpoint;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = {23, 36}, application = android.app.Application.class)
public class NativePushStateTest {
    NativePushState state;
    final String account = "fixture-account";
    @Before public void setup() {
        RuntimeEnvironment.getApplication().getSharedPreferences("native-push", 0).edit().clear().commit();
        state = new NativePushState(RuntimeEnvironment.getApplication());
        state.allow(account);
    }
    PushEndpoint endpoint(String path) { return new PushEndpoint("https://push.example.invalid/"+path, null, false); }
    String revision() { return state.read(account).optString("revision"); }
    byte[] wake(JSONObject values) { return values.toString().getBytes(StandardCharsets.UTF_8); }
    JSONObject payload() throws Exception { return new JSONObject().put("v",1).put("node","opaque-node").put("time",System.currentTimeMillis()); }
    @Test public void googleWinsAndWithoutGoogleTheSavedOrSingleExternalProviderWins() {
        assertEquals("app", PushPolicy.select("app", Arrays.asList("ntfy","app"), "ntfy"));
        assertEquals("ntfy", PushPolicy.select("app", Arrays.asList("ntfy","other"), "ntfy"));
        assertEquals("ntfy", PushPolicy.select("app", Collections.singletonList("ntfy"), null));
        assertNull(PushPolicy.select("app", Arrays.asList("ntfy","other"), "missing"));
        assertNull(PushPolicy.select("app", Collections.emptyList(), null));
    }
    @Test public void anOldRegistrationCannotMakeARotatedEndpointReadyOrFailItsNewRegistration() {
        state.endpoint(account, endpoint("old")); String old = revision();
        state.endpoint(account, endpoint("new")); String current = revision();
        assertFalse(state.acknowledge(account, old, "old-node", "old-secret"));
        assertTrue(state.acknowledge(account, current, "opaque-node", "secret"));
        state.status(account, old, "timeout");
        assertTrue(state.read(account).optBoolean("ready"));
        assertFalse(state.endpoint(account, endpoint("new")));
        assertTrue(state.read(account).optBoolean("ready"));
    }
    @Test public void onlyKnownAcknowledgedFreshWakeMessagesCanStartWorkAndDeliveryChecksNeverDo() throws Exception {
        state.endpoint(account, endpoint("first"));
        assertFalse(state.accepts(account, wake(payload())));
        state.acknowledge(account, revision(), "opaque-node", "secret");
        assertTrue(state.accepts(account, wake(payload())));
        assertFalse(state.accepts("unknown", wake(payload())));
        assertFalse(state.accepts(account, wake(payload().put("node", "other"))));
        assertFalse(state.accepts(account, wake(payload().put("time", System.currentTimeMillis()-8*86400_000L))));
        assertFalse(state.accepts(account, wake(payload().put("check",true))));
        assertFalse(state.accepts(account, new byte[4097]));
        state.remove(account);
        assertFalse(state.accepts(account, wake(payload())));
        assertFalse(state.endpoint(account, endpoint("late")));
    }
    @Test public void installationAndReadinessSurviveCreatingANewStateInstance() {
        state.endpoint(account, endpoint("first"));
        state.acknowledge(account, revision(), "opaque-node", "secret");
        NativePushState restored = new NativePushState(RuntimeEnvironment.getApplication());
        assertEquals(state.installation(), restored.installation());
        assertTrue(restored.read(account).optBoolean("ready"));
    }
}
