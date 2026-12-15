#!/usr/bin/env bash
# Compile and test the real forkRelease variant in CI without a repository signing key.
set -euo pipefail

: "${RUNNER_TEMP:?Expected an isolated CI runner}"
private="$(mktemp -d "$RUNNER_TEMP/mika-ci-keys.XXXXXX")"
trap 'rm -rf "$private"' EXIT
umask 077
export MIKA_FORK_KEYSTORE="$private/fixture.p12"
export MIKA_FORK_STORE_PASSWORD="mika-ci-disposable"
export MIKA_FORK_KEY_ALIAS="mika-ci"
export MIKA_FORK_KEY_PASSWORD="$MIKA_FORK_STORE_PASSWORD"
keytool -genkeypair -alias "$MIKA_FORK_KEY_ALIAS" -keyalg RSA -keysize 2048 -validity 2 \
    -dname "CN=Mika CI Fixture" -storetype PKCS12 -keystore "$MIKA_FORK_KEYSTORE" \
    -storepass "$MIKA_FORK_STORE_PASSWORD" -keypass "$MIKA_FORK_KEY_PASSWORD"

./gradlew :app:assembleForkRelease :app:assembleForkReleaseAndroidTest -PmikaReleaseSmoke \
    -PmikaBackendThreads=2 -PmikaVersionName=0.0.0 -PmikaVersionCode=1 -PmikaBeta=false --no-daemon --stacktrace

# A successful debug package alone cannot catch missing R8 keep rules.
test -s app/build/outputs/mapping/forkRelease/mapping.txt
app_dir="app/build/outputs/apk/forkRelease"
universal="$(find "$app_dir" -type f -iname '*universal*.apk' -print -quit)"
arm64="$(find "$app_dir" -type f -iname '*arm64-v8a*.apk' -print -quit)"
tests="$(find app/build/outputs/apk/androidTest/forkRelease -type f -name '*.apk' -print -quit)"
test -s "$universal" && test -s "$arm64" && test -s "$tests"
out="$RUNNER_TEMP/mika-minified-ci"
mkdir -p "$out"
cp "$universal" "$out/universal.apk"
cp "$arm64" "$out/arm64.apk"
printf 'Minified universal APK: %s bytes\n' "$(wc -c < "$out/universal.apk")"
printf 'Minified ARM64 APK: %s bytes\n' "$(wc -c < "$out/arm64.apk")"
signer="$ANDROID_HOME/build-tools/35.0.0/apksigner"
"$signer" sign --ks "$MIKA_FORK_KEYSTORE" --ks-type PKCS12 --ks-key-alias "$MIKA_FORK_KEY_ALIAS" \
    --ks-pass env:MIKA_FORK_STORE_PASSWORD --key-pass env:MIKA_FORK_KEY_PASSWORD \
    --out "$out/instrumentation.apk" "$tests"
