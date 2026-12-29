#!/bin/bash
# Run with a JDK 17, Android SDK platform 36, and build-tools 36.0.0.
set -euo pipefail
HERE="$(cd "$(dirname "$0")" && pwd)"
: "${ANDROID_HOME:?Set ANDROID_HOME}"
: "${ORBIT_SIGNING:?Set ORBIT_SIGNING to a private directory outside the project}"
export PATH="$ANDROID_HOME/build-tools/36.0.0:$PATH"
P="$ANDROID_HOME/platforms/android-36/android.jar"
SRC="$HERE/src/main"
BUILD="${ORBIT_BUILD_DIR:-$HERE/build}"
mkdir -p "$BUILD/deps" "$ORBIT_SIGNING" "$HERE/../install"
B="$(mktemp -d "$BUILD/job.XXXXXX")"
D="$BUILD/deps"
mkdir -p "$B"/{gen,cls,dex,lib}
get() {
    local dst="$D/${1##*/}"
    if [[ ! -s "$dst" ]]; then
        curl --fail --location --silent --show-error "https://repo.maven.apache.org/maven2/$1" -o "$dst"
    fi
    printf '%s  %s\n' "$2" "$dst" | shasum -a 256 -c -
}
get io/github/webrtc-sdk/android/144.7559.15/android-144.7559.15.aar fc7c8d027eb33860ccbb7847988f7f942d44a92d1f575348bba6c0250cde4071
get com/google/zxing/core/3.5.3/core-3.5.3.jar 8d8064c1636fdaef7189dd9055c7d59950a8940a12f2293956446ec3c109fd82
get com/squareup/okhttp3/okhttp/3.14.9/okhttp-3.14.9.jar 2570fab55515cbf881d7a4ceef49fc515490bc027057e666776a2832465aeca0
get com/squareup/okio/okio/1.17.6/okio-1.17.6.jar 8e88b055523cc80613dfb844d598740e10ada62f4bd98304cdd140c5854cc3b6
unzip -oq "$D/android-144.7559.15.aar" classes.jar 'jni/*' -d "$B"
cp -R "$B"/jni/* "$B/lib/"
sed 's/<manifest xmlns/<manifest package="app.orbit.link" xmlns/' "$SRC/AndroidManifest.xml" > "$B/AndroidManifest.xml"
aapt2 compile --dir "$SRC/res" -o "$B/resources.zip"
aapt2 link -o "$B/base.apk" -I "$P" --manifest "$B/AndroidManifest.xml" --java "$B/gen" "$B/resources.zip"
LIBS="$D/core-3.5.3.jar:$D/okhttp-3.14.9.jar:$D/okio-1.17.6.jar:$B/classes.jar"
javac -encoding UTF-8 --release 8 -classpath "$P:$LIBS" -d "$B/cls" "$B"/gen/app/orbit/link/R.java "$SRC"/java/app/orbit/link/*.java
cd "$B"
jar cf app.jar -C cls .
d8 --min-api 28 --lib "$P" --output dex app.jar classes.jar "$D/core-3.5.3.jar" "$D/okhttp-3.14.9.jar" "$D/okio-1.17.6.jar"
zip -q -r -9 base.apk lib
zip -q -j base.apk dex/*.dex
zipalign -f -P 16 4 base.apk aligned.apk
if [[ ! -e "$ORBIT_SIGNING/orbit.p12" && ! -e "$ORBIT_SIGNING/password" ]]; then
    (umask 077
    openssl rand -hex 32 > "$ORBIT_SIGNING/password"
    keytool -genkeypair -alias orbit -keystore "$ORBIT_SIGNING/orbit.p12" -storepass:file "$ORBIT_SIGNING/password" -keyalg RSA -keysize 3072 -validity 10000 -dname "CN=Orbit Personal Build")
fi
apksigner sign --ks "$ORBIT_SIGNING/orbit.p12" --ks-pass "file:$ORBIT_SIGNING/password" --v4-signing-enabled false --out Orbit.apk aligned.apk
apksigner verify --verbose --print-certs Orbit.apk
cp Orbit.apk "$HERE/../install/Orbit.apk"
cd "$HERE/../install"
shasum -a 256 Orbit.apk > SHA256SUMS
ls -lh Orbit.apk
