package eu.siacs.conversations.services;

import static eu.siacs.conversations.http.HttpConnectionManager.getProxy;
import android.app.Activity;
import android.app.PendingIntent;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.AsyncTask;
import android.os.Build;
import android.preference.PreferenceManager;
import android.text.format.Formatter;
import android.util.Log;
import androidx.appcompat.app.AlertDialog;
import java.io.InputStreamReader;
import java.io.Reader;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import javax.net.ssl.HttpsURLConnection;
import org.json.JSONTokener;
import eu.siacs.conversations.BuildConfig;
import eu.siacs.conversations.Config;
import eu.siacs.conversations.R;
import eu.siacs.conversations.ui.AppUpdateActivity;
import eu.siacs.conversations.updates.GithubRelease;
import me.drakeet.support.toast.ToastCompat;

/** Git builds can install verified APKs; store builds retain their existing update delivery. */
public class UpdateService extends AsyncTask<String,Object,UpdateService.Wrapper> {
    public static final String PRERELEASES="github_prereleases";
    public interface Callback {void complete(Wrapper result);}
    private final Context context;
    private final boolean useTor,useI2P,ready;
    private final NotificationService notifications;
    private final Callback callback;
    public UpdateService(Context context,XmppConnectionService service){this(context,service,null);}
    public UpdateService(Context context,XmppConnectionService service,Callback callback) {
        this.context=context;this.callback=callback;this.ready=service!=null;
        this.useTor=ready&&service.useTorToConnect();this.useI2P=ready&&service.useI2PToConnect();
        this.notifications=ready?service.getNotificationService():null;
    }
    public static boolean includePrereleases(Context context) {
        return BuildConfig.APPLICATION_ID.endsWith(".crypto") || PreferenceManager.getDefaultSharedPreferences(context)
                .getBoolean(PRERELEASES,BuildConfig.VERSION_NAME.contains("-"));
    }
    @Override protected Wrapper doInBackground(String... params) {
        Wrapper result=new Wrapper();result.interactive=params.length>0&&Boolean.parseBoolean(params[0]);
        result.directDownload=BuildConfig.GITHUB_APK_INSTALLER&&!useTor&&!useI2P;
        if(!ready){result.error=true;return result;}
        HttpsURLConnection connection=null;
        try {
            boolean previews=BuildConfig.GITHUB_APK_INSTALLER&&includePrereleases(context);
            String endpoint=previews?Config.UPDATE_URL.replaceFirst("/latest$","?per_page=50"):Config.UPDATE_URL;
            URL url=new URL(endpoint);
            connection=(HttpsURLConnection)(useI2P?url.openConnection(getProxy(true)):useTor?url.openConnection(getProxy(false)):url.openConnection());
            connection.setConnectTimeout(Config.SOCKET_TIMEOUT*1000);connection.setReadTimeout(Config.SOCKET_TIMEOUT*1000);
            connection.setRequestProperty("Accept","application/vnd.github+json");
            connection.setRequestProperty("X-GitHub-Api-Version","2026-03-10");
            connection.setRequestProperty("User-Agent",BuildConfig.APPLICATION_ID+"/"+BuildConfig.VERSION_NAME);
            connection.setInstanceFollowRedirects(false);
            if(connection.getResponseCode()!=HttpsURLConnection.HTTP_OK)throw new java.io.IOException("Release endpoint HTTP "+connection.getResponseCode());
            StringBuilder body=new StringBuilder();
            try(Reader reader=new InputStreamReader(connection.getInputStream(),StandardCharsets.UTF_8)) {
                char[] buffer=new char[4096];int count;
                while((count=reader.read(buffer))!=-1) {
                    if(body.length()+count>4*1024*1024)throw new java.io.IOException("Release response too large");
                    body.append(buffer,0,count);
                }
            }
            result.release=GithubRelease.select(new JSONTokener(body.toString()).nextValue(),BuildConfig.APPLICATION_ID.endsWith(".crypto"),previews);
            if(result.release!=null) {
                result.version=result.release.version;result.releaseUrl=result.release.releaseUrl;result.fileSize=result.release.size;
                result.updateAvailable=compareVersions(result.version,BuildConfig.VERSION_NAME.replaceFirst("-playstore$",""))>0
                        && (!BuildConfig.GITHUB_APK_INSTALLER || result.release.hasApk());
            }
        }catch(Exception error){Log.w(Config.LOGTAG,"Unable to check GitHub updates",error);result.error=true;}
        finally {if(connection!=null)connection.disconnect();}
        return result;
    }
    @Override protected void onPostExecute(Wrapper result) {
        if(callback!=null){callback.complete(result);return;}
        if(result.error){if(result.interactive)ToastCompat.makeText(context,R.string.github_update_check_failed,ToastCompat.LENGTH_LONG).show();return;}
        if(!result.updateAvailable){if(result.interactive)ToastCompat.makeText(context,R.string.no_update_available,ToastCompat.LENGTH_LONG).show();return;}
        if(context instanceof Activity && !((Activity)context).isFinishing() && !((Activity)context).isDestroyed() && ((Activity)context).hasWindowFocus()) {
            String size=result.fileSize>0?Formatter.formatShortFileSize(context,result.fileSize):context.getString(R.string.unknown_file_size);
            new AlertDialog.Builder(context).setTitle(R.string.update_available_title)
                    .setMessage(context.getString(R.string.update_available,result.version,size))
                    .setNegativeButton(R.string.remind_later,null).setPositiveButton(R.string.update,(dialog,which)->open(result)).show();
        }else if(notifications!=null) {
            Intent intent=updateIntent(result);intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            PendingIntent pending=PendingIntent.getActivity(context,0,intent,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
            String size=result.fileSize>0?Formatter.formatShortFileSize(context,result.fileSize):context.getString(R.string.unknown_file_size);
            notifications.AppUpdateServiceNotification(notifications.AppUpdateNotification(pending,result.version,size));
        }
    }
    private Intent updateIntent(Wrapper result) {
        return BuildConfig.GITHUB_APK_INSTALLER?new Intent(context,AppUpdateActivity.class):new Intent(Intent.ACTION_VIEW,Uri.parse(result.releaseUrl));
    }
    private void open(Wrapper result) {
        try {context.startActivity(updateIntent(result).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));}
        catch(ActivityNotFoundException error){ToastCompat.makeText(context,R.string.failed,ToastCompat.LENGTH_LONG).show();}
    }
    static int compareVersions(String remote,String installed){return GithubRelease.compareVersions(remote,installed);}
    public static final class Wrapper {
        public boolean error,interactive,updateAvailable,directDownload;
        public String version,releaseUrl;
        public long fileSize=-1;
        public GithubRelease release;
    }
}
