#!/usr/bin/env bash
# Match .github/workflows/release-apk.yml, including the forced V1 check.
set -euo pipefail
apk=${1:?Usage: check-apk.sh APK EXPECTED_CERT_SHA256}
expected=$(printf '%s' "${2:?Missing trusted certificate SHA-256}" | tr -d ':' | tr 'A-F' 'a-f')
[[ $expected =~ ^[0-9a-f]{64}$ ]] || { echo 'Invalid expected SHA-256' >&2; exit 1; }

apksigner verify --verbose --min-sdk-version 24 "$apk" >/dev/null
result=$(apksigner verify --verbose --print-certs --min-sdk-version 23 "$apk")
printf '%s\n' "$result"
for v in 1 2 3; do
  grep -Eq "^Verified using v$v scheme .*: true$" <<< "$result" || {
    echo "Missing or invalid V$v signature" >&2
    exit 1
  }
done

# Build Tools 37 changed the prefix before "certificate SHA-256 digest".
actual=$(awk '/certificate SHA-256 digest:/ {print tolower($NF)}' <<< "$result")
[[ $actual == "$expected" ]] || { echo 'Unexpected signer certificate' >&2; exit 1; }
unzip -Z1 "$apk" | grep -E '^META-INF/[^/]+\.(RSA|DSA|EC)$'
jarsigner -verify "$apk" >/dev/null
zipalign -c 4 "$apk"
echo 'PASS: V1 + V2 + V3, certificate, JAR and alignment'
