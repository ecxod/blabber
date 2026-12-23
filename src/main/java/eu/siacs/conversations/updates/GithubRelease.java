package eu.siacs.conversations.updates;

import java.io.IOException;
import java.math.BigInteger;
import java.net.URI;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Public release metadata; only assets belonging to this distribution are eligible. */
public final class GithubRelease {
    public static final long MAX_APK_BYTES = 512L * 1024 * 1024;
    private static final String REPOSITORY = "/ecxod/blabber/releases/";
    private static final Pattern VERSION = Pattern.compile("(?i)(?:^|[^0-9])v?(\\d+(?:\\.\\d+){1,3}(?:-[0-9a-z.-]+)?)(?:\\+[0-9a-z.-]+)?");
    public final String version, releaseUrl, name, downloadUrl, sha256;
    public final long size;
    public final boolean prerelease;

    private GithubRelease(String version, String releaseUrl, String name, String downloadUrl,
                          String sha256, long size, boolean prerelease) {
        this.version=version;this.releaseUrl=releaseUrl;this.name=name;this.downloadUrl=downloadUrl;
        this.sha256=sha256;this.size=size;this.prerelease=prerelease;
    }
    public boolean hasApk() { return downloadUrl != null; }
    public static boolean matchesDistribution(String name, boolean crypto) {
        if(name==null || name.length()>180 || !name.matches("[A-Za-z0-9._-]+"))return false;
        String lower=name.toLowerCase(Locale.US);
        return lower.startsWith("blabber") && lower.endsWith(".apk")
                && !lower.contains("unsigned") && !lower.contains("androidtest")
                && !lower.contains("debug") && !lower.contains("probe") && !lower.contains("play")
                && lower.contains("crypto-preview")==crypto;
    }
    public static String validateUrl(String value, boolean asset) throws IOException {
        try {
            URI uri=new URI(value).normalize();String path=uri.getPath();
            if(!"https".equalsIgnoreCase(uri.getScheme()) || !"github.com".equalsIgnoreCase(uri.getHost())
                    || (uri.getPort()!=-1 && uri.getPort()!=443) || uri.getRawUserInfo()!=null
                    || uri.getRawQuery()!=null || uri.getRawFragment()!=null || path==null
                    || !path.startsWith(REPOSITORY+(asset?"download/":"tag/")))throw new IOException("Unexpected GitHub release URL");
            for(String part:path.split("/"))if(part.equals(".") || part.equals(".."))throw new IOException("Invalid release path");
            return uri.toString();
        }catch(IOException error){throw error;}
        catch(Exception error){throw new IOException("Invalid GitHub URL",error);}
    }
    public static GithubRelease parse(JSONObject release, boolean crypto) throws IOException {
        try {
            String version=normalizeVersion(release.getString("tag_name"));
            String url=validateUrl(release.getString("html_url"),false);
            GithubRelease result=new GithubRelease(version,url,null,null,null,-1,release.optBoolean("prerelease"));
            JSONArray assets=release.optJSONArray("assets");if(assets==null)return result;
            if(assets.length()>100)throw new IOException("Too many release assets");
            for(int i=0;i<assets.length();i++) {
                JSONObject asset=assets.optJSONObject(i);if(asset==null)continue;
                String name=asset.optString("name");
                if(!matchesDistribution(name,crypto) || !"uploaded".equals(asset.optString("state","uploaded")))continue;
                long size=asset.optLong("size",-1);if(size<=0 || size>MAX_APK_BYTES)continue;
                String download=validateUrl(asset.getString("browser_download_url"),true);
                String path=new URI(download).getPath();
                if(!path.substring(path.lastIndexOf('/')+1).equals(name))throw new IOException("Release asset name mismatch");
                String digest=asset.isNull("digest")?null:asset.optString("digest",null);
                if(digest!=null && !digest.isEmpty()) {
                    if(!digest.matches("(?i)sha256:[0-9a-f]{64}"))throw new IOException("Unsupported release digest");
                    digest=digest.substring(7).toLowerCase(Locale.US);
                }else digest=null;
                GithubRelease candidate=new GithubRelease(version,url,name,download,digest,size,release.optBoolean("prerelease"));
                if(result.downloadUrl==null || name.equalsIgnoreCase(crypto?"Blabber-Crypto-Preview.apk":"Blabber.apk"))result=candidate;
            }
            return result;
        }catch(IOException error){throw error;}
        catch(Exception error){throw new IOException("Invalid GitHub release metadata",error);}
    }
    public static GithubRelease select(Object response, boolean crypto, boolean previews) throws IOException {
        if(response instanceof JSONObject) {
            JSONObject release=(JSONObject)response;
            if(release.optBoolean("draft") || (!previews && release.optBoolean("prerelease")))return null;
            return parse(release,crypto);
        }
        if(!(response instanceof JSONArray))throw new IOException("Invalid release response");
        JSONArray releases=(JSONArray)response;if(releases.length()>100)throw new IOException("Too many releases");
        GithubRelease best=null;
        for(int i=0;i<releases.length();i++) {
            JSONObject release=releases.optJSONObject(i);
            if(release==null || release.optBoolean("draft") || (!previews && release.optBoolean("prerelease")))continue;
            try {
                GithubRelease candidate=parse(release,crypto);
                if(candidate.hasApk() && (best==null || compareVersions(candidate.version,best.version)>0))best=candidate;
            }catch(IOException ignored) { /* Older non-versioned history is not an update candidate. */ }
        }
        return best;
    }
    public JSONObject store() throws JSONException {
        JSONObject release=new JSONObject().put("tag_name",version).put("html_url",releaseUrl).put("prerelease",prerelease);
        JSONArray assets=new JSONArray();
        if(hasApk())assets.put(new JSONObject().put("name",name).put("browser_download_url",downloadUrl).put("size",size)
                .put("digest",sha256==null?JSONObject.NULL:"sha256:"+sha256));
        return release.put("assets",assets);
    }
    public static String normalizeVersion(String value) {
        if(value==null || value.length()>160)throw new IllegalArgumentException("Invalid version");
        Matcher matcher=VERSION.matcher(value.trim());
        if(!matcher.find())throw new IllegalArgumentException("Invalid version");
        return matcher.group(1);
    }
    public static int compareVersions(String remote, String installed) {
        String[] a=normalizeVersion(remote).split("-",2),b=normalizeVersion(installed).split("-",2);
        String[] ac=a[0].split("\\."),bc=b[0].split("\\.");
        for(int i=0;i<Math.max(ac.length,bc.length);i++) {
            int difference=new BigInteger(i<ac.length?ac[i]:"0").compareTo(new BigInteger(i<bc.length?bc[i]:"0"));
            if(difference!=0)return Integer.signum(difference);
        }
        if(a.length!=b.length)return a.length==1?1:-1;
        if(a.length==1)return 0;
        String[] ap=a[1].split("\\."),bp=b[1].split("\\.");
        for(int i=0;i<Math.min(ap.length,bp.length);i++) {
            boolean an=ap[i].matches("[0-9]+"),bn=bp[i].matches("[0-9]+");
            int difference=an&&bn?new BigInteger(ap[i]).compareTo(new BigInteger(bp[i]))
                    :an!=bn?(an?-1:1):ap[i].compareToIgnoreCase(bp[i]);
            if(difference!=0)return Integer.signum(difference);
        }
        return Integer.compare(ap.length,bp.length);
    }
}
