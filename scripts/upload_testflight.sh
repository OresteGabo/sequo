#!/bin/bash
set -euo pipefail
umask 077

# Run with the account configured in Xcode. For API-key authentication, set
# ASC_KEY_ID and ASC_ISSUER_ID, and ASC_KEY_PATH if outside Apple's key directories.
# --plan shows the current target and next number without reserving or uploading it.
# --expected-build guards against a number changing between planning and uploading.
# --retry-upload reuses an archive after a confirmed pre-transfer provider failure.
repo_root=$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)
cd "$repo_root"
project=iosApp/iosApp.xcodeproj
scheme=iosApp
output_root="$repo_root/.testflight"
mode=upload
expected_build=
retry_build=
build_pattern='^[0-9]{1,4}(\.[0-9]{1,2}){0,2}$'

fail() { printf '%s\n' "$*" >&2; exit 1; }

case "${1:-}" in
  --plan) [[ $# == 1 ]] || fail 'Usage: upload_testflight.sh --plan'; mode=plan ;;
  --expected-build) [[ $# == 2 && $2 =~ $build_pattern ]] || fail 'Usage: upload_testflight.sh --expected-build NUMBER'; expected_build=$2 ;;
  --retry-upload) [[ $# == 2 && $2 =~ $build_pattern ]] || fail 'Usage: upload_testflight.sh --retry-upload NUMBER'; mode=retry; retry_build=$2 ;;
  '') ;;
  *) fail 'Usage: upload_testflight.sh [--plan | --expected-build NUMBER | --retry-upload NUMBER]' ;;
esac

asc_key_id=${ASC_KEY_ID:-${APP_STORE_CONNECT_API_KEY_ID:-}}
asc_issuer=${ASC_ISSUER_ID:-${APP_STORE_CONNECT_ISSUER_ID:-}}
asc_key_path=${ASC_KEY_PATH:-${APP_STORE_CONNECT_API_KEY_PATH:-}}
use_api_key=false
if [[ -n "$asc_key_id$asc_issuer$asc_key_path" ]]; then
  [[ -n "$asc_key_id" && -n "$asc_issuer" ]] || fail 'ASC_KEY_ID and ASC_ISSUER_ID are both required for the configured API key.'
  if [[ -z "$asc_key_path" ]]; then
    for directory in "${API_PRIVATE_KEYS_DIR:-$repo_root/private_keys}" "$repo_root/private_keys" \
      "$HOME/private_keys" "$HOME/.private_keys" "$HOME/.appstoreconnect/private_keys"; do
      candidate="$directory/AuthKey_$asc_key_id.p8"
      if [[ -r "$candidate" ]]; then
        asc_key_path=$candidate
        break
      fi
    done
  fi
  [[ -n "$asc_key_path" && -f "$asc_key_path" && -r "$asc_key_path" ]] || fail 'The configured App Store Connect key file is not readable.'
  use_api_key=true
fi

settings_flags=(-project "$project" -scheme "$scheme" -configuration Release -destination 'generic/platform=iOS')
settings=$(xcodebuild "${settings_flags[@]}" -showBuildSettings -json) || fail 'Could not resolve Xcode Release settings.'
metadata=$(printf '%s' "$settings" | python3 -c '
import json, sys
settings = next(row["buildSettings"] for row in json.load(sys.stdin) if row["target"] == "iosApp")
print("\t".join(settings[key] for key in ("PRODUCT_BUNDLE_IDENTIFIER", "MARKETING_VERSION", "CURRENT_PROJECT_VERSION", "FULL_PRODUCT_NAME", "DEVELOPMENT_TEAM")))
') || fail 'Could not read the app target build metadata.'
IFS=$'\t' read -r bundle_id marketing_version project_build product_name team_id <<< "$metadata"
[[ "$bundle_id" =~ ^[A-Za-z0-9.-]+$ && "$marketing_version" =~ ^[0-9]+(\.[0-9]+){0,2}$ && "$project_build" =~ $build_pattern ]] \
  || fail 'The project must have a resolved bundle ID, marketing version, and valid build number.'
[[ "$product_name" == *.app && "$product_name" != */* ]] || fail 'The scheme did not resolve to an iOS application.'
[[ "$team_id" =~ ^[A-Z0-9]{10}$ ]] || fail 'The existing Release team is unresolved.'

mkdir -p "$output_root"
if [[ "$mode" != plan ]]; then
  lock_dir="$output_root/upload.lock"
  mkdir "$lock_dir" 2>/dev/null || fail "An upload is already running (lock at $lock_dir)."
  trap 'rmdir "$lock_dir"' EXIT
  trap 'exit 130' INT
  trap 'exit 143' TERM
fi

# Apple credentials and the generated token remain in memory. Only public
# build numbers or the exact build's state are returned to the calling shell.
asc_lookup() {
  local command=$1
  shift
  ASC_KEY_ID="$asc_key_id" ASC_ISSUER_ID="$asc_issuer" ASC_KEY_PATH="$asc_key_path" \
    python3 scripts/testflight_builds.py "$command" --bundle-id "$bundle_id" --marketing-version "$marketing_version" "$@"
}

counter_file="$output_root/$bundle_id-$marketing_version.last-build"
last_reserved=0
if [[ -f "$counter_file" ]]; then
  read -r last_reserved < "$counter_file" || fail "Could not read $counter_file."
  [[ "$last_reserved" == 0 || "$last_reserved" =~ $build_pattern ]] || fail "Invalid local build counter at $counter_file."
fi
remote_build=0
if "$use_api_key" && [[ "$mode" != retry ]]; then
  remote_build=$(asc_lookup latest) || fail 'Could not confirm the next number with the configured App Store Connect API key.'
fi
plan=$(python3 -B - "$project_build" "$last_reserved" "$remote_build" "$retry_build" "$expected_build" <<'PYCODE'
import sys

sys.path.insert(0, "scripts")
from testflight_builds import PreflightError, local_build_plan

try:
    previous, build, reserve = local_build_plan(*sys.argv[1:])
except PreflightError as error:
    sys.exit(str(error))
print("\t".join((previous, build, "true" if reserve else "false")))
PYCODE
) || exit 1
IFS=$'\t' read -r previous_build build_number reserve_build <<< "$plan"

run_dir="$output_root/$bundle_id-$marketing_version-$build_number"
if [[ "$mode" == retry ]]; then
  matches=()
  for candidate in "$run_dir" "$run_dir"-attempt-*; do
    if [[ -d "$candidate/Sequo.xcarchive" && -f "$candidate/upload.log" ]]; then
      matches+=("$candidate")
    fi
  done
  [[ ${#matches[@]} == 1 ]] || fail "Could not identify one previously attempted archive for build $build_number."
  run_dir=${matches[0]}
  for prior_upload in "$run_dir"/upload*.log; do
    if ! grep -Fq 'No provider associated with App Store Connect user' "$prior_upload" ||
       ! grep -Fq '** EXPORT FAILED **' "$prior_upload"; then
      fail 'The previous upload did not clearly stop before transfer. Check App Store Connect before retrying.'
    fi
  done
  if "$use_api_key"; then
    previous_state=$(asc_lookup status --build "$build_number") || fail 'Could not verify the previous delivery state.'
    case "$previous_state" in
      NOT_VISIBLE_YET|FAILED|INVALID) ;;
      *) fail "App Store Connect already reports ${previous_state} for this build." ;;
    esac
  fi
  upload_log="$run_dir/upload-retry-$(date -u +%Y%m%dT%H%M%SZ)-$$.log"
else
  if [[ -e "$run_dir/archive.log" ]]; then run_dir+="-attempt-$(date -u +%Y%m%dT%H%M%SZ)-$$"; fi
  upload_log="$run_dir/upload.log"
fi
archive_path="$run_dir/Sequo.xcarchive"
export_path="$run_dir/export"
options_path="$run_dir/ExportOptions.plist"
provisioning_flags=(-allowProvisioningUpdates)
if "$use_api_key"; then
  provisioning_flags+=(-authenticationKeyPath "$asc_key_path" -authenticationKeyID "$asc_key_id" -authenticationKeyIssuerID "$asc_issuer")
fi
printf 'Scheme %s\nBundle ID %s\nTeam %s\nVersion %s\n' "$scheme" "$bundle_id" "$team_id" "$marketing_version"
if [[ "$mode" == retry ]]; then printf 'Reusing archived build %s.\n' "$build_number";
else printf 'Build %s → %s\n' "$previous_build" "$build_number"; fi
if "$use_api_key"; then printf 'Signing and upload via the configured App Store Connect API key.\n';
else printf 'Signing and upload via the Xcode account. Build numbering uses the project and local reservations.\n'; fi
printf 'Upload: xcodebuild -exportArchive -archivePath %q -exportPath %q -exportOptionsPlist %q -allowProvisioningUpdates\n' \
  "$archive_path" "$export_path" "$options_path"
[[ "$mode" != plan ]] || exit 0

mkdir -p "$run_dir"
if [[ "$mode" == upload ]]; then
  # Keep marketing version in the Xcode project. The existing build phase compiles
  # and embeds the Kotlin Release framework for the selected iOS architecture.
  if [[ -z "${JAVA_HOME:-}" ]]; then
    JAVA_HOME=$(/usr/libexec/java_home -v 21)
    export JAVA_HOME
  fi
  export OVERRIDE_KOTLIN_BUILD_IDE_SUPPORTED=NO
  printf 'Archiving the Release app and KMP framework for generic iOS…\n'
  if ! xcodebuild "${settings_flags[@]}" -hideShellScriptEnvironment -derivedDataPath "$run_dir/DerivedData" -archivePath "$archive_path" \
     "${provisioning_flags[@]}" "CURRENT_PROJECT_VERSION=$build_number" archive > "$run_dir/archive.log" 2>&1; then
    fail "Archive failed. See $run_dir/archive.log."
  fi
fi
archive_plist="$archive_path/Products/Applications/$product_name/Info.plist"
python3 - "$archive_plist" "$bundle_id" "$marketing_version" "$build_number" <<'PY'
import plistlib, sys
path, bundle, version, build = sys.argv[1:]
with open(path, 'rb') as stream:
    info = plistlib.load(stream)
for key, expected in (('CFBundleIdentifier', bundle), ('CFBundleShortVersionString', version), ('CFBundleVersion', build)):
    if info.get(key) != expected:
        sys.exit(f'Archived {key} {info.get(key)!r} differs from planned value {expected!r}.')
PY
cat > "$options_path" <<PLIST
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0">
<dict>
    <key>method</key><string>app-store-connect</string>
    <key>destination</key><string>upload</string>
    <key>signingStyle</key><string>automatic</string>
    <key>teamID</key><string>$team_id</string>
    <key>manageAppVersionAndBuildNumber</key><false/>
</dict>
</plist>
PLIST
if "$use_api_key" && [[ "$mode" == upload ]]; then
  asc_lookup check --build "$build_number" || fail 'App Store Connect preflight did not approve this build number.'
fi
# Reserve immediately before delivery so a failed network response cannot cause
# a subsequent invocation to reuse a build Apple may already be processing.
if "$reserve_build"; then
  printf '%s\n' "$build_number" > "$counter_file.tmp"
  mv "$counter_file.tmp" "$counter_file"
fi
printf 'Exporting and uploading %s (%s) to App Store Connect…\n' "$marketing_version" "$build_number"
if ! xcodebuild -exportArchive -archivePath "$archive_path" -exportPath "$export_path" \
   -exportOptionsPlist "$options_path" "${provisioning_flags[@]}" > "$upload_log" 2>&1; then
  if "$use_api_key"; then asc_lookup status --build "$build_number" || true; fi
  fail "Xcode did not report upload success. See $upload_log before retrying."
fi
printf 'Xcode completed the upload for %s (%s). Log: %s\n' "$marketing_version" "$build_number" "$upload_log"
if "$use_api_key"; then
  state=$(asc_lookup status --build "$build_number") || state=UNVERIFIED
  printf 'App Store Connect state: %s\n' "$state"
  case "$state" in FAILED|INVALID) exit 1 ;; esac
fi
