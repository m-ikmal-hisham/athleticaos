"""Offline checks for the guard. No AWS calls: boto3 is replaced by a fake.

Run: python3 -I infra/rds-autostart-guard/test_lambda_function.py
"""
import importlib.util
import pathlib
import sys
import types
import unittest
from unittest import mock

ARN = "arn:aws:rds:ap-southeast-5:000000000000:db:athleticaos-staging-db"
fake_rds = mock.MagicMock()
sys.modules["boto3"] = types.SimpleNamespace(client=lambda name: fake_rds)
spec = importlib.util.spec_from_file_location(
    "guard", pathlib.Path(__file__).with_name("lambda_function.py"))
guard = importlib.util.module_from_spec(spec)
spec.loader.exec_module(guard)


def event(event_id):
    return {"detail": {"EventID": event_id, "SourceIdentifier": "athleticaos-staging-db", "SourceArn": ARN}}


class GuardTest(unittest.TestCase):
    def setUp(self):
        fake_rds.reset_mock()

    def test_auto_start_tags_instance(self):
        self.assertEqual(guard.handler(event("RDS-EVENT-0154"), None), {"action": "tagged"})
        fake_rds.add_tags_to_resource.assert_called_once()
        fake_rds.stop_db_instance.assert_not_called()

    def test_manual_start_is_left_running(self):
        fake_rds.list_tags_for_resource.return_value = {"TagList": []}
        self.assertEqual(guard.handler(event("RDS-EVENT-0088"), None)["action"], "none (manual start)")
        fake_rds.stop_db_instance.assert_not_called()

    def test_started_after_auto_start_is_stopped_and_untagged(self):
        fake_rds.list_tags_for_resource.return_value = {"TagList": [{"Key": "AutoRestartGuard", "Value": "pending"}]}
        self.assertEqual(guard.handler(event("RDS-EVENT-0088"), None), {"action": "stopped"})
        fake_rds.stop_db_instance.assert_called_once_with(DBInstanceIdentifier="athleticaos-staging-db")
        fake_rds.remove_tags_from_resource.assert_called_once()

    def test_other_events_ignored(self):
        self.assertEqual(guard.handler(event("RDS-EVENT-0004"), None), {"action": "ignored"})
        fake_rds.stop_db_instance.assert_not_called()


if __name__ == "__main__":
    unittest.main()
