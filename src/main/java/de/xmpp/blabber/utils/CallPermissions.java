package de.xmpp.blabber.utils;

import android.Manifest;
import android.app.NotificationChannel;
import android.app.NotificationChannelGroup;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import de.xmpp.blabber.R;
import de.xmpp.blabber.entities.Conversation;
import de.xmpp.blabber.services.NotificationService;
import de.xmpp.blabber.services.XmppConnectionService;

/** Current OS grants and active call channels; no persisted "already asked" shortcut. */
public final class CallPermissions {
    public enum Issue { NOTIFICATIONS, CALL_CHANNEL, MICROPHONE, CAMERA, FULL_SCREEN }
    public static final class State {
        public final Set<Issue> missing;
        public final String blockedChannel;
        private State(EnumSet<Issue> missing,String channel) {
            this.missing=Collections.unmodifiableSet(missing);blockedChannel=channel;
        }
        public boolean ready(){return missing.isEmpty();}
        public String details(Context context) {
            List<String> lines=new ArrayList<>();
            for(Issue issue:missing)lines.add("• "+context.getString(description(issue)));
            return android.text.TextUtils.join("\n\n",lines);
        }
    }
    public static State evaluate(boolean notifications,boolean channels,boolean microphone,
                                 boolean camera,boolean fullscreen,String blockedChannel) {
        EnumSet<Issue> missing=EnumSet.noneOf(Issue.class);
        if(!notifications)missing.add(Issue.NOTIFICATIONS);
        if(!channels)missing.add(Issue.CALL_CHANNEL);
        if(!microphone)missing.add(Issue.MICROPHONE);
        if(!camera)missing.add(Issue.CAMERA);
        if(!fullscreen)missing.add(Issue.FULL_SCREEN);
        return new State(missing,blockedChannel);
    }
    public static boolean granted(Context context,String permission) {
        return Build.VERSION.SDK_INT<23 || ContextCompat.checkSelfPermission(context,permission)==PackageManager.PERMISSION_GRANTED;
    }
    public static boolean hasCamera(Context context) {
        return context.getPackageManager().hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY);
    }
    public static State read(Context context,XmppConnectionService service) {
        NotificationManager manager=(NotificationManager)context.getSystemService(Context.NOTIFICATION_SERVICE);
        boolean notifications=NotificationManagerCompat.from(context).areNotificationsEnabled()
                && (Build.VERSION.SDK_INT<33 || granted(context,Manifest.permission.POST_NOTIFICATIONS));
        String blocked=null;
        if(Build.VERSION.SDK_INT>=26 && manager!=null) {
            List<String> ids=new ArrayList<>();ids.add(NotificationService.DEFAULT_INCOMING_CALLS_CHANNEL_ID);
            if(service!=null)for(Conversation conversation:service.getConversations()) {
                if(conversation.getMode()==Conversation.MODE_SINGLE && service.hasIndividualNotification(conversation))
                    ids.add(NotificationService.INDIVIDUAL_NOTIFICATION_PREFIX+NotificationService.INCOMING_CALLS_CHANNEL_ID+"_"+conversation.getUuid()+"_"+service.getIndividualNotificationPreference(conversation));
            }
            for(String id:ids) {
                NotificationChannel channel=manager.getNotificationChannel(id);
                if(channel==null)continue; // Service creates channels during initial connection.
                boolean disabled=channel.getImportance()==NotificationManager.IMPORTANCE_NONE;
                if(Build.VERSION.SDK_INT>=28 && channel.getGroup()!=null) {
                    NotificationChannelGroup group=manager.getNotificationChannelGroup(channel.getGroup());
                    disabled|=group!=null && group.isBlocked();
                }
                if(disabled){blocked=id;break;}
            }
        }
        boolean fullscreen=Build.VERSION.SDK_INT<34 || (manager!=null && manager.canUseFullScreenIntent());
        return evaluate(notifications,blocked==null,granted(context,Manifest.permission.RECORD_AUDIO),
                !hasCamera(context)||granted(context,Manifest.permission.CAMERA),fullscreen,blocked);
    }
    public static List<String> missingRuntime(Context context) {
        List<String> permissions=new ArrayList<>();
        if(!granted(context,Manifest.permission.RECORD_AUDIO))permissions.add(Manifest.permission.RECORD_AUDIO);
        if(hasCamera(context)&&!granted(context,Manifest.permission.CAMERA))permissions.add(Manifest.permission.CAMERA);
        if(Build.VERSION.SDK_INT>=33&&!granted(context,Manifest.permission.POST_NOTIFICATIONS))permissions.add(Manifest.permission.POST_NOTIFICATIONS);
        return permissions;
    }
    public static Intent appSettings(Context context) {
        return new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+context.getPackageName()));
    }
    public static Intent settings(Context context,Issue issue,String channel) {
        if(issue==Issue.FULL_SCREEN && Build.VERSION.SDK_INT>=34)
            return new Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT,Uri.parse("package:"+context.getPackageName()));
        if((issue==Issue.NOTIFICATIONS||issue==Issue.CALL_CHANNEL)&&Build.VERSION.SDK_INT>=26) {
            Intent intent=new Intent(issue==Issue.CALL_CHANNEL&&channel!=null?Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS:Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE,context.getPackageName());
            if(issue==Issue.CALL_CHANNEL&&channel!=null)intent.putExtra(Settings.EXTRA_CHANNEL_ID,channel);
            return intent;
        }
        return appSettings(context);
    }
    public static int title(Issue issue) {
        switch(issue) {
            case NOTIFICATIONS:return R.string.call_permission_notifications;
            case CALL_CHANNEL:return R.string.call_permission_channel;
            case MICROPHONE:return R.string.call_permission_microphone;
            case CAMERA:return R.string.call_permission_camera;
            default:return R.string.call_permission_fullscreen;
        }
    }
    public static int description(Issue issue) {
        switch(issue) {
            case NOTIFICATIONS:return R.string.call_permission_notifications_missing;
            case CALL_CHANNEL:return R.string.call_permission_channel_missing;
            case MICROPHONE:return R.string.call_permission_microphone_missing;
            case CAMERA:return R.string.call_permission_camera_missing;
            default:return R.string.call_permission_fullscreen_missing;
        }
    }
    private CallPermissions(){}
}
