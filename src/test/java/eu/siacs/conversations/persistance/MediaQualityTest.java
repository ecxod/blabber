package eu.siacs.conversations.persistance;

import static org.junit.Assert.*;
import android.app.Application;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.net.Uri;
import java.io.File;
import java.io.FileOutputStream;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import eu.siacs.conversations.entities.Account;
import eu.siacs.conversations.entities.Conversation;
import eu.siacs.conversations.entities.Message;
import eu.siacs.conversations.services.XmppConnectionService;
import eu.siacs.conversations.utils.MediaQuality;
import eu.siacs.conversations.xmpp.Jid;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=36,application=Application.class)
public class MediaQualityTest {
    @After public void resetStorage(){FileBackend.switchStorage(false);}
    @Test public void standardAndHdApplyPerSendResolutionWithoutChangingSettings() throws Exception {
        XmppConnectionService service=Robolectric.buildService(XmppConnectionService.class).get();
        FileBackend backend=new FileBackend(service);FileBackend.switchStorage(true);
        File input=new File(service.getCacheDir(),"quality-source.jpg");
        Bitmap source=Bitmap.createBitmap(3200,1600,Bitmap.Config.ARGB_8888);source.eraseColor(Color.BLUE);
        try(FileOutputStream output=new FileOutputStream(input)){source.compress(Bitmap.CompressFormat.JPEG,95,output);}source.recycle();
        Account account=new Account(Jid.of("own@example.invalid"),"");
        Conversation conversation=new Conversation("Peer",account,Jid.of("peer@example.invalid"),Conversation.MODE_SINGLE);
        for(MediaQuality quality:MediaQuality.values()){
            Message message=new Message(conversation,"",Message.ENCRYPTION_NONE);message.setType(Message.TYPE_IMAGE);
            backend.copyImageToPrivateStorage(message,Uri.fromFile(input),quality);
            BitmapFactory.Options bounds=new BitmapFactory.Options();bounds.inJustDecodeBounds=true;
            BitmapFactory.decodeFile(backend.getFile(message).getAbsolutePath(),bounds);
            assertEquals(quality.imageResolution,Math.max(bounds.outWidth,bounds.outHeight));
        }
        assertTrue(input.exists());
    }
}
