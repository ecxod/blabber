package eu.siacs.conversations.utils;

import static org.junit.Assert.*;

import android.app.Application;
import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.pm.ProviderInfo;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.DocumentsContract;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.nio.file.Files;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowContentResolver;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 36, application = Application.class)
public class LegacyMediaImporterTest {
    @Rule public TemporaryFolder files = new TemporaryFolder();
    private Application app;
    private FixtureProvider provider;
    private File destination;
    private final Uri tree = DocumentsContract.buildTreeDocumentUri("legacy.test", "root");

    @Before public void setup() throws Exception {
        app = RuntimeEnvironment.getApplication();
        destination = files.newFolder("destination");
        provider = new FixtureProvider();
        ProviderInfo info = new ProviderInfo(); info.authority = "legacy.test";
        provider.attachInfo(app, info);
        ShadowContentResolver.registerProviderInternal("legacy.test", provider);
        provider.directory("root", null, "Media");
        provider.directory("audio", "root", "blabber.im Audios");
        provider.directory("sent", "audio", "Sent");
    }

    private File source(String id, String parent, String name, byte[] bytes) throws Exception {
        File file = files.newFile(id);
        Files.write(file.toPath(), bytes);
        provider.file(id, parent, name, file, bytes.length);
        return file;
    }

    private int copy(AtomicBoolean cancel) throws IOException {
        return new LegacyMediaImporter(app.getContentResolver(), tree, destination, cancel).copy();
    }

    @Test public void copiesNestedMediaAndCanBeRepeatedWithoutChangingTheOriginal() throws Exception {
        byte[] bytes = {1, 4, 9, 16};
        File original = source("voice", "sent", "voice.m4a", bytes);
        provider.directory("unrelated", "root", "Other files");
        source("private", "unrelated", "ignored.txt", new byte[]{8});
        assertEquals(1, copy(new AtomicBoolean()));
        File imported = new File(destination, "blabber.im Audios/Sent/voice.m4a");
        assertArrayEquals(bytes, Files.readAllBytes(imported.toPath()));
        assertEquals(1, copy(new AtomicBoolean()));
        assertArrayEquals(bytes, Files.readAllBytes(original.toPath()));
        assertFalse(new File(destination, "Other files").exists());
        assertEquals(2, provider.reads);
        assertEquals(0, provider.writes);
        assertEquals(0, provider.deletes);
    }

    @Test public void acceptsTheOldAppFolderAsWellAsItsMediaChild() throws Exception {
        provider.directory("root", null, "blabber.im");
        provider.directory("media", "root", "Media");
        provider.directory("audio", "media", "blabber.im Audios");
        source("voice", "audio", "recording.opus", new byte[]{3});
        assertEquals(1, copy(new AtomicBoolean()));
        assertTrue(new File(destination, "blabber.im Audios/recording.opus").isFile());
    }

    @Test public void refusesToOverwriteADifferentExistingFile() throws Exception {
        File original = source("voice", "audio", "voice.m4a", new byte[]{1, 2});
        File directory = new File(destination, "blabber.im Audios"); assertTrue(directory.mkdirs());
        File existing = new File(directory, "voice.m4a"); Files.write(existing.toPath(), new byte[]{8, 9});
        assertThrows(IOException.class, () -> copy(new AtomicBoolean()));
        assertArrayEquals(new byte[]{8, 9}, Files.readAllBytes(existing.toPath()));
        assertArrayEquals(new byte[]{1, 2}, Files.readAllBytes(original.toPath()));
        assertEquals(1, directory.listFiles(File::isFile).length);
    }

    @Test public void rejectsTruncatedDocumentsAndRemovesItsIncompleteCopy() throws Exception {
        source("voice", "audio", "voice.m4a", new byte[]{1, 2});
        provider.nodes.get("voice").size = 10;
        assertThrows(IOException.class, () -> copy(new AtomicBoolean()));
        assertEquals(0, new File(destination, "blabber.im Audios").listFiles(File::isFile).length);
    }

    @Test public void rejectsPathTraversalBeforeOpeningAFile() throws Exception {
        source("voice", "audio", "../escaped.m4a", new byte[]{1});
        assertThrows(IOException.class, () -> copy(new AtomicBoolean()));
        assertEquals(0, provider.reads);
        assertFalse(new File(destination, "escaped.m4a").exists());
    }

    @Test public void cancellationLeavesSourcesIntactAndCreatesNoMedia() throws Exception {
        File original = source("voice", "audio", "voice.m4a", new byte[]{1});
        assertThrows(IOException.class, () -> copy(new AtomicBoolean(true)));
        assertTrue(original.isFile());
        assertEquals(0, destination.list().length);
        assertEquals(0, provider.reads);
    }

    @Test public void unrelatedTreesAreRejected() {
        provider.nodes.clear(); provider.directory("root", null, "Documents");
        assertThrows(IOException.class, () -> copy(new AtomicBoolean()));
        assertEquals(0, destination.list().length);
    }

    public static class FixtureProvider extends ContentProvider {
        final Map<String, Node> nodes = new LinkedHashMap<>();
        int reads, writes, deletes;
        void directory(String id, String parent, String name) { nodes.put(id, new Node(id, parent, name, null, 0)); }
        void file(String id, String parent, String name, File file, long size) { nodes.put(id, new Node(id, parent, name, file, size)); }
        @Override public boolean onCreate() { return true; }
        @Override public Cursor query(Uri uri, String[] projection, String selection, String[] args, String order) {
            MatrixCursor cursor = new MatrixCursor(projection);
            String parent = DocumentsContract.getDocumentId(uri);
            for (Node node : nodes.values()) if (parent.equals(node.parent)) cursor.addRow(new Object[]{
                    node.id, node.name, node.file == null ? DocumentsContract.Document.MIME_TYPE_DIR : "audio/mp4", node.size});
            return cursor;
        }
        @Override public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
            if (!"r".equals(mode)) { writes++; throw new FileNotFoundException("Read only fixture"); }
            reads++;
            return ParcelFileDescriptor.open(nodes.get(DocumentsContract.getDocumentId(uri)).file, ParcelFileDescriptor.MODE_READ_ONLY);
        }
        @Override public String getType(Uri uri) { return "audio/mp4"; }
        @Override public Uri insert(Uri uri, ContentValues values) { writes++; throw new UnsupportedOperationException(); }
        @Override public int update(Uri uri, ContentValues values, String where, String[] args) { writes++; throw new UnsupportedOperationException(); }
        @Override public int delete(Uri uri, String where, String[] args) { deletes++; throw new UnsupportedOperationException(); }
    }
    private static class Node {
        final String id, parent, name; final File file; long size;
        Node(String id, String parent, String name, File file, long size) { this.id=id; this.parent=parent; this.name=name; this.file=file; this.size=size; }
    }
}
