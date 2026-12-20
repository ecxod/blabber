package eu.siacs.conversations.ui;

import android.app.Activity;
import android.content.Intent;
import androidx.lifecycle.Lifecycle;
import androidx.lifecycle.LifecycleOwner;

/** Present incoming calls inside the visible app independently of notification delivery. */
public final class IncomingCallUi {
    public interface RingingCheck { boolean isRinging(); }
    private String displayed;

    public boolean show(Activity activity, String account, String peer, String session,
                        RingingCheck stillRinging) {
        if (!(activity instanceof LifecycleOwner) || activity.isFinishing() || activity.isDestroyed()
                || !((LifecycleOwner) activity).getLifecycle().getCurrentState().isAtLeast(Lifecycle.State.RESUMED)
                || !stillRinging.isRinging()) return false;
        String key = account + "\n" + peer + "\n" + session;
        if (key.equals(displayed)) return false;
        Intent intent = new Intent(activity, RtpSessionActivity.class).setAction(Intent.ACTION_VIEW)
                .putExtra(RtpSessionActivity.EXTRA_ACCOUNT, account)
                .putExtra(RtpSessionActivity.EXTRA_WITH, peer)
                .putExtra(RtpSessionActivity.EXTRA_SESSION_ID, session)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        displayed = key;
        activity.startActivity(intent);
        return true;
    }
}
