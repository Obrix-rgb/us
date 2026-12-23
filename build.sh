#!/bin/sh
# Üs derleme hattı — Gradle yok: aapt2 + javac + D8(r8.jar) + zipalign + apksigner.
# Gömülü Xray-core (android/arm64-v8a) vendor/xray içine indirilir ve APK'ya
# lib/arm64-v8a/libxray.so olarak (extractNativeLibs=true) konur.
set -e
cd "$(dirname "$0")"

ANDROID_JAR=${ANDROID_JAR_PATH:-/opt/sdk/platforms/android-34-ext12/android.jar}
R8_JAR=${R8_JAR:-/opt/and/r8.jar}
AAPT2=$(command -v aapt2)
ZIPALIGN=$(command -v zipalign)
APKSIGNER=$(command -v apksigner)

XRAY_SURUM="v26.12.22"
XRAY_ZIP="Xray-android-arm64-v8a.zip"
XRAY_URL="https://github.com/XTLS/Xray-core/releases/download/$XRAY_SURUM/$XRAY_ZIP"
XRAY_SHA256="DEGISTIR"

SURUM=$(sed -n 's/.*android:versionName="\([^"]*\)".*/\1/p' app/AndroidManifest.xml | head -1)
KOD=$(sed -n 's/.*android:versionCode="\([^"]*\)".*/\1/p' app/AndroidManifest.xml | head -1)
CIKTI=${1:-/home/agora/APK/Us-$SURUM.apk}

# ---------------------------------------------------------------- xray ikilisi
mkdir -p vendor
if [ ! -f vendor/xray ]; then
  echo "==> Xray-core indiriliyor ($XRAY_SURUM)"
  curl -sSL -o vendor/xray.zip "$XRAY_URL"
  ( cd vendor && unzip -o -q xray.zip xray && rm -f xray.zip )
  chmod +x vendor/xray
fi
echo "==> xray sha256: $(sha256sum vendor/xray | cut -d' ' -f1)"

rm -rf yap
mkdir -p yap/compiled yap/gen yap/classes yap/dex/lib/arm64-v8a

echo "==> aapt2 compile"
"$AAPT2" compile --dir app/res -o yap/compiled/res.zip

echo "==> aapt2 link"
"$AAPT2" link \
  -o yap/base.apk \
  -I "$ANDROID_JAR" \
  --manifest app/AndroidManifest.xml \
  -A app/assets \
  --java yap/gen \
  --min-sdk-version 26 \
  --target-sdk-version 34 \
  --version-code "$KOD" \
  --version-name "$SURUM" \
  --auto-add-overlay \
  yap/compiled/res.zip

echo "==> javac"
find app/src yap/gen -name '*.java' > yap/kaynaklar.txt
KUTUPHANE=""
for j in app/libs/*.jar; do
  [ -f "$j" ] && KUTUPHANE="$KUTUPHANE:$j"
done
set +e
javac -nowarn -encoding UTF-8 -source 17 -target 17 \
  -classpath "$ANDROID_JAR$KUTUPHANE" \
  -d yap/classes @yap/kaynaklar.txt > yap/javac.log 2>&1
JAVAC_KOD=$?
set -e
grep -v "^Note:" yap/javac.log | head -60 || true
if [ "$JAVAC_KOD" -ne 0 ]; then
  echo "!! javac başarısız (kod $JAVAC_KOD) — yap/javac.log"
  exit 1
fi
for c in MainActivity Kopru UsServisi Xray Ag Depo Bildirim AcAlimi Ayarlar Pano Guncelleme ApkProvider YerelSunucu Json Sonuc Istemciler Baglantilar VpnServisi Qr VideoGorunum Yuv Upnp DnsTani; do
  if [ ! -f "yap/classes/dev/obrix/us/$c.class" ]; then
    echo "!! eksik sınıf: $c"
    exit 1
  fi
done

echo "==> d8"
find yap/classes -name '*.class' > yap/siniflar.txt
for j in app/libs/*.jar; do
  [ -f "$j" ] && echo "$j" >> yap/siniflar.txt
done
java -cp "$R8_JAR" com.android.tools.r8.D8 --release --min-api 26 --lib "$ANDROID_JAR" \
  --output yap/dex @yap/siniflar.txt

echo "==> paketle"
cp vendor/xray yap/dex/lib/arm64-v8a/libxray.so
chmod 755 yap/dex/lib/arm64-v8a/libxray.so
cp yap/base.apk yap/unsigned.apk
( cd yap/dex && zip -q -X -r ../unsigned.apk classes.dex lib )

"$ZIPALIGN" -p -f 4 yap/unsigned.apk yap/aligned.apk

echo "==> imzala"
if [ ! -f keys/us.jks ]; then
  keytool -genkeypair -v -keystore keys/us.jks \
    -storepass us2026 -keypass us2026 -alias us \
    -keyalg RSA -keysize 4096 -validity 10950 \
    -dname "CN=Us, OU=Us, O=Us, L=Adana, C=TR" 2>&1 | tail -3
fi

mkdir -p "$(dirname "$CIKTI")"
"$APKSIGNER" sign --ks keys/us.jks --ks-pass pass:us2026 \
  --key-pass pass:us2026 --ks-key-alias us \
  --v1-signing-enabled true --v2-signing-enabled true --v3-signing-enabled true \
  --out "$CIKTI" yap/aligned.apk

"$APKSIGNER" verify --print-certs "$CIKTI" | head -4
echo
echo "APK: $CIKTI"
ls -lh "$CIKTI" | awk '{print "boyut:", $5}'
sha256sum "$CIKTI"
