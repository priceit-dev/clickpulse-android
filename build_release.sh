#!/usr/bin/env bash
set -euo pipefail
umask 077
cd "$(dirname "$0")"
: "${ANDROID_HOME:?Set Android SDK home}" "${BUNDLETOOL_JAR:?Set bundletool path}"
bt="${BUILD_TOOLS:-$ANDROID_HOME/build-tools/37.0.0}"
jar="$ANDROID_HOME/platforms/android-36/android.jar"
keydir="${KEY_DIR:?Set a private signing directory outside this checkout}"
mkdir -p "$keydir" build dist
ks="$keydir/clickpulse-upload.p12"
pw="$keydir/clickpulse-upload.pass"
alias=clickpulse-upload
if [[ ! -e "$ks" && ! -e "$pw" ]]; then
  (set -C; openssl rand -hex 32 > "$pw")
  subject="CN=ClickPulse local build"
  keytool -genkeypair -noprompt -keystore "$ks" -storetype PKCS12 -storepass:file "$pw" \
    -alias "$alias" -keyalg RSA -keysize 3072 -validity 10950 -dname "${KEY_DNAME:-$subject}"
fi
[[ -s "$ks" && -s "$pw" ]] || { echo "Incomplete upload key pair" >&2; exit 1; }
out=$(mktemp -d "$PWD/build/release.XXXXXX")
mkdir -p "$out"/{gen,classes,dex,module/manifest,module/dex}
"$bt/aapt2" compile --dir res -o "$out/res.zip"
link=(-I "$jar" --manifest AndroidManifest.xml "$out/res.zip")
"$bt/aapt2" link "${link[@]}" --java "$out/gen" -o "$out/base.apk"
"$bt/aapt2" link --proto-format "${link[@]}" -o "$out/proto.zip"
find src "$out/gen" -name '*.java' | sed 's/.*/"&"/' > "$out/sources"
javac -encoding UTF-8 -source 11 -target 11 -Xlint:-options -classpath "$jar" -d "$out/classes" @"$out/sources"
(cd "$out/classes"; jar cf "$out/classes.jar" .)
"$bt/d8" --release --min-api 31 --lib "$jar" --output "$out/dex" "$out/classes.jar"
cp "$out"/dex/*.dex "$out/module/dex/"
(cd "$out/module"; unzip -q "$out/proto.zip"; mv AndroidManifest.xml manifest/; zip -qr "$out/base.zip" .)
java -jar "$BUNDLETOOL_JAR" build-bundle --modules="$out/base.zip" --output="$out/member.aab"
jarsigner -keystore "$ks" -storepass:file "$pw" "$out/member.aab" "$alias" > "$out/sign.log"
jarsigner -J-Duser.language=en -verify "$out/member.aab" > "$out/verify.log"
grep -q 'jar verified' "$out/verify.log"
java -jar "$BUNDLETOOL_JAR" validate --bundle="$out/member.aab" > "$out/validate.log"
(cd "$out/dex"; zip -q "$out/base.apk" ./*.dex)
"$bt/zipalign" -f 4 "$out/base.apk" "$out/aligned.apk"
"$bt/apksigner" sign --ks "$ks" --ks-key-alias "$alias" --ks-pass "file:$pw" --out "$out/member.apk" "$out/aligned.apk"
"$bt/apksigner" verify "$out/member.apk"
cp "$out/member.apk" dist/ClickPulse.apk
cp "$out/member.aab" dist/ClickPulse.aab
shasum -a 256 dist/ClickPulse.{apk,aab}
