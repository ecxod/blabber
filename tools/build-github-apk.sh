#!/usr/bin/env bash
set -euo pipefail
project_root="$(cd "$(dirname "$0")/.." && pwd)"
mode="${1:-git}"
output_directory="${2:-$project_root/build/github-apk/$mode}"
sdk_root="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
build_tools="$sdk_root/build-tools/36.0.0"
config_directory="${BLABBER_SIGNING_CONFIG_DIR:-${XDG_CONFIG_HOME:-$HOME/.config}/blabber}"
case "$mode" in
    git)
        preview=false; expected_package=de.xmpp.blabber; asset_name=Blabber.apk
        keystore="${BLABBER_RELEASE_KEYSTORE:-$config_directory/blabber-release.jks}"
        password_file="${BLABBER_RELEASE_PASSWORD_FILE:-$config_directory/release.pass}"
        key_alias="${BLABBER_RELEASE_KEY_ALIAS:-blabber}"
        test -r "$keystore" && test -r "$password_file"
        signing_args=(--ks "$keystore" --ks-key-alias "$key_alias" --ks-pass "file:$password_file")
        # apksigner reuses the store password when key-pass is omitted. Reusing the
        # same file twice consumes two lines rather than rereading the first one.
        if [[ -n "${BLABBER_RELEASE_KEY_PASSWORD_FILE:-}" && "$BLABBER_RELEASE_KEY_PASSWORD_FILE" != "$password_file" ]]; then
            signing_args+=(--key-pass "file:$BLABBER_RELEASE_KEY_PASSWORD_FILE")
        fi
        ;;
    crypto)
        preview=true; expected_package=de.xmpp.blabber.crypto; asset_name=Blabber-Crypto-Preview.apk
        keystore="${BLABBER_PREVIEW_KEYSTORE:-$HOME/.android/debug.keystore}"
        test -r "$keystore"
        : "${BLABBER_PREVIEW_PASSWORD:?Set the local development keystore password in BLABBER_PREVIEW_PASSWORD}"
        signing_args=(--ks "$keystore" --ks-key-alias "${BLABBER_PREVIEW_KEY_ALIAS:-androiddebugkey}" --ks-pass env:BLABBER_PREVIEW_PASSWORD --key-pass env:BLABBER_PREVIEW_PASSWORD)
        ;;
    *) echo 'Usage: tools/build-github-apk.sh git|crypto [output-directory]' >&2; exit 2 ;;
esac
mkdir -p "$output_directory"
cd "$project_root"
./gradlew -PcryptoPreview="$preview" assembleGitRelease --console=plain
apk_source="$(python3 - "$project_root" <<'JSON'
import json,sys
from pathlib import Path
root=Path(sys.argv[1])/'build/outputs/apk/git/release'
data=json.loads((root/'output-metadata.json').read_text())
print(root/data['elements'][0]['outputFile'])
JSON
)"
"$build_tools/aapt" dump badging "$apk_source" > "$output_directory/badging.txt"
python3 - "$output_directory/badging.txt" "$expected_package" <<'CHECK'
import sys
from pathlib import Path
line=Path(sys.argv[1]).read_text().splitlines()[0]
assert "name='"+sys.argv[2]+"'" in line, 'Wrong application ID for release mode'
CHECK
"$build_tools/zipalign" -f -P 16 4 "$apk_source" "$output_directory/aligned.apk"
"$build_tools/apksigner" sign "${signing_args[@]}" --out "$output_directory/$asset_name" "$output_directory/aligned.apk"
rm "$output_directory/aligned.apk"
"$build_tools/apksigner" verify --print-certs "$output_directory/$asset_name" > "$output_directory/signature.txt"
"$build_tools/zipalign" -c -P 16 4 "$output_directory/$asset_name"
python3 - "$project_root" "$output_directory" "$asset_name" <<'METADATA'
import hashlib,json,re,subprocess,sys
from pathlib import Path
repo,out,name=Path(sys.argv[1]),Path(sys.argv[2]),sys.argv[3]
apk=out/name;digest=hashlib.sha256(apk.read_bytes()).hexdigest()
line=(out/'badging.txt').read_text().splitlines()[0]
fields=dict(re.findall(r"(name|versionCode|versionName)='([^']*)'",line))
certificate=re.search(r'Signer #1 certificate SHA-256 digest: ([0-9a-f]{64})',(out/'signature.txt').read_text()).group(1)
metadata={'applicationId':fields['name'],'versionCode':int(fields['versionCode']),'versionName':fields['versionName'],
          'asset':name,'sha256':digest,'size':apk.stat().st_size,'signerSha256':certificate,
          'sourceCommit':subprocess.check_output(['git','-C',str(repo),'rev-parse','HEAD'],text=True).strip(),
          'sourceDirty':bool(subprocess.check_output(['git','-C',str(repo),'status','--porcelain'],text=True))}
(out/'APK-info.json').write_text(json.dumps(metadata,indent=2)+'\n')
(out/'SHA256SUMS').write_text(digest+'  '+name+'\n')
print(json.dumps(metadata))
METADATA
