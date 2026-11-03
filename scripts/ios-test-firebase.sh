#!/bin/sh
set -eu

ROOT=$(cd "$(dirname "$0")/.." && pwd)
PACKAGES="$ROOT/iosApp/build/DerivedData/SourcePackages"
OUT="$ROOT/iosApp/build/ios-test-firebase"
PRODUCTS="$OUT/DerivedData/Build/Products/Debug-iphonesimulator"

if [ ! -d "$PACKAGES/checkouts/firebase-ios-sdk" ]; then
  echo "No SwiftPM checkout at $PACKAGES: build iosApp once in Xcode (or xcodebuild) first." >&2
  exit 1
fi

rm -rf "$PRODUCTS" "$OUT/stubs"
mkdir -p "$OUT"
cd "$ROOT/iosApp"
xcodebuild build -project iosApp.xcodeproj -scheme iosApp -configuration Debug \
  -sdk iphonesimulator -destination 'generic/platform=iOS Simulator' -derivedDataPath "$OUT/DerivedData" \
  -clonedSourcePackagesDirPath "$PACKAGES" -disableAutomaticPackageResolution -onlyUsePackageVersionsFromResolvedFile \
  CODE_SIGNING_ALLOWED=NO OVERRIDE_KOTLIN_BUILD_IDE_SUPPORTED=YES > "$OUT.log" 2>&1 || true

for name in FirebaseCore FirebaseAuth FirebaseFirestore; do
  if [ ! -f "$PRODUCTS/$name.o" ]; then
    echo "$name.o was not built; see $OUT.log" >&2
    exit 1
  fi
  mkdir -p "$OUT/stubs/$name.framework"
  xcrun libtool -static -o "$OUT/stubs/$name.framework/$name" "$PRODUCTS/$name.o"
done
echo "Firebase for the simulator test link: $OUT"
