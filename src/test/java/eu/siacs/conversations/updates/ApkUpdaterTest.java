package eu.siacs.conversations.updates;
import static org.junit.Assert.*;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.Signature;
import android.os.Build;
import android.os.Bundle;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
@RunWith(RobolectricTestRunner.class)
@Config(sdk={23,25})
public class ApkUpdaterTest {
    private PackageInfo info(String name,int code,String version) {
        PackageInfo value=new PackageInfo();value.packageName=name;value.versionCode=code;value.versionName=version;
        value.applicationInfo=new ApplicationInfo();value.applicationInfo.metaData=new Bundle();
        value.applicationInfo.metaData.putBoolean("de.xmpp.blabber.GITHUB_UPDATES",true);return value;
    }
    private void rejects(ApkUpdater.Problem problem,PackageInfo candidate)throws Exception {
        try{ApkUpdater.validateMetadata(info("de.xmpp.blabber",350,"3.1.5"),candidate,"de.xmpp.blabber","3.1.18-rc.1");fail();}
        catch(ApkUpdater.Failure error){assertEquals(problem,error.problem);}
    }
    @Test public void newerMatchingGitBuildIsAnUpdate()throws Exception {
        ApkUpdater.validateMetadata(info("de.xmpp.blabber",350,"3.1.5"),info("de.xmpp.blabber",363,"3.1.18-rc.1"),"de.xmpp.blabber","3.1.18-rc.1");
    }
    @Test public void wrongPackageAndOlderCodeNeverReachInstaller()throws Exception {
        rejects(ApkUpdater.Problem.PACKAGE,info("de.xmpp.blabber.crypto",363,"3.1.18-rc.1"));
        rejects(ApkUpdater.Problem.VERSION,info("de.xmpp.blabber",350,"3.1.18-rc.1"));
    }
    @Test public void storeBuildAndWrongReleaseAreRejected()throws Exception {
        PackageInfo store=info("de.xmpp.blabber",363,"3.1.18-rc.1");store.applicationInfo.metaData.putBoolean("de.xmpp.blabber.GITHUB_UPDATES",false);
        rejects(ApkUpdater.Problem.DISTRIBUTION,store);
        rejects(ApkUpdater.Problem.RELEASE,info("de.xmpp.blabber",363,"3.1.17"));
    }
    @Test public void unsupportedAndroidIsRejectedWhenMetadataIsAvailable()throws Exception {
        if(Build.VERSION.SDK_INT<24)return;
        PackageInfo candidate=info("de.xmpp.blabber",363,"3.1.18-rc.1");candidate.applicationInfo.minSdkVersion=36;
        rejects(ApkUpdater.Problem.ANDROID,candidate);
    }
    @Test public void identityComparisonRequiresMatchingSignersOrVerifiedForwardHistory() {
        Signature a=new Signature(new byte[]{1,2}),b=new Signature(new byte[]{3,4});
        assertTrue(ApkUpdater.matchesSigners(new Signature[]{a},new Signature[]{a},null));
        assertFalse(ApkUpdater.matchesSigners(new Signature[]{a},new Signature[]{b},null));
        assertFalse(ApkUpdater.matchesSigners(null,new Signature[]{a},null));
        assertTrue(ApkUpdater.matchesSigners(new Signature[]{a},new Signature[]{b},new Signature[]{a,b}));
        assertFalse(ApkUpdater.matchesSigners(new Signature[]{a,b},new Signature[]{b},new Signature[]{a,b}));
    }
}
