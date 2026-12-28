#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
export JAVA_HOME="$HOME/workspace/jdk/amazon-corretto-17.0.21.1.2-linux-x64"
export PATH="$JAVA_HOME/bin:$PATH"
SDK="$HOME/workspace/android-sdk"
ANDROID_JAR="$SDK/platforms/android-35/android.jar"
BUILD_TOOLS="$SDK/build-tools/35.0.0"
OUT="$HOME/workspace/your_files/Shmira.apk"
WORK="build"
VERSION_NAME="3.75"
# keep the version in the launcher name + in-app header in sync
sed -i -E "s/android:label=\"[^\"]*\"/android:label=\"שמירה $VERSION_NAME\"/" AndroidManifest.xml
sed -i -E "s/static final String VERSION = \"[^\"]*\"/static final String VERSION = \"$VERSION_NAME\"/" src/com/shmira/app/MainActivity.java
rm -rf "$WORK"
mkdir -p "$WORK/classes" "$WORK/dex" "$(dirname "$OUT")"

"$BUILD_TOOLS/aapt2" compile --dir res -o "$WORK/res.zip"
for d in libs/*/res; do
  [ -d "$d" ] && "$BUILD_TOOLS/aapt2" compile --dir "$d" -o "$WORK/$(basename $(dirname $d))-res.zip"
done
# generate R classes for each library package (manual AAR linking)
mkdir -p "$WORK/gen"
for m in libs/*/AndroidManifest.xml; do
  pkg=$(grep -oE 'package="[^"]*"' "$m" | head -1 | cut -d'"' -f2)
  [ -n "$pkg" ] || continue
  "$BUILD_TOOLS/aapt2" link -I "$ANDROID_JAR" "$WORK"/*res.zip \
    --manifest "$m" --java "$WORK/gen" -o "$WORK/tmp-$pkg.apk" 2>/dev/null || true
done
LIBS=$(ls libs/*/classes.jar | tr '\n' ':' | sed 's/:$//')
javac -encoding UTF-8 -source 8 -target 8 -bootclasspath "$ANDROID_JAR" -cp "$LIBS" \
  -d "$WORK/classes" \
  src/com/shmira/app/*.java $(find "$WORK/gen" -name 'R.java')

"$BUILD_TOOLS/d8" --lib "$ANDROID_JAR" --min-api 26 \
  --output "$WORK/dex" \
  $(find "$WORK/classes" -name '*.class') libs/*/classes.jar

"$BUILD_TOOLS/aapt2" compile --dir res -o "$WORK/res.zip"
for d in libs/*/res; do
  [ -d "$d" ] && "$BUILD_TOOLS/aapt2" compile --dir "$d" -o "$WORK/$(basename $(dirname $d))-res.zip"
done

"$BUILD_TOOLS/aapt2" link \
  -I "$ANDROID_JAR" \
  "$WORK"/*res.zip \
  --manifest AndroidManifest.xml \
  -A assets \
  --min-sdk-version 26 \
  --target-sdk-version 35 \
  --version-code 113 \
  --version-name 3.75 \
  -o "$WORK/unsigned.apk"

(cd "$WORK/dex" && zip -q ../unsigned.apk classes.dex)
"$BUILD_TOOLS/zipalign" -f 4 "$WORK/unsigned.apk" "$WORK/aligned.apk"

if [ ! -f release.keystore ]; then
  keytool -genkeypair -v \
    -keystore release.keystore \
    -alias shmira \
    -keyalg RSA -keysize 2048 -validity 10000 \
    -storepass CHANGE_ME_KEYSTORE_PASSWORD -keypass CHANGE_ME_KEYSTORE_PASSWORD \
    -dname "CN=Shmira, O=Eyal, C=IL"
fi

"$BUILD_TOOLS/apksigner" sign \
  --ks release.keystore \
  --ks-key-alias shmira \
  --ks-pass pass:CHANGE_ME_KEYSTORE_PASSWORD \
  --key-pass pass:CHANGE_ME_KEYSTORE_PASSWORD \
  --out "$OUT" \
  "$WORK/aligned.apk"

"$BUILD_TOOLS/apksigner" verify --verbose "$OUT"
"$BUILD_TOOLS/aapt2" dump badging "$OUT" > "$WORK/badging.txt"
head -20 "$WORK/badging.txt"
ls -lh "$OUT"
sha256sum "$OUT"
