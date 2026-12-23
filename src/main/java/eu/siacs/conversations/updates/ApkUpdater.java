package eu.siacs.conversations.updates;

import android.app.DownloadManager;
import android.annotation.SuppressLint;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.ParcelFileDescriptor;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.security.MessageDigest;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.Enumeration;
import org.json.JSONObject;
import eu.siacs.conversations.BuildConfig;

/** DownloadManager handles transfers; installation uses an immutable private copy and Android's installer. */
public final class ApkUpdater {
    public enum Problem { DOWNLOAD, INVALID_APK, CHECKSUM, PACKAGE, SIGNATURE, VERSION, RELEASE, ANDROID, ABI, DISTRIBUTION }
    public static final class Failure extends IOException {
        public final Problem problem;
        public Failure(Problem problem){super(problem.name());this.problem=problem;}
    }
    public static final class Progress {
        public final int status;
        public final long downloaded,total;
        public final File ready;
        Progress(int status,long downloaded,long total,File ready){this.status=status;this.downloaded=downloaded;this.total=total;this.ready=ready;}
    }
    private final Context context;
    private final DownloadManager manager;
    private final SharedPreferences state;
    private final boolean crypto;
    public ApkUpdater(Context context) {
        this.context=context.getApplicationContext();this.manager=(DownloadManager)this.context.getSystemService(Context.DOWNLOAD_SERVICE);
        this.state=this.context.getSharedPreferences("github-apk-update",Context.MODE_PRIVATE);
        this.crypto=BuildConfig.APPLICATION_ID.endsWith(".crypto");
    }
    public long id(){return state.getLong("download",-1);}
    public GithubRelease candidate() {
        try {String json=state.getString("release",null);return json==null?null:GithubRelease.parse(new JSONObject(json),crypto);}
        catch(Exception error){return null;}
    }
    private File directory()throws IOException {
        File directory=new File(context.getCacheDir(),"app-updates");
        if(!directory.isDirectory()&&!directory.mkdirs())throw new IOException("Update storage unavailable");return directory;
    }
    private File savedFile() {
        try {
            String path=state.getString("file",null);if(path==null)return null;
            File file=new File(path).getCanonicalFile();
            return file.getParentFile().equals(directory().getCanonicalFile()) && file.getName().startsWith("blabber-update-") && file.isFile()?file:null;
        }catch(IOException error){return null;}
    }
    public void start(GithubRelease release)throws IOException {
        if(manager==null || release==null || !release.hasApk())throw new Failure(Problem.DOWNLOAD);
        cancel();
        try {
            DownloadManager.Request request=new DownloadManager.Request(Uri.parse(release.downloadUrl));
            request.setTitle("Blabber "+release.version).setMimeType("application/vnd.android.package-archive")
                    .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
                    .setAllowedOverRoaming(false)
                    .setDestinationInExternalFilesDir(context,Environment.DIRECTORY_DOWNLOADS,"updates/blabber-"+UUID.randomUUID()+".apk");
            long id=manager.enqueue(request);
            if(!state.edit().putLong("download",id).putString("release",release.store().toString()).commit()) {
                manager.remove(id);throw new IOException("Could not save update transfer");
            }
        }catch(IOException error){throw error;}
        catch(Exception error){throw new Failure(Problem.DOWNLOAD);}
    }
    public Progress progress()throws IOException {
        GithubRelease release=candidate();if(id()<0 || release==null)return new Progress(0,0,0,null);
        File file=savedFile();if(file!=null)return new Progress(DownloadManager.STATUS_SUCCESSFUL,file.length(),file.length(),file);
        if(manager==null)throw new Failure(Problem.DOWNLOAD);
        try(Cursor cursor=manager.query(new DownloadManager.Query().setFilterById(id()))) {
            if(cursor==null || !cursor.moveToFirst())throw new Failure(Problem.DOWNLOAD);
            int status=cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS));
            long bytes=cursor.getLong(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR));
            long total=cursor.getLong(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES));
            if(status==DownloadManager.STATUS_FAILED || bytes>GithubRelease.MAX_APK_BYTES || total>GithubRelease.MAX_APK_BYTES)throw new Failure(Problem.DOWNLOAD);
            return new Progress(status,Math.max(0,bytes),total,null);
        }catch(Failure error){throw error;}
        catch(Exception error){throw new Failure(Problem.DOWNLOAD);}
    }
    @SuppressLint("ApplySharedPref") // Cancellation must be durable before this UI can leave.
    public void cancel() {
        long id=id();File file=savedFile();state.edit().clear().commit();
        if(manager!=null && id>=0)try{manager.remove(id);}catch(RuntimeException ignored){}
        if(file!=null)file.delete();
    }
    /** Must run off the UI thread. The private destination prevents external-storage replacement races. */
    public File prepare(long expectedId)throws IOException {
        GithubRelease release=candidate();if(release==null || expectedId<0 || id()!=expectedId)throw new Failure(Problem.DOWNLOAD);
        File file=savedFile();boolean created=file==null;
        if(created) {
            if(progress().status!=DownloadManager.STATUS_SUCCESSFUL)throw new Failure(Problem.DOWNLOAD);
            file=File.createTempFile("blabber-update-",".apk",directory());
            try(InputStream input=new ParcelFileDescriptor.AutoCloseInputStream(manager.openDownloadedFile(expectedId));FileOutputStream output=new FileOutputStream(file)) {
                byte[] buffer=new byte[64*1024];int count;long bytes=0;
                while((count=input.read(buffer))!=-1) {
                    bytes+=count;if(bytes>GithubRelease.MAX_APK_BYTES || id()!=expectedId)throw new Failure(Problem.DOWNLOAD);
                    output.write(buffer,0,count);
                }
                output.getFD().sync();
            }catch(Exception error){file.delete();throw error instanceof IOException?(IOException)error:new Failure(Problem.DOWNLOAD);}
        }
        try {
            verify(file,release);
            if(id()!=expectedId)throw new Failure(Problem.DOWNLOAD);
            file.setReadOnly();
            if(!state.edit().putString("file",file.getAbsolutePath()).commit())throw new Failure(Problem.DOWNLOAD);
            // DownloadManager's externally stored copy is no longer needed.
            if(created)manager.remove(expectedId);
            return file;
        }catch(IOException error){if(created)file.delete();throw error;}
    }
    private void verify(File file,GithubRelease release)throws IOException {
        if(file.length()!=release.size)throw new Failure(Problem.CHECKSUM);
        try {
            if(release.sha256!=null) {
                MessageDigest digest=MessageDigest.getInstance("SHA-256");byte[] buffer=new byte[64*1024];int count;
                try(InputStream input=new FileInputStream(file)){while((count=input.read(buffer))!=-1)digest.update(buffer,0,count);}
                StringBuilder hex=new StringBuilder();for(byte value:digest.digest())hex.append(String.format(java.util.Locale.US,"%02x",value&255));
                if(!release.sha256.equals(hex.toString()))throw new Failure(Problem.CHECKSUM);
            }
            int flags=PackageManager.GET_META_DATA|(Build.VERSION.SDK_INT>=28?PackageManager.GET_SIGNING_CERTIFICATES:PackageManager.GET_SIGNATURES);
            PackageManager packages=context.getPackageManager();
            PackageInfo archive=packages.getPackageArchiveInfo(file.getAbsolutePath(),flags);
            PackageInfo installed=packages.getPackageInfo(context.getPackageName(),flags);
            validateMetadata(installed,archive,context.getPackageName(),release.version);
            Signature[] oldSigners=signers(installed),newSigners=signers(archive),history=null;
            if(Build.VERSION.SDK_INT>=28 && archive.signingInfo!=null && !archive.signingInfo.hasMultipleSigners())history=archive.signingInfo.getSigningCertificateHistory();
            if(!matchesSigners(oldSigners,newSigners,history))throw new Failure(Problem.SIGNATURE);
            checkAbi(file);
        }catch(Failure error){throw error;}
        catch(Exception error){throw new Failure(Problem.INVALID_APK);}
    }
    public static void validateMetadata(PackageInfo installed,PackageInfo archive,String expectedPackage,String version)throws Failure {
        if(archive==null || archive.applicationInfo==null)throw new Failure(Problem.INVALID_APK);
        if(!expectedPackage.equals(archive.packageName))throw new Failure(Problem.PACKAGE);
        if(code(archive)<=code(installed))throw new Failure(Problem.VERSION);
        if(Build.VERSION.SDK_INT>=24 && archive.applicationInfo.minSdkVersion>Build.VERSION.SDK_INT)throw new Failure(Problem.ANDROID);
        if(archive.applicationInfo.metaData==null || !archive.applicationInfo.metaData.getBoolean("de.xmpp.blabber.GITHUB_UPDATES",false))throw new Failure(Problem.DISTRIBUTION);
        try {if(GithubRelease.compareVersions(archive.versionName,version)!=0)throw new Failure(Problem.RELEASE);}
        catch(IllegalArgumentException error){throw new Failure(Problem.RELEASE);}
    }
    private static long code(PackageInfo info){return Build.VERSION.SDK_INT>=28?info.getLongVersionCode():info.versionCode;}
    private static Signature[] signers(PackageInfo info) {
        if(Build.VERSION.SDK_INT>=28)return info.signingInfo==null?null:info.signingInfo.getApkContentsSigners();
        return info.signatures;
    }
    public static boolean matchesSigners(Signature[] installed,Signature[] update,Signature[] history) {
        if(installed==null || update==null || installed.length==0 || update.length==0)return false;
        if(installed.length==update.length && new HashSet<>(Arrays.asList(installed)).equals(new HashSet<>(Arrays.asList(update))))return true;
        // Forward rotation is accepted only from Android's verified single-signer history.
        if(installed.length==1 && update.length==1 && history!=null)for(Signature signer:history)if(installed[0].equals(signer))return true;
        return false;
    }
    private static void checkAbi(File file)throws IOException {
        Set<String> abis=new HashSet<>();
        try(ZipFile zip=new ZipFile(file)) {
            Enumeration<? extends ZipEntry> entries=zip.entries();
            while(entries.hasMoreElements()) {
                String name=entries.nextElement().getName();String[] parts=name.split("/");
                if(parts.length==3 && parts[0].equals("lib") && parts[2].endsWith(".so"))abis.add(parts[1]);
            }
        }
        if(abis.isEmpty())return;
        for(String abi:Build.SUPPORTED_ABIS)if(abis.contains(abi))return;
        throw new Failure(Problem.ABI);
    }
}
