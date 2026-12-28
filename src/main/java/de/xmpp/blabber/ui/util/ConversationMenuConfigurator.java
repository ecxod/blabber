/*
 * Copyright (c) 2018, Daniel Gultsch All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without modification,
 * are permitted provided that the following conditions are met:
 *
 * 1. Redistributions of source code must retain the above copyright notice, this
 * list of conditions and the following disclaimer.
 *
 * 2. Redistributions in binary form must reproduce the above copyright notice,
 * this list of conditions and the following disclaimer in the documentation and/or
 * other materials provided with the distribution.
 *
 * 3. Neither the name of the copyright holder nor the names of its contributors
 * may be used to endorse or promote products derived from this software without
 * specific prior written permission.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS" AND
 * ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE IMPLIED
 * WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE
 * DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT HOLDER OR CONTRIBUTORS BE LIABLE FOR
 * ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL DAMAGES
 * (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES;
 * LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND ON
 * ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT
 * (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS
 * SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 */

package de.xmpp.blabber.ui.util;

import android.content.Context;
import android.content.pm.PackageManager;
import android.view.Menu;
import android.view.MenuItem;

import androidx.annotation.NonNull;

import de.xmpp.blabber.Config;
import de.xmpp.blabber.R;
import de.xmpp.blabber.crypto.OmemoSetting;
import de.xmpp.blabber.entities.Conversation;
import de.xmpp.blabber.entities.Conversational;
import de.xmpp.blabber.entities.Message;
import de.xmpp.blabber.ui.XmppActivity;

public class ConversationMenuConfigurator {

    private static boolean microphoneAvailable = false;

    public static void reloadFeatures(Context context) {
        microphoneAvailable = context.getPackageManager().hasSystemFeature(PackageManager.FEATURE_MICROPHONE);
    }

    public static void configureQuickShareAttachmentMenu(@NonNull Conversation conversation, Menu menu, boolean hideVoice) {
        final boolean visible = SendButtonTool.AttachmentsVisible(conversation);
        if (!visible) {
            return;
        }
        if (hideVoice) {
            microphoneAvailable = false;
        }
        final MenuItem voice = menu.findItem(R.id.attach_record_voice);
        if (voice != null) voice.setVisible(microphoneAvailable);
    }

    public static void configureAttachmentMenu(@NonNull Conversation conversation, Menu menu, Boolean Quick_share_attachment_choice, boolean hasAttachments) {
        if (menu == null) {
            return;
        }
        final MenuItem menuAttach = menu.findItem(R.id.action_attach_file);
        // A shared Activity menu is cleared while the tablet's chat fragment is detached.
        if (menuAttach == null) return;
        boolean isPM = false;
        try {
            isPM = conversation.getMode() == Conversation.MODE_MULTI && conversation.getNextCounterpart() != null;
        } catch (Exception e) {
            e.printStackTrace();
        }
        if (Quick_share_attachment_choice && !hasAttachments && !isPM) {
            menuAttach.setVisible(false);
            return;
        }
        final boolean visible;
        if (conversation.getMode() == Conversation.MODE_MULTI) {
            visible = conversation.getAccount().httpUploadAvailable() && conversation.getMucOptions().participating()
                    || conversation.getAccount().httpUploadAvailable() && isPM;
        } else {
            visible = true;
        }
        menuAttach.setVisible(visible && conversation.getNextEncryption() != Message.ENCRYPTION_OX && conversation.getNextEncryption() != Message.ENCRYPTION_OTR);
        if (!visible) {
            return;
        }
        final MenuItem voice = menu.findItem(R.id.attach_record_voice);
        if (voice != null) voice.setVisible(microphoneAvailable);
    }

    public static void configureEncryptionMenu(@NonNull Conversation conversation, Menu menu, final XmppActivity activity) {
        final MenuItem menuSecure = menu.findItem(R.id.action_security);
        final boolean participating = conversation.getMode() == Conversational.MODE_SINGLE || conversation.getMucOptions().participating();
        if (!participating) {
            menuSecure.setVisible(false);
            return;
        }
        final MenuItem none = menu.findItem(R.id.encryption_choice_none);
        final MenuItem pgp = menu.findItem(R.id.encryption_choice_pgp);
        final MenuItem ox = menu.findItem(R.id.encryption_choice_ox);
        final MenuItem otr = menu.findItem(R.id.encryption_choice_otr);
        final MenuItem axolotl = menu.findItem(R.id.encryption_choice_axolotl);

        final int next = conversation.getNextEncryption();

        boolean visible;
        if (OmemoSetting.isAlways() || OmemoSetting.isNever()) {
            visible = false;
        } else if (conversation.getMode() == Conversation.MODE_MULTI) {
            if (next == Message.ENCRYPTION_NONE && !conversation.isPrivateAndNonAnonymous() && !conversation.getBooleanAttribute(Conversation.ATTRIBUTE_FORMERLY_PRIVATE_NON_ANONYMOUS, false)) {
                visible = false;
            } else {
                visible = (Config.supportOpenPgp() || Config.supportOmemo()) && Config.multipleEncryptionChoices();
            }
        } else {
            visible = Config.multipleEncryptionChoices();
        }

        menuSecure.setVisible(visible);

        if (!visible) {
            return;
        }

        if (conversation.getNextEncryption() != Message.ENCRYPTION_NONE) {
            menuSecure.setIcon(R.drawable.ic_lock_white_24dp);
        }

        pgp.setVisible(Config.supportOpenPgp());
        ox.setVisible(Config.supportOpenPgp() && conversation.getMode() == Conversational.MODE_SINGLE);
        otr.setVisible(conversation.getMode() == Conversational.MODE_SINGLE && !conversation.getContact().isSelf() && de.xmpp.blabber.crypto.otr.NativeOtr.available());
        none.setVisible(Config.supportUnencrypted() || conversation.getMode() == Conversation.MODE_MULTI);
        axolotl.setVisible(Config.supportOmemo());
        switch (conversation.getNextEncryption()) {
            case Message.ENCRYPTION_OTR:
                de.xmpp.blabber.crypto.otr.OtrService.Status status = activity.xmppConnectionService.getOtrService().snapshot(conversation);
                menuSecure.setTitle(status.verified ? R.string.otr_verified : status.secure ? R.string.otr_compare : R.string.otr_connecting);
                menuSecure.setIcon(status.secure ? R.drawable.ic_lock_white_24dp : R.drawable.ic_lock_open_white_24dp);
                otr.setChecked(true);
                break;
            case Message.ENCRYPTION_OX:
                menuSecure.setTitle(R.string.encryption_choice_ox);
                ox.setChecked(true);
                break;
            case Message.ENCRYPTION_PGP:
				menuSecure.setTitle(R.string.encrypted_with_openpgp);
                pgp.setChecked(true);
                break;
            case Message.ENCRYPTION_AXOLOTL:
				menuSecure.setTitle(R.string.encrypted_with_omemo);
                axolotl.setChecked(true);
                break;
            default:
				menuSecure.setTitle(R.string.not_encrypted);
                none.setChecked(true);
                break;
        }
    }
}
