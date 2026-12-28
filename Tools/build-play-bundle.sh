#!/usr/bin/env bash
set -euo pipefail
project_root="$(cd "$(dirname "$0")/.." && pwd)"
source_commit="$(git -C "$project_root" rev-parse HEAD)"
if [[ -n "$(git -C "$project_root" status --porcelain)" ]]; then
    echo 'Commit source changes before building release bundles.' >&2
    exit 1
fi
output_directory="${1:-$project_root/build/play-bundle}"
config_directory="${BLABBER_SIGNING_CONFIG_DIR:-${XDG_CONFIG_HOME:-$HOME/.config}/blabber}"
keystore="${BLABBER_RELEASE_KEYSTORE:-$config_directory/blabber-release.jks}"
password_file="${BLABBER_RELEASE_PASSWORD_FILE:-$config_directory/release.pass}"
key_alias="${BLABBER_RELEASE_KEY_ALIAS:-blabber}"
test -r "$keystore" && test -r "$password_file"
mkdir -p "$output_directory"
cd "$project_root"
./gradlew -PcryptoPreview=false -PplayInternalTest=true -PplayScopedStorage=true bundleGitRelease --console=plain
bundle_source="$(python3 - <<'PY'
from pathlib import Path
files=list(Path('build/outputs/bundle/gitRelease').glob('*.aab'))
assert len(files)==1
print(files[0])
PY
)"
"$JAVA_HOME/bin/jarsigner" -keystore "$keystore" -storepass:file "$password_file" -signedjar "$output_directory/Blabber-Play.aab" "$bundle_source" "$key_alias" </dev/null
"$JAVA_HOME/bin/jarsigner" -verify "$output_directory/Blabber-Play.aab" > "$output_directory/signature-verification.txt"
"$JAVA_HOME/bin/keytool" -printcert -jarfile "$output_directory/Blabber-Play.aab" > "$output_directory/certificate.txt"
python3 Tools/verify_native_page_size.py "$output_directory/Blabber-Play.aab" > "$output_directory/native-page-size.json"
python3 - "$project_root" "$output_directory" "$source_commit" <<'PY'
import hashlib,json,re,subprocess,sys,xml.etree.ElementTree as ET,zipfile
from pathlib import Path
repo,out,head=Path(sys.argv[1]),Path(sys.argv[2]),sys.argv[3]
assert subprocess.check_output(['git','rev-parse','HEAD'],text=True).strip()==head
assert not subprocess.check_output(['git','status','--porcelain'],text=True).strip()
ns='{http://schemas.android.com/apk/res/android}'
manifest=ET.parse(repo/'build/intermediates/merged_manifests/gitRelease/processGitReleaseManifest/AndroidManifest.xml').getroot()
assert manifest.get('package')=='de.xmpp.blabber'
permissions={e.get(ns+'name') for e in manifest.findall('uses-permission')}
assert not permissions.intersection({'android.permission.REQUEST_INSTALL_PACKAGES','android.permission.MANAGE_EXTERNAL_STORAGE','android.permission.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS'})
sdk=manifest.find('uses-sdk');assert sdk.get(ns+'minSdkVersion')=='24'
meta=[m for m in manifest.find('application').findall('meta-data') if m.get(ns+'name')=='de.xmpp.blabber.GITHUB_UPDATES']
assert len(meta)==1 and meta[0].get(ns+'value')=='false'
certificate=re.search(r'SHA256:\s*([0-9A-F:]+)',(out/'certificate.txt').read_text()).group(1).replace(':','').lower()
assert certificate=='2a7e7deb22c02c55ea03cca407b1928ee015eb86ddfd0f87095c104ca9623016'
p=out/'Blabber-Play.aab';digest=hashlib.sha256(p.read_bytes()).hexdigest()
with zipfile.ZipFile(p) as z:
 assert 'base/lib/arm64-v8a/libblabber_otr.so' in z.namelist()
 mapping=any('proguard.map' in name for name in z.namelist());assert mapping
report=json.loads((out/'native-page-size.json').read_text());assert report['supports16KB']
metadata=dict(applicationId=manifest.get('package'),versionCode=int(manifest.get(ns+'versionCode')),versionName=manifest.get(ns+'versionName'),asset=p.name,sha256=digest,size=p.stat().st_size,signerSha256=certificate,sourceCommit=head,sourceDirty=False,minSdk=int(sdk.get(ns+'minSdkVersion')),targetSdk=int(sdk.get(ns+'targetSdkVersion')),githubApkInstaller=False,allFilesPermission=False,batteryExemptionPermission=False,embeddedMapping=mapping,supports16KB=True)
(out/'AAB-info.json').write_text(json.dumps(metadata,indent=2)+'\n')
(out/'SHA256SUMS').write_text(digest+'  '+p.name+'\n')
print(json.dumps(metadata))
PY
