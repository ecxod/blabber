package de.xmpp.blabber.ui;

import android.Manifest;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Bundle;
import android.preference.PreferenceManager;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.core.app.ActivityCompat;
import java.util.ArrayList;
import java.util.List;
import de.xmpp.blabber.R;
import de.xmpp.blabber.utils.CallPermissions;
import de.xmpp.blabber.utils.ThemeHelper;

public final class CallPermissionsActivity extends XmppActivity {
    public static final String EXTRA_REQUEST="request_call_permissions";
    private static final int REQUEST=0x5c21;
    private boolean startedRequest;
    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);setTheme(ThemeHelper.find(this));setContentView(R.layout.activity_call_permissions);
        setSupportActionBar(findViewById(R.id.toolbar));configureActionBar(getSupportActionBar());
        if(getSupportActionBar()!=null)getSupportActionBar().setTitle(R.string.call_permission_title);
        startedRequest=saved!=null&&saved.getBoolean("startedRequest");
        findViewById(R.id.call_permission_request).setOnClickListener(v->requestMissing());
    }
    @Override public void onResume() {
        super.onResume();render();
        if(!startedRequest&&getIntent().getBooleanExtra(EXTRA_REQUEST,false)) {
            startedRequest=true;findViewById(R.id.call_permission_request).post(()->{if(!isFinishing())requestMissing();});
        }
    }
    @Override protected void onSaveInstanceState(Bundle out){out.putBoolean("startedRequest",startedRequest);super.onSaveInstanceState(out);}
    @Override void onBackendConnected(){render();}
    @Override protected void refreshUiReal(){render();}
    private void render() {
        if(findViewById(R.id.call_permission_rows)==null)return;
        CallPermissions.State state=CallPermissions.read(this,xmppConnectionService);
        TextView status=findViewById(R.id.call_permission_status);
        status.setText(state.ready()?R.string.call_permission_ready:R.string.call_permission_warning_title);
        LinearLayout rows=findViewById(R.id.call_permission_rows);rows.removeAllViews();
        for(CallPermissions.Issue issue:CallPermissions.Issue.values()) {
            if(issue==CallPermissions.Issue.CAMERA&&!CallPermissions.hasCamera(this))continue;
            if(issue==CallPermissions.Issue.CALL_CHANNEL&&!state.missing.contains(issue))continue;
            if(issue==CallPermissions.Issue.FULL_SCREEN&&Build.VERSION.SDK_INT<34)continue;
            boolean missing=state.missing.contains(issue);
            TextView detail=new TextView(this);detail.setPadding(0,20,0,0);
            detail.setText(getString(CallPermissions.title(issue))+": "+getString(missing?R.string.call_permission_missing:R.string.call_permission_allowed)
                    +(missing?"\n"+getString(CallPermissions.description(issue)):""));
            rows.addView(detail);
            if(missing) {
                Button action=new Button(this);action.setId(actionId(issue));
                action.setText(R.string.call_permission_fix);
                action.setOnClickListener(v->fix(issue,state.blockedChannel));rows.addView(action);
            }
        }
        findViewById(R.id.call_permission_request).setVisibility(state.ready()?View.GONE:View.VISIBLE);
    }
    private static int actionId(CallPermissions.Issue issue) {
        switch(issue) {
            case NOTIFICATIONS:return R.id.call_permission_fix_notifications;
            case CALL_CHANNEL:return R.id.call_permission_fix_channel;
            case MICROPHONE:return R.id.call_permission_fix_microphone;
            case CAMERA:return R.id.call_permission_fix_camera;
            default:return R.id.call_permission_fix_fullscreen;
        }
    }
    private void fix(CallPermissions.Issue issue,String channel) {
        String permission=issue==CallPermissions.Issue.MICROPHONE?Manifest.permission.RECORD_AUDIO:
                issue==CallPermissions.Issue.CAMERA?Manifest.permission.CAMERA:
                issue==CallPermissions.Issue.NOTIFICATIONS&&Build.VERSION.SDK_INT>=33?Manifest.permission.POST_NOTIFICATIONS:null;
        if(permission!=null&&!CallPermissions.granted(this,permission)&&canAsk(permission))request(new String[]{permission});
        else openSettings(CallPermissions.settings(this,issue,channel));
    }
    private boolean canAsk(String permission) {
        SharedPreferences preferences=PreferenceManager.getDefaultSharedPreferences(this);
        boolean asked=preferences.getBoolean("call_permission_asked."+permission,false)
                || (Manifest.permission.POST_NOTIFICATIONS.equals(permission)&&preferences.getBoolean("notification_permission_requested",false));
        return !asked || ActivityCompat.shouldShowRequestPermissionRationale(this,permission);
    }
    private void requestMissing() {
        List<String> ask=new ArrayList<>();
        for(String permission:CallPermissions.missingRuntime(this))if(canAsk(permission))ask.add(permission);
        if(!ask.isEmpty()){request(ask.toArray(new String[0]));return;}
        CallPermissions.State state=CallPermissions.read(this,xmppConnectionService);
        for(CallPermissions.Issue issue:state.missing){fix(issue,state.blockedChannel);return;}
    }
    private void request(String[] permissions) {
        SharedPreferences.Editor editor=PreferenceManager.getDefaultSharedPreferences(this).edit();
        for(String permission:permissions)editor.putBoolean("call_permission_asked."+permission,true);
        editor.apply();ActivityCompat.requestPermissions(this,permissions,REQUEST);
    }
    private void openSettings(Intent intent) {
        try{startActivity(intent);}
        catch(ActivityNotFoundException error){startActivity(CallPermissions.appSettings(this));}
    }
    @Override public void onRequestPermissionsResult(int code,@NonNull String[] permissions,@NonNull int[] results) {
        super.onRequestPermissionsResult(code,permissions,results);if(code==REQUEST)render();
    }
}
