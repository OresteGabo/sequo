import argparse
import copy
from pathlib import Path
import sys
import unittest
from unittest.mock import patch

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

from distribute_testflight_build import ApiError, distribute, wait_for_build
from testflight_builds import PreflightError


BUNDLE_ID = "dev.orestegabo.sequo.Sequo"


def record(identifier, **attributes):
    return {"id": identifier, "attributes": attributes}


class AppStoreStub:
    def __init__(self):
        self.build = record("build-14", version="14", processingState="VALID", expired=False,
                            buildAudienceType="APP_STORE_ELIGIBLE")
        self.groups = [
            record("friends", isInternalGroup=False, publicLinkEnabled=True),
            record("named-testers", isInternalGroup=False, publicLinkEnabled=False),
            record("internal", isInternalGroup=True),
        ]
        self.membership = {group["id"]: set() for group in self.groups}
        self.external_state = "READY_FOR_BETA_SUBMISSION"
        self.auto_notify = False
        self.review_state = None
        self.notes = []
        self.description = "External beta"
        self.review_contact = record(
            "contact", contactFirstName="Beta", contactLastName="Review",
            contactEmail="beta@example.test", contactPhone="+10123456789",
        )
        self.changes = []
        self.paths = []
        self.fail_group = None

    def entries(self, path, filters):
        self.paths.append(path)
        root = "/v1/apps/sequo"
        if path == "/v1/apps":
            assert filters["filter[bundleId]"] == BUNDLE_ID
            return [record("sequo", bundleId=BUNDLE_ID)]
        if path == f"{root}/betaGroups":
            return copy.deepcopy(self.groups)
        if path == "/v1/builds":
            assert filters["filter[app]"] == "sequo"
            assert filters["filter[preReleaseVersion.platform]"] == "IOS"
            assert filters["filter[preReleaseVersion.version]"] == "1.0"
            assert "14" in filters["filter[version]"].split(",")
            return [copy.deepcopy(self.build)] if self.build else []
        if path == "/v1/builds/build-14/betaBuildLocalizations":
            return copy.deepcopy(self.notes)
        if path == f"{root}/betaAppLocalizations":
            return [record("english", locale="en-US", description=self.description)]
        if path == "/v1/betaAppReviewSubmissions":
            assert filters["filter[build]"] == "build-14"
            return [record("submission", betaReviewState=self.review_state)] if self.review_state else []
        if path.startswith("/v1/betaGroups/") and path.endswith("/relationships/builds"):
            return [{"id": build_id} for build_id in self.membership[path.split("/")[3]]]
        raise AssertionError(path)

    def request(self, method, path, payload=None):
        self.paths.append(path)
        if method == "GET":
            if path == "/v1/builds/build-14/buildBetaDetail":
                return {"data": record("detail-14", externalBuildState=self.external_state,
                                       autoNotifyEnabled=self.auto_notify)}
            if path.startswith("/v1/apps/sequo/betaAppReviewDetail?"):
                return {"data": self.review_contact}
            raise AssertionError(path)
        self.changes.append((method, path))
        data = payload["data"]
        if path == "/v1/betaBuildLocalizations":
            assert data["relationships"]["build"]["data"] == {"type": "builds", "id": "build-14"}
            self.notes.append(record("note", **data["attributes"]))
        elif path == "/v1/betaBuildLocalizations/note":
            self.notes[0]["attributes"].update(data["attributes"])
        elif path == "/v1/buildBetaDetails/detail-14":
            self.auto_notify = data["attributes"]["autoNotifyEnabled"]
        elif path.startswith("/v1/betaGroups/") and path.endswith("/relationships/builds"):
            group_id = path.split("/")[3]
            if self.fail_group == group_id:
                raise ApiError(403)
            assert self.auto_notify
            assert data == [{"type": "builds", "id": "build-14"}]
            self.membership[group_id].add(data[0]["id"])
        elif path == "/v1/betaAppReviewSubmissions":
            assert self.membership["friends"] == {"build-14"}
            assert data["relationships"]["build"]["data"]["id"] == "build-14"
            self.review_state = "WAITING_FOR_REVIEW"
            self.external_state = "WAITING_FOR_BETA_REVIEW"
            return {"data": record("submission", betaReviewState=self.review_state)}
        else:
            raise AssertionError(path)
        return {}


class DistributionTests(unittest.TestCase):
    def setUp(self):
        self.client = AppStoreStub()
        self.args = argparse.Namespace(
            bundle_id=BUNDLE_ID, marketing_version="1.0", build="14.0.0",
            group_id=["friends", "named-testers"], locale="en-US",
            what_to_test="Check orders and notifications.", timeout_seconds=0, poll_seconds=1,
        )

    def distribute(self):
        return distribute(self.client, self.args)

    def test_exact_build_is_assigned_notified_and_submitted_once(self):
        self.assertEqual(self.distribute(), "WAITING_FOR_REVIEW")
        self.assertEqual(self.client.membership, {
            "friends": {"build-14"}, "named-testers": {"build-14"}, "internal": set(),
        })
        self.assertEqual(self.client.notes[0]["attributes"]["whatsNew"], self.args.what_to_test)
        self.assertEqual(self.client.changes[1], ("PATCH", "/v1/buildBetaDetails/detail-14"))
        self.assertEqual(self.client.changes[-1], ("POST", "/v1/betaAppReviewSubmissions"))
        self.client.changes.clear()
        self.assertEqual(self.distribute(), "WAITING_FOR_BETA_REVIEW")
        self.assertEqual(self.client.changes, [])

    def test_ready_build_retains_existing_notes_without_review_write(self):
        self.client.external_state = "IN_BETA_TESTING"
        self.client.notes = [record("note", locale="en-US", whatsNew="Existing release notes")]
        self.assertEqual(self.distribute(), "IN_BETA_TESTING")
        self.assertEqual(self.client.notes[0]["attributes"]["whatsNew"], "Existing release notes")
        self.assertNotIn(("POST", "/v1/betaAppReviewSubmissions"), self.client.changes)

    def test_partial_assignment_retries_only_missing_group(self):
        self.client.fail_group = "named-testers"
        with self.assertRaisesRegex(ApiError, "403"):
            self.distribute()
        self.client.fail_group = None
        self.client.changes.clear()
        self.assertEqual(self.distribute(), "WAITING_FOR_REVIEW")
        self.assertEqual(self.client.changes, [
            ("POST", "/v1/betaGroups/named-testers/relationships/builds"),
            ("POST", "/v1/betaAppReviewSubmissions"),
        ])

    def test_submission_race_reads_back_independently(self):
        request = self.client.request

        def other_runner_submits(method, path, payload=None):
            if (method, path) == ("POST", "/v1/betaAppReviewSubmissions"):
                self.client.review_state = "WAITING_FOR_REVIEW"
                raise ApiError(409)
            return request(method, path, payload)

        with patch.object(self.client, "request", side_effect=other_runner_submits):
            self.assertEqual(self.distribute(), "WAITING_FOR_REVIEW")

    def test_existing_review_submission_prevents_duplicate_post(self):
        self.client.review_state = "IN_REVIEW"
        self.assertEqual(self.distribute(), "IN_REVIEW")
        self.assertNotIn(("POST", "/v1/betaAppReviewSubmissions"), self.client.changes)

    def test_empty_note_is_filled(self):
        self.client.notes = [record("note", locale="en-US", whatsNew=" ")]
        self.distribute()
        self.assertIn(("PATCH", "/v1/betaBuildLocalizations/note"), self.client.changes)

    def test_internal_and_unknown_groups_are_rejected_before_writes(self):
        for group_id in ("internal", "missing"):
            with self.subTest(group=group_id):
                self.args.group_id = ["friends", group_id]
                with self.assertRaisesRegex(PreflightError, "is not an external group"):
                    self.distribute()
        self.assertEqual(self.client.changes, [])

    def test_wrong_or_internal_only_build_does_not_change_anything(self):
        self.client.build["attributes"]["version"] = "15"
        with self.assertRaisesRegex(PreflightError, "exact build is still processing"):
            self.distribute()
        self.client.build["attributes"].update(version="14", buildAudienceType="INTERNAL_ONLY")
        with self.assertRaisesRegex(PreflightError, "uploaded as internal only"):
            self.distribute()
        self.assertEqual(self.client.changes, [])

    def test_compliance_and_rejection_are_distinct_blockers(self):
        for state, reason in {
            "MISSING_EXPORT_COMPLIANCE": "requires an export compliance declaration",
            "IN_EXPORT_COMPLIANCE_REVIEW": "reviewing export compliance",
            "BETA_REJECTED": "Apple rejected this build",
        }.items():
            with self.subTest(state=state):
                self.client.external_state = state
                with self.assertRaisesRegex(PreflightError, reason):
                    self.distribute()
        self.assertEqual(self.client.changes, [])

    def test_missing_metadata_fails_before_changes(self):
        self.client.description = ""
        with self.assertRaisesRegex(PreflightError, "beta descriptions"):
            self.distribute()
        self.client.review_contact = None
        with self.assertRaisesRegex(PreflightError, "contact information"):
            self.distribute()
        self.assertEqual(self.client.changes, [])

    def test_waits_until_apple_finishes_processing(self):
        self.client.external_state = "PROCESSING"

        def finish_processing(interval):
            self.client.external_state = "READY_FOR_BETA_SUBMISSION"

        with patch("distribute_testflight_build.time.sleep", side_effect=finish_processing) as sleep:
            build_id, detail = wait_for_build(self.client, "sequo", "1.0", "14", 10, 1)
        self.assertEqual(build_id, "build-14")
        self.assertEqual(detail["attributes"]["externalBuildState"], "READY_FOR_BETA_SUBMISSION")
        sleep.assert_called_once_with(1)


if __name__ == "__main__":
    unittest.main()
