#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
: "${ANDROID_SDK_ROOT:?Set ANDROID_SDK_ROOT to an installed Android SDK}"
BT="${BUILD_TOOLS:-$ANDROID_SDK_ROOT/build-tools/35.0.0}"
AJ="${ANDROID_JAR:-$ANDROID_SDK_ROOT/platforms/android-35/android.jar}"
B="$PWD/build"; T="$B/test"; A="$B/assets"; TA="$T/assets"
mkdir -p "$B/classes" "$B/dex" "$T/classes" "$T/dex" "$A" "$TA" dist
# Local developer builds use a freshly generated test key; the published signing key is not included.
# Generated keys remain in ignored build/ and are excluded from source distributions.
if [ ! -f "$B/test-signing.p12" ]; then
  keytool -genkeypair -alias candidate -keyalg RSA -keysize 2048 -validity 3650 -dname 'CN=Zapper TV candidate test' -storetype PKCS12 -storepass candidate-only -keypass candidate-only -keystore "$B/test-signing.p12"
fi
ffmpeg -hide_banner -loglevel error -y -f lavfi -i 'testsrc2=size=1280x720:rate=30' -t 24 -vf 'drawbox=x=0:y=0:w=iw:h=24:color=blue:t=fill,drawbox=x=0:y=ih-24:w=iw:h=24:color=yellow:t=fill,drawbox=x=0:y=0:w=24:h=ih:color=red:t=fill,drawbox=x=iw-24:y=0:w=24:h=ih:color=lime:t=fill' -an -c:v libx264 -preset fast -profile:v baseline -pix_fmt yuv420p -crf 28 -movflags +faststart "$A/silent-720p.mp4"
javac -source 8 -target 8 -proc:none -classpath "$AJ" -d "$B/classes" $(find src -name '*.java')
"$BT/aapt2" compile --dir res -o "$B/res.zip"
"$BT/aapt2" link -I "$AJ" --manifest AndroidManifest.xml -A "$A" -0 mp4 -o "$B/resources.apk" "$B/res.zip"
"$BT/d8" --min-api 26 --lib "$AJ" --output "$B/dex" $(find "$B/classes" -name '*.class')
cp "$B/resources.apk" "$B/unsigned.apk"
(cd "$B/dex"; zip -q ../unsigned.apk classes.dex)
"$BT/zipalign" -f 4 "$B/unsigned.apk" "$B/aligned.apk"
"$BT/apksigner" sign --ks "$B/test-signing.p12" --ks-key-alias candidate --ks-pass pass:candidate-only --v4-signing-enabled false --out dist/Zapper-TV-v0.1.0-rc.2.apk "$B/aligned.apk"
"$BT/apksigner" verify --verbose --print-certs dist/Zapper-TV-v0.1.0-rc.2.apk
keytool -genkeypair -alias fixture -keyalg RSA -keysize 2048 -validity 3650 -dname CN=localhost -ext SAN=DNS:localhost,IP:127.0.0.1 -ext BC=ca:true -ext KU=keyCertSign,digitalSignature,keyEncipherment -storetype PKCS12 -storepass fixture-only -keypass fixture-only -J-Dkeystore.pkcs12.legacy -keystore "$TA/hls-fixture.p12" 2>/dev/null || test -s "$TA/hls-fixture.p12"
ffmpeg -hide_banner -loglevel error -y -f lavfi -i 'testsrc2=size=640x480:rate=30' -t 10 -vf 'drawbox=x=0:y=0:w=iw:h=20:color=blue:t=fill,drawbox=x=0:y=ih-20:w=iw:h=20:color=yellow:t=fill,drawbox=x=0:y=0:w=20:h=ih:color=red:t=fill,drawbox=x=iw-20:y=0:w=20:h=ih:color=lime:t=fill' -an -c:v libx264 -preset fast -profile:v baseline -pix_fmt yuv420p -crf 28 -movflags +faststart "$TA/edge-4x3.mp4"
ffmpeg -hide_banner -loglevel error -y -f lavfi -i 'testsrc2=size=640x480:rate=24' -i test/fixtures/en.srt -i test/fixtures/zh.srt -t 60 -map 0:v -map 1:s -map 2:s -an -c:v libx264 -preset fast -profile:v baseline -pix_fmt yuv420p -crf 32 -c:s mov_text -metadata:s:s:0 language=eng -metadata:s:s:1 language=zho -disposition:s:0 0 -disposition:s:1 0 -movflags +faststart "$TA/caption-fixture.mp4"
# Original, silent synthetic localhost HLS fixture. No external media.
mkdir -p "$TA/live"
ffmpeg -hide_banner -loglevel error -y -f lavfi -i 'testsrc2=size=320x180:rate=24' -t 24 -an -c:v libx264 -preset fast -pix_fmt yuv420p -g 48 -keyint_min 48 -sc_threshold 0 -f hls -hls_time 2 -hls_list_size 0 -hls_segment_filename "$TA/live/seg%02d.ts" "$TA/live/fixture.m3u8"
# Export the throwaway *public* CA for the isolated Android emulator HLS integration test.
keytool -exportcert -rfc -alias fixture -keystore "$TA/hls-fixture.p12" -storepass fixture-only -J-Dkeystore.pkcs12.legacy -file "$T/fixture-ca.pem"
CA_HASH=$(openssl x509 -subject_hash_old -noout -in "$T/fixture-ca.pem" | head -1)
cp "$T/fixture-ca.pem" "$T/$CA_HASH.0"
printf '%s.0\n' "$CA_HASH" > "$T/ca-name"
H=$(sha256sum dist/Zapper-TV-v0.1.0-rc.2.apk | awk '{print $1}')
# Compile a hash-pinned copy of test sources without editing the source tree.
mkdir -p "$T/src"; cp -R test/src/. "$T/src/"
sed -i "s/EXPECTED_APK_SHA256/$H/g" "$T/src/org/nativetv/player/catalogtest/"*.java
javac -source 8 -target 8 -proc:none -classpath "$AJ:$B/classes" -d "$T/classes" $(find "$T/src" -name '*.java')
"$BT/aapt2" link -I "$AJ" --manifest test/AndroidManifest.xml -A "$TA" -0 mp4 -o "$T/res.apk"
"$BT/d8" --min-api 26 --lib "$AJ" --classpath "$B/classes" --output "$T/dex" $(find "$T/classes" -name '*.class')
cp "$T/res.apk" "$T/unsigned.apk"
(cd "$T/dex"; zip -q ../unsigned.apk classes.dex)
"$BT/zipalign" -f 4 "$T/unsigned.apk" "$T/aligned.apk"
"$BT/apksigner" sign --ks "$B/test-signing.p12" --ks-key-alias candidate --ks-pass pass:candidate-only --v4-signing-enabled false --out "$T/instrumentation.apk" "$T/aligned.apk"
sha256sum dist/Zapper-TV-v0.1.0-rc.2.apk "$T/instrumentation.apk"
