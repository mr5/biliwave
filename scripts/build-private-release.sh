#!/usr/bin/env bash
# Build only; publication is an explicit separate operation.
set -euo pipefail
cd "$(dirname "$0")/.."
[[ "$(uname -s)" = Darwin ]] || { echo 'Apple-font releases require macOS.' >&2; exit 1; }
[[ $# = 2 ]] || { echo 'Usage: scripts/build-private-release.sh v0.1.0 /path/to/same-tag-system-fonts.apk' >&2; exit 1; }
tag="$1"
system_apk="$2"
[[ "$tag" =~ ^v[0-9]+\.[0-9]+\.[0-9]+(\.[0-9]+)?$ ]]
test -f "$system_apk"
test -f signing.properties
test "$(git rev-parse HEAD)" = "$(git rev-parse "refs/tags/$tag^{commit}")"
test -z "$(git status --porcelain --untracked-files=no)"
export NEWBV_VERSION_BASE="${tag#v}"
./gradlew :app:assembleRelease -PprivateFonts=true
python3 .github/scripts/verify_apk.py --fonts apple --signed --compare-apk "$system_apk" app/build/outputs/apk/release/BiliWave_*-apple-fonts.apk
