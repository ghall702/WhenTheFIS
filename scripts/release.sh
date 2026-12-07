#!/usr/bin/env bash
# Builds a release APK and publishes it to installed apps through the in-app updater.
#
#   scripts/release.sh "What's new in this version"            # optional update
#   scripts/release.sh --required "Fixes a sync bug"            # older versions must update
#
# Before running: bump versionCode (and versionName) in app/build.gradle.kts.
# It writes dist/WhenTheFIs.apk and dist/latest.json; commit and push both, and every
# installed copy offers the update within a day (or straight away from Settings → Check).
set -euo pipefail
cd "$(dirname "$0")/.."

REPO="${UPDATE_REPO:-ghall702/WhenTheFIS}"
BRANCH="${UPDATE_BRANCH:-$(git rev-parse --abbrev-ref HEAD)}"
REQUIRED=0
if [[ "${1:-}" == "--required" ]]; then REQUIRED=1; shift; fi
NOTES="${1:-}"
if [[ -z "$NOTES" ]]; then echo "Usage: scripts/release.sh [--required] \"release notes\"" >&2; exit 1; fi

./gradlew --quiet :app:testReleaseUnitTest :app:assembleRelease

META=app/build/outputs/apk/release/output-metadata.json
APK=app/build/outputs/apk/release/app-release.apk
read -r CODE NAME < <(python3 -c 'import json,sys; e=json.load(open(sys.argv[1]))["elements"][0]; print(e["versionCode"], e["versionName"])' "$META")

if [[ -f dist/latest.json ]]; then
  PREV=$(python3 -c 'import json,sys; print(json.load(open(sys.argv[1]))["version_code"])' dist/latest.json)
  if (( CODE <= PREV )); then
    echo "versionCode $CODE is not higher than the published $PREV. Bump it in app/build.gradle.kts first." >&2
    exit 1
  fi
fi

mkdir -p dist
cp "$APK" dist/WhenTheFIs.apk
SHA=$(sha256sum dist/WhenTheFIs.apk | cut -d' ' -f1)
SIZE=$(stat -c%s dist/WhenTheFIs.apk)
MIN=0; (( REQUIRED )) && MIN=$CODE

python3 - "$CODE" "$NAME" "$SHA" "$SIZE" "$MIN" "$NOTES" "$REPO" "$BRANCH" <<'PY'
import json, sys, datetime
code, name, sha, size, minc, notes, repo, branch = sys.argv[1:]
manifest = {
    "version_code": int(code),
    "version_name": name,
    # ?v= stops GitHub's CDN serving the previous APK for a few minutes after a release.
    "apk_url": f"https://raw.githubusercontent.com/{repo}/{branch}/dist/WhenTheFIs.apk?v={code}",
    "sha256": sha,
    "size_bytes": int(size),
    "min_version_code": int(minc),
    "notes": notes,
    "released_at": datetime.datetime.now(datetime.timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ"),
}
json.dump(manifest, open("dist/latest.json", "w"), indent=2)
open("dist/latest.json", "a").write("\n")
PY

echo "Built $NAME ($CODE), $(( SIZE / 1000000 )) MB, sha256 $SHA"
echo "Now publish it:"
echo "  git add dist/WhenTheFIs.apk dist/latest.json app/build.gradle.kts"
echo "  git commit -m \"Release $NAME\" && git push"
