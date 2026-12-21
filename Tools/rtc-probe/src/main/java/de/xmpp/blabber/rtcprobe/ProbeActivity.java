package de.xmpp.blabber.rtcprobe;

import android.app.Activity;
import android.os.Bundle;
import android.util.Log;
import android.widget.TextView;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.webrtc.DefaultVideoDecoderFactory;
import org.webrtc.DefaultVideoEncoderFactory;
import org.webrtc.EglBase;
import org.webrtc.Logging;
import org.webrtc.PeerConnection;
import org.webrtc.PeerConnectionFactory;
import org.webrtc.audio.JavaAudioDeviceModule;
import eu.siacs.conversations.xmpp.jingle.IceServerFactory;

/** Local API compatibility check: no accounts, tracks, offers, or gathering. */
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
    private String check() {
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
        } finally { factory.dispose(); audio.release(); egl.release(); }
        return String.join("\n",rows);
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
