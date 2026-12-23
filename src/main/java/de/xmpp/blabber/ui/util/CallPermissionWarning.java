package de.xmpp.blabber.ui.util;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.TextView;
import androidx.appcompat.app.AlertDialog;
import de.xmpp.blabber.R;
import de.xmpp.blabber.ui.CallPermissionsActivity;
import de.xmpp.blabber.utils.CallPermissions;

/** A fresh start rechecks grants; dismissing the explanation never removes the warning. */
public final class CallPermissionWarning {
    public interface Reader { CallPermissions.State read(); }
    private static final String SAVED="call_permission_warning_shown";
    private final Activity activity;
    private final Reader reader;
    private boolean prompted,leavingForSetup;
    private AlertDialog dialog;
    public CallPermissionWarning(Activity activity,Reader reader,Bundle saved) {
        this.activity=activity;this.reader=reader;prompted=saved!=null&&saved.getBoolean(SAVED);
        View banner=activity.findViewById(R.id.call_permission_warning);
        if(banner!=null)banner.setOnClickListener(v->open(false));
        View action=activity.findViewById(R.id.call_permission_warning_action);
        if(action!=null)action.setOnClickListener(v->open(false));
    }
    public void refresh() {
        CallPermissions.State state=reader.read();
        View banner=activity.findViewById(R.id.call_permission_warning);
        if(banner!=null)banner.setVisibility(state.ready()?View.GONE:View.VISIBLE);
        TextView summary=activity.findViewById(R.id.call_permission_warning_summary);
        if(summary!=null)summary.setText(state.details(activity));
        if(state.ready()&&dialog!=null){dialog.dismiss();dialog=null;}
        if(!state.ready()&&!prompted&&activity.hasWindowFocus()&&!activity.isFinishing()&&!activity.isDestroyed()) {
            prompted=true;
            dialog=new AlertDialog.Builder(activity).setTitle(R.string.call_permission_warning_title)
                    .setMessage(state.details(activity)).setNegativeButton(R.string.call_permission_later,(d,w)->{})
                    .setPositiveButton(R.string.call_permission_setup,(d,w)->open(true)).create();
            dialog.show();
        }
    }
    private void open(boolean request) {
        leavingForSetup=true;
        activity.startActivity(new Intent(activity,CallPermissionsActivity.class).putExtra(CallPermissionsActivity.EXTRA_REQUEST,request));
    }
    public void stop() {
        if(dialog!=null){dialog.dismiss();dialog=null;}
        if(!leavingForSetup&&!activity.isChangingConfigurations())prompted=false;
        leavingForSetup=false;
    }
    public void save(Bundle out){out.putBoolean(SAVED,prompted);}
}
