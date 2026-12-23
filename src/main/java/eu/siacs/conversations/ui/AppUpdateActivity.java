package eu.siacs.conversations.ui;

import android.app.DownloadManager;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.preference.PreferenceManager;
import android.provider.Settings;
import android.text.format.Formatter;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.ProgressBar;
import android.widget.TextView;
import androidx.core.content.FileProvider;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import java.io.File;
import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import eu.siacs.conversations.BuildConfig;
import eu.siacs.conversations.R;
import eu.siacs.conversations.services.UpdateService;
import eu.siacs.conversations.utils.ThemeHelper;
import eu.siacs.conversations.updates.ApkUpdater;
import eu.siacs.conversations.updates.GithubRelease;

/** User-initiated GitHub updates, including resume after rotation or process restart. */
public final class AppUpdateActivity extends XmppActivity {
    private static final int INSTALL_PERMISSION=0x5b10,INSTALL_APK=0x5b11;
    private static final ExecutorService FILES=Executors.newSingleThreadExecutor();
    private static final AtomicBoolean PREPARING=new AtomicBoolean();
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final Runnable tick=()->poll();
    private ApkUpdater updater;
    private GithubRelease release;
    private TextView latest,message,transfer;
    private ProgressBar progress;
    private Button action,check,cancel,notes;
    private CheckBox previews;
    private boolean resumed,checking,verifying,loaded,autoInstall,permissionReturn,direct=true;
    private UpdateService lookup;
    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);setTheme(ThemeHelper.find(this));setContentView(R.layout.activity_app_update);
        setSupportActionBar(findViewById(R.id.toolbar));configureActionBar(getSupportActionBar());
        if(getSupportActionBar()!=null)getSupportActionBar().setTitle(R.string.github_update_title);
        View root=findViewById(R.id.github_update_root);
        if(Build.VERSION.SDK_INT>=35)ViewCompat.setOnApplyWindowInsetsListener(root,(view,insets)-> {
            Insets bars=insets.getInsets(WindowInsetsCompat.Type.systemBars()|WindowInsetsCompat.Type.displayCutout());
            view.setPadding(bars.left,bars.top,bars.right,bars.bottom);return insets;
        });
        ((TextView)findViewById(R.id.github_update_installed)).setText(getString(R.string.github_update_installed,BuildConfig.VERSION_NAME));
        latest=findViewById(R.id.github_update_version);message=findViewById(R.id.github_update_message);transfer=findViewById(R.id.github_update_transfer);
        progress=findViewById(R.id.github_update_progress);action=findViewById(R.id.github_update_action);check=findViewById(R.id.github_update_check);
        cancel=findViewById(R.id.github_update_cancel);notes=findViewById(R.id.github_update_release);previews=findViewById(R.id.github_update_beta);
        updater=new ApkUpdater(this);autoInstall=saved!=null&&saved.getBoolean("autoInstall");permissionReturn=saved!=null&&saved.getBoolean("permissionReturn");
        if(!BuildConfig.GITHUB_APK_INSTALLER){finish();return;}
        release=updater.candidate();
        if(release!=null && GithubRelease.compareVersions(release.version,BuildConfig.VERSION_NAME)<=0){updater.cancel();release=null;}
        previews.setChecked(UpdateService.includePrereleases(this));
        if(BuildConfig.APPLICATION_ID.endsWith(".crypto"))previews.setVisibility(View.GONE);
        previews.setOnCheckedChangeListener((button,enabled)-> {
            PreferenceManager.getDefaultSharedPreferences(this).edit().putBoolean(UpdateService.PRERELEASES,enabled).apply();
            if(xmppConnectionServiceBound)refreshRelease();
        });
        check.setOnClickListener(v->refreshRelease());notes.setOnClickListener(v->openRelease());
        cancel.setOnClickListener(v->{autoInstall=false;updater.cancel();renderCandidate();});
        action.setOnClickListener(v->act());renderCandidate();
    }
    @Override protected void refreshUiReal(){}
    @Override void onBackendConnected() {
        direct=!xmppConnectionService.useTorToConnect()&&!xmppConnectionService.useI2PToConnect();
        if(!direct && updater.id()>=0){autoInstall=false;updater.cancel();}
        if(!loaded){loaded=true;if(updater.id()<0)refreshRelease();else{renderCandidate();poll();}}
    }
    @Override public void onResume() {
        super.onResume();resumed=true;
        if(updater==null)return;
        if(permissionReturn) {
            permissionReturn=false;
            if(Build.VERSION.SDK_INT>=26 && getPackageManager().canRequestPackageInstalls())autoInstall=true;
        }
        poll();
    }
    @Override public void onPause(){resumed=false;handler.removeCallbacks(tick);super.onPause();}
    @Override protected void onDestroy(){handler.removeCallbacks(tick);if(lookup!=null)lookup.cancel(true);super.onDestroy();}
    @Override protected void onSaveInstanceState(Bundle out){out.putBoolean("autoInstall",autoInstall);out.putBoolean("permissionReturn",permissionReturn);super.onSaveInstanceState(out);}
    private void refreshRelease() {
        if(checking || !xmppConnectionServiceBound)return;
        checking=true;action.setEnabled(false);check.setEnabled(false);previews.setEnabled(false);
        message.setText(R.string.github_update_checking);progress.setVisibility(View.VISIBLE);progress.setIndeterminate(true);
        lookup=new UpdateService(this,xmppConnectionService,result->{
            if(isFinishing()||isDestroyed())return;checking=false;direct=result.directDownload;
            if(result.error){showFailure(R.string.github_update_check_failed);return;}
            release=result.release;renderCandidate();
        });
        lookup.executeOnExecutor(UpdateService.THREAD_POOL_EXECUTOR,"true");
    }
    private void renderCandidate() {
        if(updater==null)return;
        handler.removeCallbacks(tick);progress.setVisibility(View.GONE);transfer.setVisibility(View.GONE);
        boolean pending=updater.id()>=0;
        check.setEnabled(!checking&&!verifying&&!pending);previews.setEnabled(!checking&&!verifying&&!pending);
        cancel.setVisibility(pending?View.VISIBLE:View.GONE);notes.setVisibility(release!=null?View.VISIBLE:View.GONE);
        latest.setText(release==null?"":getString(R.string.github_update_latest,release.version)
                +(release.size>0?" · "+Formatter.formatShortFileSize(this,release.size):""));
        boolean newer=release!=null && release.hasApk() && GithubRelease.compareVersions(release.version,BuildConfig.VERSION_NAME)>0;
        action.setVisibility(newer||pending?View.VISIBLE:View.GONE);action.setEnabled(!checking&&!verifying);
        action.setText(direct?R.string.github_update_download:R.string.github_update_browser);
        if(!checking && !verifying)message.setText(!loaded&&release==null?R.string.github_update_checking:newer?(direct?R.string.github_update_confirmation:R.string.github_update_proxy):R.string.no_update_available);
        if(!loaded&&release==null)check.setEnabled(false);
        if(pending&&resumed)handler.post(tick);
    }
    private void act() {
        if(checking || verifying || release==null || !xmppConnectionServiceBound)return;
        if(!direct){openRelease();return;}
        if(updater.id()>=0) {
            try {
                ApkUpdater.Progress state=updater.progress();
                if(state.status==DownloadManager.STATUS_SUCCESSFUL){autoInstall=true;prepare();return;}
                return;
            }catch(IOException error){updater.cancel();}
        }
        try{updater.start(release);autoInstall=true;renderCandidate();poll();}
        catch(IOException error){showFailure(R.string.github_update_download_failed);}
    }
    private void poll() {
        handler.removeCallbacks(tick);
        if(!resumed || checking || verifying || updater==null || updater.id()<0)return;
        GithubRelease saved=updater.candidate();if(saved!=null)release=saved;
        try {
            ApkUpdater.Progress state=updater.progress();
            cancel.setVisibility(View.VISIBLE);previews.setEnabled(false);check.setEnabled(false);
            if(state.status==DownloadManager.STATUS_SUCCESSFUL) {
                if(state.ready==null || autoInstall){prepare();return;}
                boolean permission=Build.VERSION.SDK_INT<26 || getPackageManager().canRequestPackageInstalls();
                action.setEnabled(true);action.setVisibility(View.VISIBLE);action.setText(permission?R.string.github_update_install:R.string.github_update_allow);
                progress.setVisibility(View.GONE);message.setText(permission?R.string.github_update_ready:R.string.github_update_permission);return;
            }
            action.setEnabled(false);progress.setVisibility(View.VISIBLE);
            progress.setIndeterminate(state.total<=0);
            if(state.total>0)progress.setProgress((int)Math.min(100,state.downloaded*100/state.total));
            transfer.setVisibility(View.VISIBLE);
            transfer.setText(getString(R.string.github_update_transfer,Formatter.formatShortFileSize(this,state.downloaded),
                    state.total>0?Formatter.formatShortFileSize(this,state.total):getString(R.string.unknown_file_size)));
            message.setText(state.status==DownloadManager.STATUS_PAUSED?R.string.github_update_waiting:R.string.github_update_downloading);
            handler.postDelayed(tick,600);
        }catch(IOException error){autoInstall=false;updater.cancel();showFailure(R.string.github_update_download_failed);}
    }
    private void prepare() {
        if(!PREPARING.compareAndSet(false,true)){handler.postDelayed(tick,600);return;}
        final long id=updater.id();verifying=true;action.setEnabled(false);check.setEnabled(false);
        message.setText(R.string.github_update_verifying);progress.setVisibility(View.VISIBLE);progress.setIndeterminate(true);
        FILES.execute(()-> {
            File file=null;Exception error=null;
            try{file=updater.prepare(id);}catch(Exception failure){error=failure;}
            final File ready=file;final Exception failure=error;PREPARING.set(false);
            handler.post(()-> {
                if(isFinishing()||isDestroyed())return;verifying=false;
                if(updater.id()!=id){renderCandidate();return;}
                if(failure!=null) {
                    autoInstall=false;updater.cancel();showFailure(failure instanceof ApkUpdater.Failure?problem(((ApkUpdater.Failure)failure).problem):R.string.github_update_invalid);return;
                }
                progress.setVisibility(View.GONE);message.setText(R.string.github_update_ready);
                action.setEnabled(true);action.setText(R.string.github_update_install);cancel.setEnabled(true);
                if(autoInstall&&resumed){autoInstall=false;install(ready);}
                else if(resumed)poll();
            });
        });
    }
    private void install(File file) {
        if(Build.VERSION.SDK_INT>=26 && !getPackageManager().canRequestPackageInstalls()) {
            message.setText(R.string.github_update_permission);action.setText(R.string.github_update_allow);
            permissionReturn=true;
            try{startActivityForResult(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+getPackageName())),INSTALL_PERMISSION);}
            catch(ActivityNotFoundException error){permissionReturn=false;showFailure(R.string.github_update_permission);}
            return;
        }
        try {
            Uri uri=FileProvider.getUriForFile(this,getPackageName()+".files",file);
            Intent intent=new Intent(Intent.ACTION_INSTALL_PACKAGE).setData(uri)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).putExtra(Intent.EXTRA_RETURN_RESULT,true);
            intent.setClipData(ClipData.newRawUri("Blabber update",uri));
            message.setText(R.string.github_update_installer);startActivityForResult(intent,INSTALL_APK);
        }catch(ActivityNotFoundException|SecurityException error){showFailure(R.string.github_update_install_failed);}
    }
    @Override protected void onActivityResult(int request,int result,Intent data) {
        super.onActivityResult(request,result,data);
        if(request==INSTALL_APK){autoInstall=false;message.setText(result==RESULT_OK?R.string.github_update_installed_ok:R.string.github_update_ready);}
    }
    private void openRelease() {
        if(release==null)return;
        try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(release.releaseUrl)));}
        catch(ActivityNotFoundException error){showFailure(R.string.no_application_found_to_open_link);}
    }
    private void showFailure(int text) {
        progress.setVisibility(View.GONE);transfer.setVisibility(View.GONE);message.setText(text);
        cancel.setVisibility(updater!=null&&updater.id()>=0?View.VISIBLE:View.GONE);
        check.setEnabled(true);previews.setEnabled(true);action.setEnabled(release!=null);action.setText(R.string.github_update_download);
    }
    private static int problem(ApkUpdater.Problem problem) {
        switch(problem) {
            case CHECKSUM:return R.string.github_update_checksum;
            case PACKAGE:return R.string.github_update_package;
            case SIGNATURE:return R.string.github_update_signature;
            case VERSION:return R.string.github_update_not_newer;
            case RELEASE:return R.string.github_update_wrong_release;
            case ANDROID:return R.string.github_update_android;
            case ABI:return R.string.github_update_abi;
            case DISTRIBUTION:return R.string.github_update_distribution;
            case DOWNLOAD:return R.string.github_update_download_failed;
            default:return R.string.github_update_invalid;
        }
    }
}
