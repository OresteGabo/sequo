#!/usr/bin/env python3
"""Read App Store Connect build numbers and preflight a TestFlight upload."""

from __future__ import annotations

import argparse
from dataclasses import dataclass
import json
import os
import re
import subprocess
import sys
import urllib.error
import urllib.parse
import urllib.request


ASC_ORIGIN = "https://api.appstoreconnect.apple.com"
MAX_PAGES = 25
PAGE_SIZE = 200
BUILD_PATTERN = re.compile(r"([0-9]{1,4})(?:\.([0-9]{1,2})(?:\.([0-9]{1,2}))?)?")
MAJOR_UNIT = 10_000
MAX_SERIAL = 99_999_999
BUILD_STATES = ("VALID", "PROCESSING", "INVALID", "FAILED")
UPLOAD_STATES = ("COMPLETE", "PROCESSING", "AWAITING_UPLOAD", "FAILED")
JWT_TIMEOUT_SECONDS = 60


class PreflightError(Exception):
    pass


def parse_build(value: str) -> int:
    match = BUILD_PATTERN.fullmatch(value) if isinstance(value, str) else None
    if match is None or int(match[1]) == 0:
        raise PreflightError("Invalid build number. Use up to three numeric components (4/2/2 digits) with a positive first component.")
    major, minor, patch = (int(component or "0") for component in match.groups())
    return major * MAJOR_UNIT + minor * 100 + patch


def format_build(serial: int, *, full: bool = False) -> str:
    if not MAJOR_UNIT <= serial <= MAX_SERIAL:
        raise PreflightError("The next build number exceeds the CFBundleVersion component limits.")
    major, remainder = divmod(serial, MAJOR_UNIT)
    minor, patch = divmod(remainder, 100)
    if full or patch:
        return f"{major}.{minor}.{patch}"
    return f"{major}.{minor}" if minor else str(major)


def next_ci_build(project: int, run_number: int, run_attempt: int, latest: int) -> str:
    if run_number < 1 or not 1 <= run_attempt < 100:
        raise PreflightError("The run number must be positive and the run attempt must be between 1 and 99.")
    return format_build(max(project + 100 * run_number + run_attempt, latest + 1), full=True)


def local_build_plan(
    project: str,
    last_reserved: str,
    latest_remote: str,
    retry: str = "",
    expected: str = "",
) -> tuple[str, str, bool]:
    reserved = parse_build(last_reserved) if last_reserved != "0" else 0
    remote = parse_build(latest_remote) if latest_remote != "0" else 0
    previous = max(parse_build(project), reserved, remote)
    if retry:
        build = retry
    else:
        # Preserve the local uploader's integer sequence until a dotted build is greatest.
        increment = MAJOR_UNIT if previous % MAJOR_UNIT == 0 and previous + MAJOR_UNIT <= MAX_SERIAL else 1
        build = format_build(previous + increment)
    serial = parse_build(build)
    if expected and parse_build(expected) != serial:
        raise PreflightError(f"The planned build number is now {build}. Run --plan before uploading.")
    return format_build(previous), build, serial > reserved


@dataclass(frozen=True)
class BuildInventory:
    builds: list[tuple[int, str]]
    uploads: list[tuple[int, str]]

    @property
    def latest(self) -> int:
        return max((number for number, _ in self.builds + self.uploads), default=0)

    def status(self, build: int) -> str:
        for records, precedence in ((self.builds, BUILD_STATES), (self.uploads, UPLOAD_STATES)):
            states = {state for number, state in records if number == build}
            for state in precedence:
                if state in states:
                    return state
        return "NOT_VISIBLE_YET"


class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, request, response, code, message, headers, new_url):
        # Keep the bearer token on the App Store Connect origin.
        return None


class AppStoreConnect:
    def __init__(self) -> None:
        self.token = self.generate_jwt()
        self.opener = urllib.request.build_opener(NoRedirect())

    @staticmethod
    def generate_jwt() -> str:
        key_id = os.environ.get("ASC_KEY_ID")
        issuer = os.environ.get("ASC_ISSUER_ID")
        key_path = os.environ.get("ASC_KEY_PATH")
        if not (key_id and issuer and key_path):
            raise PreflightError("Configure ASC_KEY_ID, ASC_ISSUER_ID and ASC_KEY_PATH for App Store Connect preflight.")
        if not os.path.isfile(key_path) or not os.access(key_path, os.R_OK):
            raise PreflightError("The configured App Store Connect key file is not readable.")
        command = [
            "xcrun", "altool", "--generate-jwt", "--api-key", key_id,
            "--api-issuer", issuer, "--p8-file-path", key_path,
        ]
        for attempt in (1, 2):
            try:
                auth = subprocess.check_output(command, stderr=subprocess.STDOUT, text=True, timeout=JWT_TIMEOUT_SECONDS)
                break
            except subprocess.TimeoutExpired:
                if attempt == 2:
                    raise PreflightError("App Store Connect authentication timed out twice.") from None
                print("App Store Connect authentication timed out. Retrying once.", file=sys.stderr)
            except (OSError, UnicodeError, subprocess.SubprocessError):
                raise PreflightError("Could not generate an App Store Connect JWT with altool.") from None
        token = re.search(r"eyJ[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+", auth)
        if token is None:
            raise PreflightError("altool did not return an App Store Connect JWT.")
        return token.group(0)

    def entries(self, path: str, filters: dict[str, str]):
        url = f"{ASC_ORIGIN}{path}?" + urllib.parse.urlencode({**filters, "limit": PAGE_SIZE})
        visited = set()
        for _ in range(MAX_PAGES):
            if not isinstance(url, str) or not url.startswith(ASC_ORIGIN + "/") or url in visited:
                raise PreflightError("Invalid App Store Connect pagination URL.")
            visited.add(url)
            request = urllib.request.Request(url, headers={"Authorization": f"Bearer {self.token}"})
            with self.opener.open(request, timeout=20) as response:
                page = json.load(response)
            if not isinstance(page, dict) or not isinstance(page.get("data"), list):
                raise PreflightError("App Store Connect returned an invalid list response.")
            yield from page["data"]
            links = page.get("links", {})
            if not isinstance(links, dict):
                raise PreflightError("App Store Connect returned invalid pagination links.")
            url = links.get("next")
            if url is None:
                return
        raise PreflightError("App Store Connect pagination limit reached. Build number could not be verified.")

    def inventory(self, bundle_id: str, version: str) -> BuildInventory:
        apps = list(self.entries("/v1/apps", {"filter[bundleId]": bundle_id}))
        if len(apps) != 1:
            raise PreflightError(f"App Store Connect did not return exactly one app for {bundle_id}.")
        app_id = apps[0]["id"]
        if not isinstance(app_id, str) or not re.fullmatch(r"[A-Za-z0-9-]+", app_id):
            raise PreflightError("App Store Connect returned an invalid app identifier.")
        builds = self.entries("/v1/builds", {
            "filter[app]": app_id,
            "filter[preReleaseVersion.platform]": "IOS",
            "filter[preReleaseVersion.version]": version,
        })
        uploads = self.entries(f"/v1/apps/{app_id}/buildUploads", {
            "filter[platform]": "IOS",
            "filter[cfBundleShortVersionString]": version,
        })
        return BuildInventory(
            builds=[build_record(row["attributes"]["version"], row["attributes"]["processingState"], BUILD_STATES)
                    for row in builds],
            uploads=[build_record(row["attributes"]["cfBundleVersion"], row["attributes"]["state"]["state"], UPLOAD_STATES)
                     for row in uploads],
        )


def build_record(number, state, states: tuple[str, ...]) -> tuple[int, str]:
    if state not in states:
        raise PreflightError("App Store Connect returned an unrecognized build state.")
    try:
        return parse_build(number), state
    except PreflightError:
        raise PreflightError("App Store Connect returned an invalid build number.") from None


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    commands = parser.add_subparsers(dest="command", required=True)
    for name in ("next", "check", "status", "latest"):
        command = commands.add_parser(name)
        command.add_argument("--bundle-id", required=True)
        command.add_argument("--marketing-version", required=True)
        if name == "next":
            command.add_argument("--project-build", required=True)
            command.add_argument("--run-number", required=True, type=int)
            command.add_argument("--run-attempt", required=True, type=int)
        if name in ("check", "status"):
            command.add_argument("--build", required=True)
    args = parser.parse_args(argv)

    try:
        if not re.fullmatch(r"[A-Za-z0-9.-]+", args.bundle_id) or not re.fullmatch(r"[0-9]+(?:\.[0-9]+){0,2}", args.marketing_version):
            raise PreflightError("Provide a valid bundle identifier and numeric marketing version.")
        if args.command == "next":
            project_build = parse_build(args.project_build)
            # Validate the CI arithmetic before using credentials.
            next_ci_build(project_build, args.run_number, args.run_attempt, latest=0)
        elif args.command in ("check", "status"):
            build = parse_build(args.build)

        inventory = AppStoreConnect().inventory(args.bundle_id, args.marketing_version)
        latest = inventory.latest
        if args.command == "next":
            print(next_ci_build(project_build, args.run_number, args.run_attempt, latest))
        elif args.command == "check":
            if latest >= build:
                raise PreflightError(f"Build {format_build(build)} must be greater than App Store Connect build {format_build(latest)}.")
        elif args.command == "status":
            print(inventory.status(build))
        else:
            print(format_build(latest) if latest else "0")
    except PreflightError as error:
        print(error, file=sys.stderr)
        return 1
    except urllib.error.HTTPError as error:
        print(f"App Store Connect lookup returned HTTP {error.code}.", file=sys.stderr)
        return 1
    except (OSError, ValueError, KeyError, TypeError):
        print("App Store Connect lookup failed. Check API-key access, connectivity and the response format.", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
