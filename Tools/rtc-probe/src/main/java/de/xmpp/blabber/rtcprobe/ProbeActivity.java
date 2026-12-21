package de.xmpp.blabber.rtcprobe;

import android.app.Activity;
import android.os.Bundle;
import android.util.Log;
import android.widget.TextView;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.webrtc.DefaultVideoDecoderFactory;
import org.webrtc.DefaultVideoEncoderFactory;
import org.webrtc.EglBase;
import org.webrtc.Logging;
import org.webrtc.PeerConnection;
import org.webrtc.PeerConnectionFactory;
import org.webrtc.MediaConstraints;
import org.webrtc.SdpObserver;
import org.webrtc.SessionDescription;
import org.webrtc.VideoSource;
import org.webrtc.VideoTrack;
import org.webrtc.audio.JavaAudioDeviceModule;
import eu.siacs.conversations.xmpp.jingle.IceServerFactory;
import eu.siacs.conversations.xmpp.jingle.RtpSourceGroups;

/** Local compatibility checks using synthetic video metadata; no accounts or capture. */
public final class ProbeActivity extends Activity {
    private static final String TAG = "BlabberRtcProbe";
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        TextView output = new TextView(this);
        output.setText("Checking native connection initialization…");
        setContentView(output);
        new Thread(() -> {
            String result;
            try { result=check(); }
            catch (Throwable error) { Log.e(TAG,"Probe failed",error); result=error.getClass().getSimpleName()+": "+error.getMessage(); }
            final String message=result;
            runOnUiThread(() -> output.setText(message));
        },"rtc-probe").start();
    }
    private String check() throws Exception {
        PeerConnectionFactory.initialize(PeerConnectionFactory.InitializationOptions.builder(this)
                .setFieldTrials("WebRTC-BindUsingInterfaceName/Enabled/")
                .setInjectableLogger((message,severity,tag) -> Log.e(TAG,tag+": "+message), Logging.Severity.LS_ERROR)
                .createInitializationOptions());
        EglBase egl=EglBase.create();
        org.webrtc.audio.AudioDeviceModule audio=JavaAudioDeviceModule.builder(this).createAudioDeviceModule();
        PeerConnectionFactory factory=PeerConnectionFactory.builder()
                .setVideoDecoderFactory(new DefaultVideoDecoderFactory(egl.getEglBaseContext()))
                .setVideoEncoderFactory(new DefaultVideoEncoderFactory(egl.getEglBaseContext(),true,true))
                .setAudioDeviceModule(audio).createPeerConnectionFactory();
        PeerConnection.Observer observer=(PeerConnection.Observer)Proxy.newProxyInstance(
                PeerConnection.Observer.class.getClassLoader(),new Class<?>[]{PeerConnection.Observer.class},(p,m,a)->null);
        List<String> rows=new ArrayList<>();
        try {
            for (boolean legacy : new boolean[]{false,true}) {
                checkOne(factory,observer,rows,"empty-"+(legacy?"app":"default"),Collections.emptyList(),legacy);
                for (String uri : new String[]{"stun:example.invalid:3478", "stun:example.invalid:3478?transport=udp",
                        "stun:example.invalid:3478?transport=tcp", "stuns:example.invalid:5349?transport=tcp",
                        "turn:example.invalid:3478?transport=udp", "turns:example.invalid:5349?transport=tcp"}) {
                    PeerConnection.IceServer server=PeerConnection.IceServer.builder(uri)
                            .setUsername("probe-user").setPassword("synthetic-test-value").createIceServer();
                    checkOne(factory,observer,rows,uri+" "+(legacy?"app":"default"),Collections.singletonList(server),legacy);
                }
                for (String[] service : new String[][]{
                        {"stun","udp","3478"}, {"turn","udp","3478"},
                        {"turn","tcp","3478"}, {"turns","tcp","5349"}}) {
                    PeerConnection.IceServer normalized=IceServerFactory.create(service[0],"example.invalid",service[2],service[1],"probe-user","synthetic-test-value");
                    if (normalized==null) throw new IllegalStateException("Supported service rejected");
                    checkOne(factory,observer,rows,"FIXED "+service[0]+"/"+service[1]+" "+(legacy?"app":"default"),Collections.singletonList(normalized),legacy);
                }
            }
            checkFidInterop(factory, observer, rows);
        } finally { factory.dispose(); audio.release(); egl.release(); }
        return String.join("\n",rows);
    }
    private void checkFidInterop(PeerConnectionFactory factory, PeerConnection.Observer observer,
                                 List<String> rows) throws Exception {
        PeerConnection.RTCConfiguration config = new PeerConnection.RTCConfiguration(Collections.emptyList());
        config.sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN;
        PeerConnection sender = factory.createPeerConnection(config, observer);
        if (sender == null) throw new IllegalStateException("Synthetic sender initialization failed");
        VideoSource source = factory.createVideoSource(false);
        VideoTrack track = factory.createVideoTrack("probe-video-0123", source);
        try {
            sender.addTrack(track, Collections.singletonList("probe-stream"));
            AtomicReference<String> offer = new AtomicReference<>();
            AtomicReference<String> error = new AtomicReference<>();
            CountDownLatch ready = new CountDownLatch(1);
            sender.createOffer(new Observer() {
                @Override public void onCreateSuccess(SessionDescription description) {
                    offer.set(description.description); ready.countDown();
                }
                @Override public void onCreateFailure(String message) { error.set(message); ready.countDown(); }
            }, new MediaConstraints());
            if (!ready.await(10, TimeUnit.SECONDS) || offer.get() == null)
                throw new IllegalStateException("Synthetic offer failed: " + error.get());
            Matcher fid = Pattern.compile("(?m)^a=ssrc-group:FID (\\d+) (\\d+)\\r?$").matcher(offer.get());
            if (!fid.find()) throw new IllegalStateException("Synthetic offer has no retransmission group");
            String primary = fid.group(1), repair = fid.group(2);
            Map<String, String> msids = new LinkedHashMap<>();
            msids.put(primary, "probe-stream probe-video-0123");
            msids.put(repair, "probe-stream probe-video-012");
            String base = offer.get().replaceAll("(?m)^a=msid:[^\\r\\n]*\\r?\\n", "")
                    .replaceAll("(?m)^a=ssrc:[^\\r\\n]* msid:[^\\r\\n]*\\r?\\n", "");
            String before = remoteOfferError(factory, observer, config, withMsids(base, msids));
            if (before == null || !before.contains("Media section has more than one track"))
                throw new IllegalStateException("Original FID mismatch was not reproduced");
            record(rows, "FID mismatched track IDs: REJECTED (expected)");
            Map<String, String> fixed = RtpSourceGroups.normalizeFidMsids(msids,
                    Collections.singletonList(Arrays.asList(primary, repair)));
            String after = remoteOfferError(factory, observer, config, withMsids(base, fixed));
            if (after != null) throw new IllegalStateException("Normalized FID offer rejected: " + after);
            record(rows, "FIXED FID primary/retransmission track identity: PASS");
            String separate = remoteOfferError(factory, observer, config, withMsids(base,
                    RtpSourceGroups.normalizeFidMsids(msids, Collections.emptyList())));
            if (separate == null) throw new IllegalStateException("Unassociated distinct tracks were merged");
            record(rows, "Distinct track IDs without normalization: REJECTED (expected)");
        } finally { sender.dispose(); track.dispose(); source.dispose(); }
    }
    private static String withMsids(String sdp, Map<String, String> msids) {
        StringBuilder result = new StringBuilder(sdp);
        for (Map.Entry<String, String> entry : msids.entrySet())
            result.append("a=ssrc:").append(entry.getKey()).append(" msid:").append(entry.getValue()).append("\r\n");
        return result.toString();
    }
    private static String remoteOfferError(PeerConnectionFactory factory, PeerConnection.Observer observer,
                                           PeerConnection.RTCConfiguration config, String offer) throws Exception {
        PeerConnection receiver = factory.createPeerConnection(config, observer);
        if (receiver == null) throw new IllegalStateException("Synthetic receiver initialization failed");
        try {
            CountDownLatch ready = new CountDownLatch(1);
            AtomicReference<String> error = new AtomicReference<>();
            receiver.setRemoteDescription(new Observer() {
                @Override public void onSetSuccess() { ready.countDown(); }
                @Override public void onSetFailure(String message) { error.set(message); ready.countDown(); }
            }, new SessionDescription(SessionDescription.Type.OFFER, offer));
            if (!ready.await(10, TimeUnit.SECONDS)) throw new IllegalStateException("Remote offer timed out");
            return error.get();
        } finally { receiver.dispose(); }
    }
    private static void record(List<String> rows, String row) { rows.add(row); Log.i(TAG, row); }
    private static class Observer implements SdpObserver {
        @Override public void onCreateSuccess(SessionDescription description) { }
        @Override public void onSetSuccess() { }
        @Override public void onCreateFailure(String error) { }
        @Override public void onSetFailure(String error) { }
    }
    private void checkOne(PeerConnectionFactory factory,PeerConnection.Observer observer,List<String> rows,
                          String name,List<PeerConnection.IceServer> servers,boolean legacy) {
        PeerConnection.RTCConfiguration config=new PeerConnection.RTCConfiguration(servers);
        if (legacy) {
            config.tcpCandidatePolicy=PeerConnection.TcpCandidatePolicy.DISABLED;
            config.continualGatheringPolicy=PeerConnection.ContinualGatheringPolicy.GATHER_CONTINUALLY;
            config.sdpSemantics=PeerConnection.SdpSemantics.UNIFIED_PLAN;
            config.rtcpMuxPolicy=PeerConnection.RtcpMuxPolicy.NEGOTIATE;
            config.enableImplicitRollback=true;
        }
        PeerConnection connection=factory.createPeerConnection(config,observer);
        String row=name+": "+(connection==null?"FAILED":"PASS");
        rows.add(row); Log.i(TAG,row);
        if(connection!=null)connection.dispose();
    }
}
