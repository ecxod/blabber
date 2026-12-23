package de.xmpp.blabber.utils;

import android.app.Activity;
import android.content.Intent;

import de.xmpp.blabber.Config;
import de.xmpp.blabber.entities.Account;
import de.xmpp.blabber.services.XmppConnectionService;
import de.xmpp.blabber.ui.ConversationsActivity;
import de.xmpp.blabber.ui.EditAccountActivity;
import de.xmpp.blabber.ui.MagicCreateActivity;
import de.xmpp.blabber.ui.ManageAccountActivity;
import de.xmpp.blabber.ui.StartConversationActivity;
import de.xmpp.blabber.ui.WelcomeActivity;
import de.xmpp.blabber.xmpp.Jid;

public class SignupUtils {

    public static boolean isSupportTokenRegistry() {
        return true;
    }

    public static Intent getTokenRegistrationIntent(final Activity activity, Jid jid, String preAuth) {
        return getTokenRegistrationIntent(activity, jid, preAuth, false);
    }

    public static Intent getTokenRegistrationIntent(final Activity activity, Jid jid, String preAuth, boolean register) {
        final Intent intent = new Intent(activity, MagicCreateActivity.class);
        if (jid.isDomainJid()) {
            intent.putExtra(MagicCreateActivity.EXTRA_DOMAIN, jid.getDomain().toEscapedString());
        } else {
            intent.putExtra(MagicCreateActivity.EXTRA_DOMAIN, jid.getDomain().toEscapedString());
            intent.putExtra(MagicCreateActivity.EXTRA_USERNAME, jid.getEscapedLocal());
        }
        intent.putExtra(MagicCreateActivity.EXTRA_REGISTER, register);
        intent.putExtra(MagicCreateActivity.EXTRA_PRE_AUTH, preAuth);
        return intent;
    }

    public static Intent getSignUpIntent(Activity activity, boolean ignored) {
        return getSignUpIntent(activity);
    }

    public static Intent getSignUpIntent(final Activity activity) {
        final Intent intent = new Intent(activity, WelcomeActivity.class);
        return intent;
    }

    public static Intent getRedirectionIntent(final ConversationsActivity activity) {
        final XmppConnectionService service = activity.xmppConnectionService;
        Account pendingAccount = AccountUtils.getPendingAccount(service);
        Intent intent;
        if (pendingAccount != null) {
            intent = new Intent(activity, EditAccountActivity.class);
            intent.putExtra("jid", pendingAccount.getJid().asBareJid().toString());
        } else {
            if (service.getAccounts().size() == 0) {
                if (Config.X509_VERIFICATION) {
                    intent = new Intent(activity, ManageAccountActivity.class);
                } else if (Config.MAGIC_CREATE_DOMAIN != null) {
                    intent = getSignUpIntent(activity);
                } else {
                    intent = new Intent(activity, EditAccountActivity.class);
                }
            } else {
                intent = new Intent(activity, StartConversationActivity.class);
            }
        }
        intent.putExtra("init", true);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        return intent;
    }
}