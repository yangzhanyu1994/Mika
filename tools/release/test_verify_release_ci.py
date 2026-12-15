"""Offline checks for the release CI gate (no secrets or GitHub access)."""
import unittest
from verify_release_ci import REQUIRED, green


class ReleaseGateTests(unittest.TestCase):
    def setUp(self):
        self.sha = "a" * 40
        self.run = dict(head_sha=self.sha, head_branch="main", event="push",
                        status="completed", conclusion="success")
        self.jobs = [dict(name=name, status="completed", conclusion="success") for name in REQUIRED]

    def test_only_exact_main_push_passes(self):
        self.assertTrue(green(self.run, self.jobs, self.sha))
        for field, value in (
            ("head_sha", "b" * 40), ("head_branch", "other"), ("event", "pull_request"),
            ("status", "queued"), ("conclusion", "cancelled"), ("conclusion", "failure"),
        ):
            with self.subTest(field=field, value=value):
                self.assertFalse(green({**self.run, field: value}, self.jobs, self.sha))

    def test_every_required_job_must_pass_exactly_once(self):
        self.assertFalse(green(self.run, self.jobs[1:], self.sha))
        self.assertFalse(green(self.run, self.jobs + self.jobs[:1], self.sha))
        for result in ("skipped", "cancelled", "failure", None):
            jobs = [{**self.jobs[0], "conclusion": result}, *self.jobs[1:]]
            self.assertFalse(green(self.run, jobs, self.sha))


if __name__ == "__main__":
    unittest.main()
