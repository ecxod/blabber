package de.xmpp.blabber.ui;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.appcompat.app.AlertDialog;
import java.util.List;
import org.json.JSONObject;
import org.unifiedpush.android.connector.UnifiedPush;
import de.xmpp.blabber.R;
import de.xmpp.blabber.entities.Account;
import de.xmpp.blabber.services.NativePushState;
import de.xmpp.blabber.services.PushPolicy;
import de.xmpp.blabber.utils.ThemeHelper;

/** Push is automatic; this screen explains the selected provider and per-account readiness. */
public final class PushSettingsActivity extends XmppActivity implements de.xmpp.blabber.services.XmppConnectionService.OnAccountUpdate {
    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);setTheme(ThemeHelper.find(this));setContentView(R.layout.activity_push_settings);
        setSupportActionBar(findViewById(R.id.toolbar));configureActionBar(getSupportActionBar());
        if(getSupportActionBar()!=null)getSupportActionBar().setTitle(R.string.push_settings_title);
        findViewById(R.id.push_provider_choose).setOnClickListener(v->choose());
        findViewById(R.id.push_registration_retry).setOnClickListener(v->{
            if(xmppConnectionService!=null)xmppConnectionService.getPushManagementService().retryRegistration();render();
        });
        findViewById(R.id.push_distributor_help).setOnClickListener(v->{
            try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse("https://unifiedpush.org/users/distributors/")));}
            catch(android.content.ActivityNotFoundException ignored){}
        });
    }
    @Override public void onResume(){super.onResume();render();}
    @Override void onBackendConnected(){render();}
    @Override protected void refreshUiReal(){render();}
    @Override public void onAccountUpdate(){refreshUi();}
    private List<String> providers(){return UnifiedPush.getDistributors(this);}
    private String selected(){return PushPolicy.select(getPackageName(),providers(),UnifiedPush.getSavedDistributor(this));}
    private String label(String provider) {
        if(getPackageName().equals(provider))return getString(R.string.push_provider_google);
        try{return getPackageManager().getApplicationLabel(getPackageManager().getApplicationInfo(provider,0)).toString();}
        catch(android.content.pm.PackageManager.NameNotFoundException ignored){return provider;}
    }
    private void choose() {
        List<String> values=providers();
        if(values.contains(getPackageName()) || values.size()<2)return;
        CharSequence[] labels=new CharSequence[values.size()];for(int i=0;i<values.size();i++)labels[i]=label(values.get(i));
        new AlertDialog.Builder(this).setTitle(R.string.push_provider_choose).setSingleChoiceItems(labels,
                values.indexOf(selected()),(dialog,which)->{
                    if(xmppConnectionService!=null)xmppConnectionService.getPushManagementService().selectDistributor(values.get(which));
                    dialog.dismiss();render();
                }).setNegativeButton(R.string.cancel,null).show();
    }
    private int status(JSONObject state) {
        if(state.optBoolean("ready"))return R.string.push_status_ready;
        switch(state.optString("status")) {
            case "provider-required":return R.string.push_status_provider_required;
            case "provider-error":return R.string.push_status_provider_error;
            case "unsupported":return R.string.push_status_unsupported;
            case "gateway-error":case "server-error":case "timeout":return R.string.push_status_failed;
            default:return R.string.push_status_registering;
        }
    }
    private void render() {
        if(findViewById(R.id.push_settings_root)==null)return;
        String provider=selected();
        ((TextView)findViewById(R.id.push_provider_status)).setText(provider==null
                ?getString(R.string.push_status_provider_required):getString(R.string.push_provider_selected,label(provider)));
        findViewById(R.id.push_provider_choose).setVisibility(!providers().contains(getPackageName())&&providers().size()>1?View.VISIBLE:View.GONE);
        findViewById(R.id.push_distributor_help).setVisibility(provider==null?View.VISIBLE:View.GONE);
        findViewById(R.id.push_registration_retry).setEnabled(xmppConnectionService!=null&&provider!=null);
        LinearLayout rows=findViewById(R.id.push_account_rows);rows.removeAllViews();
        if(xmppConnectionService==null)return;
        NativePushState state=new NativePushState(this);
        for(Account account:xmppConnectionService.getAccounts()) {
            if(!account.isEnabled())continue;
            TextView detail=new TextView(this);detail.setPadding(0,20,0,20);
            detail.setText(account.getJid().asBareJid().toString()+"\n"+getString(provider==null?R.string.push_status_provider_required:status(state.read(account.getUuid()))));
            rows.addView(detail);
        }
    }
}
