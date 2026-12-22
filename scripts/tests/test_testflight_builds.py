import contextlib
import io
import os
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest
from unittest.mock import patch

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

from testflight_builds import AppStoreConnect, PreflightError


class AppStoreConnectAuthenticationTests(unittest.TestCase):
    def setUp(self):
        directory = tempfile.TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        key_path = Path(directory.name) / "fixture.p8"
        key_path.touch(mode=0o600)
        environment = patch.dict(os.environ, {
            "ASC_KEY_ID": "fixture-key",
            "ASC_ISSUER_ID": "fixture-issuer",
            "ASC_KEY_PATH": str(key_path),
        })
        environment.start()
        self.addCleanup(environment.stop)
        self.token = "eyJfixture.payload.signature"
        self.timeout = subprocess.TimeoutExpired("synthetic altool invocation", 60, output=self.token)

    def test_authentication_recovers_from_one_timeout(self):
        diagnostics = io.StringIO()
        with patch("testflight_builds.subprocess.check_output", side_effect=[self.timeout, self.token]) as run:
            with contextlib.redirect_stderr(diagnostics):
                self.assertEqual(self.token, AppStoreConnect.generate_jwt())

        self.assertEqual([60, 60], [call.kwargs["timeout"] for call in run.call_args_list])
        self.assertEqual("App Store Connect authentication timed out. Retrying once.\n", diagnostics.getvalue())

    def test_two_timeouts_stop_with_a_sanitized_error(self):
        diagnostics = io.StringIO()
        with patch("testflight_builds.subprocess.check_output", side_effect=self.timeout) as run:
            with contextlib.redirect_stderr(diagnostics), self.assertRaises(PreflightError) as failure:
                AppStoreConnect.generate_jwt()

        self.assertEqual(2, run.call_count)
        self.assertEqual("App Store Connect authentication timed out twice.", str(failure.exception))
        self.assertTrue(failure.exception.__suppress_context__)
        self.assertNotIn(self.token, diagnostics.getvalue())

    def test_non_timeout_authentication_errors_are_not_retried(self):
        error = subprocess.CalledProcessError(1, "synthetic altool invocation", output=self.token)
        with patch("testflight_builds.subprocess.check_output", side_effect=error) as run:
            with self.assertRaises(PreflightError) as failure:
                AppStoreConnect.generate_jwt()

        self.assertEqual(1, run.call_count)
        self.assertEqual("Could not generate an App Store Connect JWT with altool.", str(failure.exception))
        self.assertTrue(failure.exception.__suppress_context__)
