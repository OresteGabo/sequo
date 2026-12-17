#!/usr/bin/env python3
"""Assign an uploaded iOS build to configured external TestFlight groups."""

from __future__ import annotations

import argparse
import json
import re
import sys
import time
import urllib.error
import urllib.parse
import urllib.request

from testflight_builds import ASC_ORIGIN, AppStoreConnect, PreflightError, format_build, parse_build


IDENTIFIER = re.compile(r"[A-Za-z0-9-]+")
NEEDS_REVIEW = "READY_FOR_BETA_SUBMISSION"
PENDING = {"WAITING_FOR_BETA_REVIEW", "IN_BETA_REVIEW"}
READY = {"READY_FOR_BETA_TESTING", "BETA_APPROVED", "IN_BETA_TESTING"}
BLOCKED = {
    "MISSING_EXPORT_COMPLIANCE": "Apple requires an export compliance declaration in App Store Connect.",
    "IN_EXPORT_COMPLIANCE_REVIEW": "Apple is reviewing export compliance. Retry distribution after that review completes.",
    "BETA_REJECTED": "Apple rejected this build for external TestFlight. Review the rejection in App Store Connect.",
    "PROCESSING_EXCEPTION": "Apple could not process this build. Check the build in App Store Connect.",
    "EXPIRED": "This build expired in TestFlight.",
    "NOT_APPLICABLE": "This build cannot be distributed to external TestFlight groups.",
}


class ApiError(PreflightError):
    def __init__(self, status: int, code: str | None = None):
        self.status = status
        suffix = f" ({code})" if code else ""
        super().__init__(f"App Store Connect returned HTTP {status}{suffix}.")


class DistributionClient(AppStoreConnect):
    def request(self, method: str, path: str, payload: dict | None = None) -> dict:
        data = json.dumps(payload).encode() if payload is not None else None
        request = urllib.request.Request(
            f"{ASC_ORIGIN}{path}", data=data, method=method,
            headers={"Authorization": f"Bearer {self.token}", "Content-Type": "application/json"},
        )
        try:
            with self.opener.open(request, timeout=20) as response:
                return {} if response.status == 204 else json.load(response)
        except urllib.error.HTTPError as error:
            code = None
            try:
                code = json.load(error)["errors"][0]["code"]
            except (ValueError, KeyError, TypeError, IndexError):
                pass
            if not isinstance(code, str) or not re.fullmatch(r"[A-Z0-9_.-]{1,120}", code):
                code = None
            raise ApiError(error.code, code) from None


def resource_id(resource: dict) -> str:
    value = resource["id"]
    if not isinstance(value, str) or not IDENTIFIER.fullmatch(value):
        raise PreflightError("App Store Connect returned an invalid resource identifier.")
    return value


def linkage(kind: str, identifier: str) -> dict:
    return {"type": kind, "id": identifier}


def app_and_groups(client: DistributionClient, bundle_id: str, group_ids: list[str]) -> str:
    apps = list(client.entries("/v1/apps", {
        "filter[bundleId]": bundle_id,
        "fields[apps]": "bundleId",
    }))
    if len(apps) != 1 or apps[0]["attributes"]["bundleId"] != bundle_id:
        raise PreflightError(f"App Store Connect did not return exactly one app for {bundle_id}.")
    app_id = resource_id(apps[0])
    groups = {
        resource_id(group): group["attributes"]
        for group in client.entries(f"/v1/apps/{app_id}/betaGroups", {
            "fields[betaGroups]": "isInternalGroup",
        })
    }
    for group_id in group_ids:
        group = groups.get(group_id)
        if not group or group.get("isInternalGroup") is not False:
            raise PreflightError(f"Configured group {group_id} is not an external group for this app.")
    return app_id


def wait_for_build(
    client: DistributionClient, app_id: str, version: str, build: str, timeout: int, interval: int,
) -> tuple[str, dict]:
    requested = parse_build(build)
    # Include the equivalent CFBundleVersion forms with and without trailing zeroes.
    canonical = format_build(requested, full=True).split(".")
    variants = [build, ".".join(canonical)]
    if canonical[2] == "0":
        variants.append(".".join(canonical[:2]))
        if canonical[1] == "0":
            variants.append(canonical[0])
    deadline = time.monotonic() + timeout
    while True:
        candidates = list(client.entries("/v1/builds", {
            "filter[app]": app_id,
            "filter[preReleaseVersion.platform]": "IOS",
            "filter[preReleaseVersion.version]": version,
            "filter[version]": ",".join(dict.fromkeys(variants)),
            "fields[builds]": "version,expired,processingState,buildAudienceType",
        }))
        matches = [row for row in candidates if parse_build(row["attributes"]["version"]) == requested]
        if len(matches) > 1:
            raise PreflightError("The exact uploaded build could not be identified unambiguously.")
        if matches:
            row = matches[0]
            info = row["attributes"]
            if info.get("expired") is True:
                raise PreflightError(BLOCKED["EXPIRED"])
            if info.get("buildAudienceType") == "INTERNAL_ONLY":
                raise PreflightError("This build was uploaded as internal only. External TestFlight requires a new eligible build.")
            if info.get("processingState") == "VALID":
                if info.get("buildAudienceType") != "APP_STORE_ELIGIBLE":
                    raise PreflightError("App Store Connect did not confirm external eligibility for this build.")
                build_id = resource_id(row)
                try:
                    detail = beta_detail(client, build_id)
                except ApiError as error:
                    if error.status != 404:
                        raise
                else:
                    if detail["attributes"]["externalBuildState"] != "PROCESSING":
                        return build_id, detail
            elif info.get("processingState") != "PROCESSING":
                raise PreflightError("Apple could not process this build. Check the build in App Store Connect.")
        remaining = deadline - time.monotonic()
        if remaining <= 0:
            raise PreflightError("The exact build is still processing or has not appeared. Retry distribution for this build without uploading it again.")
        time.sleep(min(interval, remaining))


def beta_detail(client: DistributionClient, build_id: str) -> dict:
    return client.request("GET", f"/v1/builds/{build_id}/buildBetaDetail")["data"]


def check_state(state: str) -> None:
    if state in BLOCKED:
        raise PreflightError(BLOCKED[state])
    if state not in PENDING | READY | {NEEDS_REVIEW}:
        raise PreflightError("App Store Connect has not reported a distributable external testing state. Retry distribution for this exact build.")


def review_submissions(client: DistributionClient, build_id: str) -> set[str]:
    results = client.entries("/v1/betaAppReviewSubmissions", {
        "filter[build]": build_id,
        "fields[betaAppReviewSubmissions]": "betaReviewState",
    })
    states = {row["attributes"]["betaReviewState"] for row in results}
    if "REJECTED" in states:
        raise PreflightError(BLOCKED["BETA_REJECTED"])
    if states - {"WAITING_FOR_REVIEW", "IN_REVIEW", "APPROVED"}:
        raise PreflightError("App Store Connect returned an unrecognized Beta App Review state.")
    return states


def verify_review_metadata(client: DistributionClient, app_id: str, locale: str) -> None:
    fields = ("contactFirstName", "contactLastName", "contactPhone", "contactEmail")
    try:
        detail = client.request("GET", f"/v1/apps/{app_id}/betaAppReviewDetail?" + urllib.parse.urlencode({
            "fields[betaAppReviewDetails]": ",".join(fields),
        })).get("data")
    except ApiError as error:
        if error.status != 404:
            raise
        detail = None
    review = detail["attributes"] if detail else {}
    if not all((review.get(field) or "").strip() for field in fields):
        raise PreflightError("Complete the Beta App Review contact information in App Store Connect before retrying.")
    localizations = list(client.entries(f"/v1/apps/{app_id}/betaAppLocalizations", {
        "fields[betaAppLocalizations]": "description,locale",
    }))
    if (
        not any(row["attributes"]["locale"] == locale for row in localizations)
        or any(not (row["attributes"].get("description") or "").strip() for row in localizations)
    ):
        raise PreflightError("Complete the localized TestFlight beta descriptions in App Store Connect before retrying.")


def ensure_notes(client: DistributionClient, build_id: str, locale: str, notes: str) -> None:
    path = "/v1/betaBuildLocalizations"

    def localizations():
        return [
            row for row in client.entries(f"/v1/builds/{build_id}/betaBuildLocalizations", {
                "fields[betaBuildLocalizations]": "locale,whatsNew",
            }) if row["attributes"]["locale"] == locale
        ]

    rows = localizations()
    if len(rows) > 1:
        raise PreflightError(f"Multiple What to Test entries exist for {locale} on this build.")
    if rows:
        row = rows[0]
        if not (row["attributes"].get("whatsNew") or "").strip():
            note = linkage("betaBuildLocalizations", resource_id(row))
            client.request("PATCH", f"{path}/{note['id']}", {
                "data": {**note, "attributes": {"whatsNew": notes}},
            })
        return
    try:
        client.request("POST", path, {"data": {
            "type": "betaBuildLocalizations",
            "attributes": {"locale": locale, "whatsNew": notes},
            "relationships": {"build": {"data": linkage("builds", build_id)}},
        }})
    except ApiError as error:
        if error.status != 409 or not any(
            (row["attributes"].get("whatsNew") or "").strip() for row in localizations()
        ):
            raise


def group_has_build(client: DistributionClient, group_id: str, build_id: str) -> bool:
    path = f"/v1/betaGroups/{group_id}/relationships/builds"
    return any(resource_id(row) == build_id for row in client.entries(path, {}))


def ensure_group_build(client: DistributionClient, group_id: str, build_id: str) -> None:
    if group_has_build(client, group_id, build_id):
        return
    try:
        client.request("POST", f"/v1/betaGroups/{group_id}/relationships/builds", {
            "data": [linkage("builds", build_id)],
        })
    except ApiError as error:
        if error.status != 409 or not group_has_build(client, group_id, build_id):
            raise


def distribute(client: DistributionClient, args: argparse.Namespace) -> str:
    app_id = app_and_groups(client, args.bundle_id, args.group_id)
    build_id, detail = wait_for_build(
        client, app_id, args.marketing_version, args.build, args.timeout_seconds, args.poll_seconds,
    )
    state = detail["attributes"]["externalBuildState"]
    check_state(state)
    if state == NEEDS_REVIEW and not review_submissions(client, build_id):
        verify_review_metadata(client, app_id, args.locale)

    ensure_notes(client, build_id, args.locale, args.what_to_test)
    if detail["attributes"].get("autoNotifyEnabled") is not True:
        record = linkage("buildBetaDetails", resource_id(detail))
        client.request("PATCH", f"/v1/buildBetaDetails/{record['id']}", {
            "data": {**record, "attributes": {"autoNotifyEnabled": True}},
        })
    for group_id in args.group_id:
        ensure_group_build(client, group_id, build_id)

    detail = beta_detail(client, build_id)
    state = detail["attributes"]["externalBuildState"]
    check_state(state)
    if detail["attributes"].get("autoNotifyEnabled") is not True:
        raise PreflightError("Automatic TestFlight notifications could not be verified. Retry distribution for this build.")
    if any(not group_has_build(client, group_id, build_id) for group_id in args.group_id):
        raise PreflightError("TestFlight group assignment could not be verified. Retry distribution for this build.")
    if state != NEEDS_REVIEW:
        return state
    submissions = review_submissions(client, build_id)
    if not submissions:
        try:
            response = client.request("POST", "/v1/betaAppReviewSubmissions", {"data": {
                "type": "betaAppReviewSubmissions",
                "relationships": {"build": {"data": linkage("builds", build_id)}},
            }})
        except ApiError as error:
            if error.status != 409:
                raise
        else:
            submitted = response.get("data", {}).get("attributes", {}).get("betaReviewState")
            if submitted == "REJECTED":
                raise PreflightError(BLOCKED["BETA_REJECTED"])
            if submitted in {"WAITING_FOR_REVIEW", "IN_REVIEW", "APPROVED"}:
                return submitted
        submissions = review_submissions(client, build_id)
    for submitted in ("APPROVED", "IN_REVIEW", "WAITING_FOR_REVIEW"):
        if submitted in submissions:
            return submitted
    state = beta_detail(client, build_id)["attributes"]["externalBuildState"]
    check_state(state)
    if state != NEEDS_REVIEW:
        return state
    raise PreflightError("The Beta App Review submission could not be verified. Retry distribution for this build.")


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--bundle-id", required=True)
    parser.add_argument("--marketing-version", required=True)
    parser.add_argument("--build", required=True)
    parser.add_argument("--group-id", action="append", required=True)
    parser.add_argument("--locale", default="en-US")
    parser.add_argument("--what-to-test", required=True)
    parser.add_argument("--timeout-seconds", type=int, default=900)
    parser.add_argument("--poll-seconds", type=int, default=15)
    args = parser.parse_args(argv)
    args.group_id = list(dict.fromkeys(args.group_id))
    args.what_to_test = args.what_to_test.strip()

    try:
        parse_build(args.build)
        if not re.fullmatch(r"[A-Za-z0-9.-]+", args.bundle_id) or not re.fullmatch(r"[0-9]+(?:\.[0-9]+){0,2}", args.marketing_version):
            raise PreflightError("Provide a valid bundle identifier and numeric marketing version.")
        if not all(IDENTIFIER.fullmatch(group_id) for group_id in args.group_id):
            raise PreflightError("Provide App Store Connect group identifiers.")
        if not re.fullmatch(r"[A-Za-z0-9-]+", args.locale) or not args.what_to_test:
            raise PreflightError("Provide a TestFlight locale and nonempty What to Test notes.")
        if not 0 <= args.timeout_seconds <= 900 or args.poll_seconds <= 0:
            raise PreflightError("Set the processing timeout between 0 and 900 seconds and use a positive poll interval.")
        state = distribute(DistributionClient(), args)
    except PreflightError as error:
        print(error, file=sys.stderr)
        return 1
    except urllib.error.HTTPError as error:
        print(ApiError(error.code), file=sys.stderr)
        return 1
    except (OSError, ValueError, KeyError, TypeError):
        print("App Store Connect distribution failed. Check API-key access, connectivity and the response format before retrying this build.", file=sys.stderr)
        return 1

    print(f"TestFlight {args.marketing_version} ({args.build}) is assigned to {len(args.group_id)} external group(s). Apple status: {state}.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
