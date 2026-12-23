package eu.siacs.conversations.updates;
import static org.junit.Assert.*;
import java.io.IOException;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
@RunWith(RobolectricTestRunner.class)
@Config(sdk={23,36})
public class GithubReleaseTest {
    private JSONObject release(String version,String name,boolean preview)throws Exception {
        return new JSONObject().put("tag_name","v"+version).put("html_url","https://github.com/ecxod/blabber/releases/tag/v"+version)
                .put("prerelease",preview).put("assets",new JSONArray().put(new JSONObject().put("name",name).put("size",5000)
                .put("browser_download_url","https://github.com/ecxod/blabber/releases/download/v"+version+"/"+name)
                .put("digest","sha256:"+"aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa")));
    }
    @Test public void stableAndCryptoAssetsStaySeparate()throws Exception {
        JSONObject stable=release("3.1.18","Blabber.apk",false),crypto=release("3.1.19-crypto-preview.1","Blabber-Crypto-Preview.apk",true);
        JSONArray data=new JSONArray().put(crypto).put(stable);
        assertEquals("3.1.18",GithubRelease.select(data,false,true).version);
        assertEquals("3.1.19-crypto-preview.1",GithubRelease.select(data,true,true).version);
        assertEquals("3.1.18",GithubRelease.select(data,false,false).version);
        assertNull(GithubRelease.select(crypto,true,false));
    }
    @Test public void noInstallIsOfferedForBundlesOrUnsignedTests()throws Exception {
        assertNull(GithubRelease.select(new JSONArray().put(release("9.0.0","Blabber.aab",true)),false,true));
        for(String name:new String[]{"Blabber-debug.apk","Blabber-unsigned.apk","Blabber-androidTest.apk","Blabber-playstore.apk"})
            assertFalse(GithubRelease.matchesDistribution(name,false));
    }
    @Test public void releaseOrderingUsesVersionsAndSkipsDrafts()throws Exception {
        JSONArray data=new JSONArray().put(release("3.9.9","Blabber.apk",true)).put(release("3.10.0","Blabber.apk",true))
                .put(release("10.0.0","Blabber.apk",false).put("draft",true));
        assertEquals("3.10.0",GithubRelease.select(data,false,true).version);
    }
    @Test public void previewVersionThenStableAndLegacyNumbersCompareCorrectly() {
        assertTrue(GithubRelease.compareVersions("3.1.18","3.1.18-rc.1")>0);
        assertTrue(GithubRelease.compareVersions("3.1.18-crypto-preview.10","3.1.18-crypto-preview.2")>0);
        assertTrue(GithubRelease.compareVersions("internal-test-3.1.16-20261222","3.1.5")>0);
        assertTrue(GithubRelease.compareVersions("3.1.5.1","3.1.5")>0);
        assertEquals(0,GithubRelease.compareVersions("v3.1.18+buildA","3.1.18+buildB"));
    }
    @Test public void assetsAreLocaleIndependentAndRestorable()throws Exception {
        Locale previous=Locale.getDefault();
        try {
            Locale.setDefault(new Locale("tr","TR"));
            assertTrue(GithubRelease.matchesDistribution("Blabber-Crypto-Preview.apk",true));
            GithubRelease value=GithubRelease.parse(release("3.1.18","Blabber.apk",false),false);
            GithubRelease restored=GithubRelease.parse(value.store(),false);
            assertEquals(value.downloadUrl,restored.downloadUrl);assertEquals(value.sha256,restored.sha256);
        }finally{Locale.setDefault(previous);}
    }
    @Test public void unexpectedOriginsAndPathsAreRejected()throws Exception {
        for(String url:new String[]{"http://github.com/ecxod/blabber/releases/download/v1/Blabber.apk",
                "https://github.com/other/blabber/releases/download/v1/Blabber.apk",
                "https://github.com.evil.example/ecxod/blabber/releases/download/v1/Blabber.apk",
                "https://user@github.com/ecxod/blabber/releases/download/v1/Blabber.apk",
                "https://github.com/ecxod/blabber/releases/download/..%2fother/Blabber.apk"}) {
            try{GithubRelease.validateUrl(url,true);fail(url);}catch(IOException expected){}
        }
        JSONObject value=release("3.1.18","Blabber.apk",false);
        value.getJSONArray("assets").getJSONObject(0).put("digest","sha256:invalid");
        try{GithubRelease.parse(value,false);fail();}catch(IOException expected){}
    }
}
