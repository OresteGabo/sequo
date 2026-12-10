#!/usr/bin/env bash
set +x
set -euo pipefail

fail() {
  printf '%s\n' "$*" >&2
  exit 1
}

[[ "${GITHUB_ACTIONS:-}" == true && "${RUNNER_ENVIRONMENT:-}" == github-hosted && "${RUNNER_OS:-}" == macOS ]] ||
  fail 'TestFlight signing setup requires a GitHub-hosted macOS runner.'
[[ -n "${RUNNER_TEMP:-}" && -d "$RUNNER_TEMP" && -n "${HOME:-}" ]] ||
  fail 'GitHub runner temporary directory or home is unavailable.'
[[ $# -eq 1 ]] || fail 'Usage: testflight_ci_signing.sh prepare|cleanup'

umask 077
state_dir="$RUNNER_TEMP/sequo-testflight-signing"
keychain="$state_dir/signing.keychain-db"
profile_directory="$HOME/Library/Developer/Xcode/UserData/Provisioning Profiles"

manage_search_list() {
  python3 - "$1" "$state_dir" "$keychain" <<'PY'
import json
from pathlib import Path
import shlex
import subprocess
import sys

action, directory, keychain = sys.argv[1:]
snapshot = Path(directory) / "keychain-search-list.json"
command = ["security", "list-keychains", "-d", "user"]
if action == "save":
    existing = subprocess.check_output(command, text=True)
    temporary = snapshot.with_suffix(".tmp")
    temporary.write_text(json.dumps(shlex.split(existing)))
    temporary.replace(snapshot)
else:
    original = json.loads(snapshot.read_text())
    keychains = [keychain, *original] if action == "activate" else original
    subprocess.run([*command, "-s", *keychains], check=True)
PY
}

cleanup() {
  local failed=0 profile_uuid profile
  [[ -e "$state_dir" || -L "$state_dir" ]] || return 0
  [[ -d "$state_dir" && ! -L "$state_dir" ]] || fail 'Unexpected TestFlight state directory.'

  if [[ -f "$state_dir/installed-profile-uuid" ]]; then
    profile_uuid="$(cat "$state_dir/installed-profile-uuid")"
    if [[ "$profile_uuid" =~ ^[[:xdigit:]]{8}-[[:xdigit:]]{4}-[[:xdigit:]]{4}-[[:xdigit:]]{4}-[[:xdigit:]]{12}$ ]]; then
      profile="$profile_directory/$profile_uuid.mobileprovision"
      if [[ -f "$state_dir/previous-profile.mobileprovision" ]]; then
        cp -p -- "$state_dir/previous-profile.mobileprovision" "$profile" || failed=1
      else
        rm -f -- "$profile" || failed=1
      fi
    else
      failed=1
    fi
  fi
  if [[ -f "$state_dir/keychain-search-list.json" ]]; then
    manage_search_list restore >/dev/null 2>&1 || failed=1
  fi
  if [[ -f "$keychain" ]]; then
    security delete-keychain "$keychain" >/dev/null 2>&1 || failed=1
  fi

  rm -f -- "$state_dir"/AuthKey_*.p8 "$state_dir/distribution.p12" \
    "$state_dir/profile.mobileprovision" "$state_dir/profile.plist" \
    "$keychain" "$keychain-shm" "$keychain-wal" || failed=1
  if [[ "$failed" == 0 ]]; then
    rm -rf -- "$state_dir" || failed=1
  fi
  if [[ "$failed" != 0 ]]; then
    printf '%s\n' 'Temporary TestFlight signing cleanup failed.' >&2
  fi
  return "$failed"
}

cleanup_failed_prepare() {
  local result=$?
  if [[ "$result" != 0 ]]; then
    cleanup || :
  fi
}

case "$1" in
  cleanup)
    cleanup
    exit
    ;;
  prepare) ;;
  *) fail 'Usage: testflight_ci_signing.sh prepare|cleanup' ;;
esac

for variable in IOS_DISTRIBUTION_P12_BASE64 IOS_DISTRIBUTION_P12_PASSWORD \
  IOS_PROVISIONING_PROFILE_BASE64 ASC_API_KEY_P8_BASE64 ASC_KEY_ID ASC_ISSUER_ID \
  IOS_BUNDLE_ID IOS_TEAM_ID GITHUB_OUTPUT; do
  [[ -n "${!variable:-}" ]] || fail "Missing TestFlight configuration: $variable."
done
[[ "$ASC_KEY_ID" =~ ^[[:alnum:]]{10}$ ]] || fail 'Invalid App Store Connect key ID.'
[[ "$ASC_ISSUER_ID" =~ ^[[:xdigit:]]{8}-[[:xdigit:]]{4}-[[:xdigit:]]{4}-[[:xdigit:]]{4}-[[:xdigit:]]{12}$ ]] ||
  fail 'Invalid App Store Connect issuer ID.'
[[ "$IOS_TEAM_ID" =~ ^[[:alnum:]]{10}$ ]] || fail 'Invalid Apple team ID.'

cleanup
mkdir -m 700 -- "$state_dir"
trap cleanup_failed_prepare EXIT
trap 'exit 130' INT
trap 'exit 143' TERM
trap 'exit 129' HUP

api_key="$state_dir/AuthKey_$ASC_KEY_ID.p8"
python3 - "$state_dir" "$api_key" <<'PY'
import base64
import os
from pathlib import Path
import sys

directory, key_path = map(Path, sys.argv[1:])
for name, path in (
    ("IOS_DISTRIBUTION_P12_BASE64", directory / "distribution.p12"),
    ("IOS_PROVISIONING_PROFILE_BASE64", directory / "profile.mobileprovision"),
    ("ASC_API_KEY_P8_BASE64", key_path),
):
    try:
        data = base64.b64decode("".join(os.environ[name].split()), validate=True)
        if not data:
            raise ValueError()
    except ValueError:
        sys.exit(f"Empty or invalid base64 data: {name}.")
    path.write_bytes(data)
PY
openssl ec -in "$api_key" -passin pass: -noout >/dev/null 2>&1 ||
  fail 'App Store Connect API key is invalid.'
security cms -D -i "$state_dir/profile.mobileprovision" -o "$state_dir/profile.plist" >/dev/null 2>&1 ||
  fail 'Apple provisioning profile could not be decoded.'

profile_uuid="$(python3 - "$state_dir" "$IOS_BUNDLE_ID" "$IOS_TEAM_ID" <<'PY'
from datetime import datetime, timezone
import hashlib
from pathlib import Path
import plistlib
import re
import sys

directory, bundle_id, team_id = sys.argv[1:]
directory = Path(directory)
with (directory / "profile.plist").open("rb") as source:
    profile = plistlib.load(source)

entitlements = profile.get("Entitlements", {})
prefix, _, bundle = entitlements.get("application-identifier", "").partition(".")
if (
    bundle != bundle_id
    or prefix not in profile.get("ApplicationIdentifierPrefix", [])
    or team_id not in profile.get("TeamIdentifier", [])
    or entitlements.get("com.apple.developer.team-identifier") != team_id
):
    sys.exit("Apple provisioning profile does not match the configured bundle and team.")
if profile.get("IsXcodeManaged") is True:
    sys.exit("Manual TestFlight CI requires a manually created App Store Connect distribution profile.")
if (
    "iOS" not in profile.get("Platform", [])
    or entitlements.get("get-task-allow") is not False
    or "ProvisionedDevices" in profile
    or profile.get("ProvisionsAllDevices")
):
    sys.exit("Apple provisioning profile must be an iOS App Store distribution profile.")
expires = profile.get("ExpirationDate")
if not isinstance(expires, datetime) or expires.replace(tzinfo=timezone.utc) <= datetime.now(timezone.utc):
    sys.exit("Apple provisioning profile has expired or has no expiration date.")
uuid = profile.get("UUID", "")
if not re.fullmatch(r"[a-fA-F0-9]{8}(?:-[a-fA-F0-9]{4}){3}-[a-fA-F0-9]{12}", uuid):
    sys.exit("Apple provisioning profile UUID is invalid.")
certificates = profile.get("DeveloperCertificates", [])
if not certificates or any(not isinstance(cert, bytes) for cert in certificates):
    sys.exit("Apple provisioning profile has no valid distribution certificate entries.")
(directory / "certificate-fingerprints").write_text(
    "\n".join(hashlib.sha1(cert).hexdigest().upper() for cert in certificates)
)
print(uuid)
PY
)"

manage_search_list save >/dev/null 2>&1 || fail 'Could not save existing keychain search list.'
keychain_password="$(openssl rand -hex 32)" || fail 'Could not generate keychain password.'
security create-keychain -p "$keychain_password" "$keychain" >/dev/null 2>&1 ||
  fail 'Could not create temporary signing keychain.'
security set-keychain-settings -lut 21600 "$keychain" >/dev/null 2>&1 ||
  fail 'Could not configure temporary signing keychain.'
security unlock-keychain -p "$keychain_password" "$keychain" >/dev/null 2>&1 ||
  fail 'Could not unlock temporary signing keychain.'
security import "$state_dir/distribution.p12" -k "$keychain" -f pkcs12 \
  -P "$IOS_DISTRIBUTION_P12_PASSWORD" -T /usr/bin/codesign >/dev/null 2>&1 ||
  fail 'Could not import distribution identity into the temporary keychain.'
rm -f -- "$state_dir/distribution.p12"
security set-key-partition-list -S apple-tool:,apple:,codesign: -s -k "$keychain_password" "$keychain" >/dev/null 2>&1 ||
  fail 'Could not grant codesign access to the distribution key.'
unset keychain_password IOS_DISTRIBUTION_P12_PASSWORD IOS_DISTRIBUTION_P12_BASE64 \
  IOS_PROVISIONING_PROFILE_BASE64 ASC_API_KEY_P8_BASE64

signing_identity_sha1="$(python3 - "$state_dir" "$keychain" <<'PY'
from pathlib import Path
import re
import subprocess
import sys

directory, keychain = sys.argv[1:]
permitted = set((Path(directory) / "certificate-fingerprints").read_text().splitlines())
output = subprocess.check_output(
    ["security", "find-identity", "-v", "-p", "codesigning", keychain],
    text=True,
    stderr=subprocess.DEVNULL,
)
identities = {
    digest.upper()
    for digest in re.findall(
        r'^\s*\d+\) ([A-Fa-f0-9]{40}) "(?:Apple Distribution|iPhone Distribution): ',
        output,
        re.MULTILINE,
    )
    if digest.upper() in permitted
}
if len(identities) != 1:
    sys.exit("Provisioning profile and imported keychain must share exactly one valid Apple distribution identity.")
print(identities.pop())
PY
)"
manage_search_list activate >/dev/null 2>&1 || fail 'Could not register temporary keychain.'

profile="$profile_directory/$profile_uuid.mobileprovision"
mkdir -p -- "$profile_directory"
if [[ -e "$profile" || -L "$profile" ]]; then
  [[ -f "$profile" && ! -L "$profile" ]] || fail 'Unexpected file at the provisioning profile path.'
  cp -p -- "$profile" "$state_dir/previous-profile.mobileprovision"
fi
printf '%s\n' "$profile_uuid" > "$state_dir/installed-profile-uuid"
install -m 600 "$state_dir/profile.mobileprovision" "$profile"
rm -f -- "$state_dir/profile.mobileprovision" "$state_dir/profile.plist" "$state_dir/certificate-fingerprints"

{
  printf 'keychain_path=%s\n' "$keychain"
  printf 'profile_uuid=%s\n' "$profile_uuid"
  printf 'api_key_path=%s\n' "$api_key"
  printf 'signing_identity_sha1=%s\n' "$signing_identity_sha1"
} >> "$GITHUB_OUTPUT"
