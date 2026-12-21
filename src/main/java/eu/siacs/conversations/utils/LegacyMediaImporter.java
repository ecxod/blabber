package eu.siacs.conversations.utils;

import android.content.ContentResolver;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import eu.siacs.conversations.persistance.FileBackend;

/** Copies only the previous app's media folders; source documents are never changed. */
public final class LegacyMediaImporter {
    private static final Set<String> MEDIA_FOLDERS = new HashSet<>(Arrays.asList(
            FileBackend.APP_DIRECTORY + " Images", FileBackend.APP_DIRECTORY + " Videos",
            FileBackend.APP_DIRECTORY + " Audios", FileBackend.APP_DIRECTORY + " Files"));
    private final ContentResolver resolver;
    private final Uri tree;
    private final File destination;
    private final AtomicBoolean cancelled;
    private final Set<String> visited = new HashSet<>();
    private int copied;

    public LegacyMediaImporter(ContentResolver resolver, Uri tree, File destination, AtomicBoolean cancelled) {
        this.resolver = resolver;
        this.tree = tree;
        this.destination = destination;
        this.cancelled = cancelled;
    }

    public int copy() throws IOException {
        if (!DocumentsContract.isTreeUri(tree)) throw new IOException("A media folder must be selected");
        List<Document> roots = children(DocumentsContract.getTreeDocumentId(tree));
        if (!hasMediaFolders(roots)) {
            Document media = null;
            for (Document document : roots) if (document.directory && "Media".equals(document.name)) media = document;
            if (media != null) roots = children(media.id);
        }
        if (!hasMediaFolders(roots)) throw new IOException("The selected folder does not contain previous Blabber media");
        for (Document document : roots) {
            if (document.directory && MEDIA_FOLDERS.contains(document.name)) copyDirectory(document, child(destination, document.name), 0);
        }
        return copied;
    }

    private boolean hasMediaFolders(List<Document> documents) {
        for (Document document : documents) if (document.directory && MEDIA_FOLDERS.contains(document.name)) return true;
        return false;
    }

    private void copyDirectory(Document directory, File target, int depth) throws IOException {
        checkCancelled();
        if (depth > 32 || !visited.add(directory.id)) throw new IOException("Invalid directory structure");
        if (!target.isDirectory() && !target.mkdirs()) throw new IOException("Cannot create media directory");
        for (Document document : children(directory.id)) {
            checkCancelled();
            File output = child(target, document.name);
            if (document.directory) copyDirectory(document, output, depth + 1);
            else copyDocument(document, output);
        }
    }

    static File child(File directory, String name) throws IOException {
        if (name == null || name.isEmpty() || name.equals(".") || name.equals("..") || name.contains("/") || name.contains("\\")) throw new IOException("Invalid document name");
        File result = new File(directory, name);
        if (!result.getCanonicalFile().getParentFile().equals(directory.getCanonicalFile())) throw new IOException("Invalid document path");
        return result;
    }

    private void copyDocument(Document document, File target) throws IOException {
        checkCancelled();
        File temporary = File.createTempFile("legacy-", ".part", target.getParentFile());
        try {
            MessageDigest sourceDigest = sha256();
            long bytes = 0;
            Uri uri = DocumentsContract.buildDocumentUriUsingTree(tree, document.id);
            try (InputStream input = resolver.openInputStream(uri); FileOutputStream output = new FileOutputStream(temporary)) {
                if (input == null) throw new IOException("Cannot open source document");
                byte[] buffer = new byte[65536];
                int count;
                while ((count = input.read(buffer)) != -1) {
                    checkCancelled();
                    output.write(buffer, 0, count);
                    sourceDigest.update(buffer, 0, count);
                    bytes += count;
                }
                output.getFD().sync();
            }
            if (document.size >= 0 && bytes != document.size) throw new IOException("Incomplete media document");
            byte[] expected = sourceDigest.digest();
            if (target.exists()) {
                if (!target.isFile() || target.length() != bytes || !Arrays.equals(expected, digest(target))) throw new IOException("An existing media file differs; it was not overwritten");
            } else {
                if (!Arrays.equals(expected, digest(temporary))) throw new IOException("Media verification failed");
                checkCancelled();
                if (!temporary.renameTo(target)) throw new IOException("Cannot finish media import");
            }
            copied++;
        } finally {
            if (temporary.exists()) temporary.delete();
        }
    }

    private byte[] digest(File file) throws IOException {
        MessageDigest digest = sha256();
        try (InputStream input = new FileInputStream(file)) {
            byte[] buffer = new byte[65536];
            int count;
            while ((count = input.read(buffer)) != -1) { checkCancelled(); digest.update(buffer, 0, count); }
        }
        return digest.digest();
    }

    private static MessageDigest sha256() {
        try { return MessageDigest.getInstance("SHA-256"); }
        catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }

    private void checkCancelled() throws IOException {
        if (cancelled.get()) throw new IOException("Media import cancelled");
    }

    private List<Document> children(String id) throws IOException {
        List<Document> result = new ArrayList<>();
        String[] columns = {DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE, DocumentsContract.Document.COLUMN_SIZE};
        Uri uri = DocumentsContract.buildChildDocumentsUriUsingTree(tree, id);
        try (Cursor cursor = resolver.query(uri, columns, null, null, null)) {
            if (cursor == null) throw new IOException("Cannot read selected folder");
            while (cursor.moveToNext()) result.add(new Document(cursor.getString(0), cursor.getString(1),
                    DocumentsContract.Document.MIME_TYPE_DIR.equals(cursor.getString(2)), cursor.isNull(3) ? -1 : cursor.getLong(3)));
        } catch (RuntimeException e) { throw new IOException("Cannot read selected folder", e); }
        return result;
    }

    private static final class Document {
        final String id, name;
        final boolean directory;
        final long size;
        Document(String id, String name, boolean directory, long size) { this.id=id; this.name=name; this.directory=directory; this.size=size; }
    }
}
