package eu.siacs.conversations.ui;

import static org.junit.Assert.*;
import android.content.Intent;
import android.content.IntentFilter;
import android.net.Uri;
import android.os.PatternMatcher;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import javax.xml.parsers.DocumentBuilderFactory;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

/** Exercise the real manifest's backup filters with Android's path matcher. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk={23,36})
public class BackupIntentFilterTest {
    private static final String ANDROID="http://schemas.android.com/apk/res/android";
    private static List<IntentFilter> filters() throws Exception {
        DocumentBuilderFactory factory=DocumentBuilderFactory.newInstance();factory.setNamespaceAware(true);
        NodeList activities=factory.newDocumentBuilder().parse(new File("src/main/AndroidManifest.xml")).getElementsByTagName("activity");
        List<IntentFilter> result=new ArrayList<>();
        for(int i=0;i<activities.getLength();i++) {
            Element activity=(Element)activities.item(i);
            if(!".ui.ImportBackupActivity".equals(activity.getAttributeNS(ANDROID,"name")))continue;
            NodeList entries=activity.getElementsByTagName("intent-filter");
            for(int j=0;j<entries.getLength();j++) {
                Element entry=(Element)entries.item(j);IntentFilter filter=new IntentFilter();
                NodeList children=entry.getChildNodes();
                for(int k=0;k<children.getLength();k++) {
                    if(!(children.item(k) instanceof Element))continue;
                    Element child=(Element)children.item(k);
                    if(child.getTagName().equals("action"))filter.addAction(child.getAttributeNS(ANDROID,"name"));
                    if(child.getTagName().equals("category"))filter.addCategory(child.getAttributeNS(ANDROID,"name"));
                    if(child.getTagName().equals("data")) {
                        if(child.hasAttributeNS(ANDROID,"scheme"))filter.addDataScheme(child.getAttributeNS(ANDROID,"scheme"));
                        if(child.hasAttributeNS(ANDROID,"host"))filter.addDataAuthority(child.getAttributeNS(ANDROID,"host"),null);
                        if(child.hasAttributeNS(ANDROID,"mimeType"))filter.addDataType(child.getAttributeNS(ANDROID,"mimeType"));
                        if(child.hasAttributeNS(ANDROID,"pathPattern")) {
                            // AAPT decodes the manifest's escaped backslashes before Android matches it.
                            String pattern=child.getAttributeNS(ANDROID,"pathPattern").replace("\\\\", "\\");
                            filter.addDataPath(pattern,PatternMatcher.PATTERN_SIMPLE_GLOB);
                        }
                    }
                }
                result.add(filter);
            }
        }
        assertFalse(result.isEmpty());return result;
    }
    private static boolean accepts(String uri,String type) throws Exception {
        Uri data=Uri.parse(uri);
        for(IntentFilter filter:filters())if(filter.hasAction(Intent.ACTION_VIEW)
                && filter.hasCategory(Intent.CATEGORY_DEFAULT)
                && filter.matchData(type,data.getScheme(),data)>=0)return true;
        return false;
    }
    @Test public void allBackupPatternsStartAtAbsolutePath() throws Exception {
        int patterns=0;
        for(IntentFilter filter:filters())for(int i=0;i<filter.countDataPaths();i++) {
            assertTrue(filter.getDataPath(i).getPath().startsWith("/"));patterns++;
        }
        assertTrue(patterns>0);
    }
    @Test public void contentAndFileNamesWithDotsRemainOpenable() throws Exception {
        for(String base:new String[]{"content://provider/Download/","file:///storage/emulated/0/Download/"}) {
            assertTrue(base,accepts(base+"backup.ceb","application/octet-stream"));
            assertTrue(base,accepts(base+"profile.name.2026.12.23.ceb","application/octet-stream"));
            assertFalse(accepts(base+"photo.jpg","image/jpeg"));
            assertFalse(accepts(base+"backup.ceb.txt","text/plain"));
        }
    }
    @Test public void browsableTypedContentAndFileUrisReachImporter() throws Exception {
        for(String uri:new String[]{"content://provider/document/1234","file:///storage/emulated/0/Download/backup.ceb"}) {
            boolean match=false;Uri data=Uri.parse(uri);
            for(IntentFilter filter:filters())if(filter.hasCategory(Intent.CATEGORY_BROWSABLE)
                    && filter.hasCategory(Intent.CATEGORY_DEFAULT)
                    && filter.matchData("application/vnd.conversations.backup",data.getScheme(),data)>=0)match=true;
            assertTrue(uri,match);
        }
    }
    @Test public void typedProviderUrisNeedNoFilenameSuffix() throws Exception {
        assertTrue(accepts("content://provider/document/1234","application/vnd.conversations.backup"));
        assertFalse(accepts("https://example.invalid/backup.ceb","application/octet-stream"));
    }
}
