"""Offline regression checks. Never connects to AWS."""
import importlib.util
import json
import os
from pathlib import Path
import sys
import types
import unittest
from unittest.mock import Mock, patch

ROOT = Path(__file__).parent


def load(name, file):
    spec = importlib.util.spec_from_file_location(name, ROOT / file)
    module = importlib.util.module_from_spec(spec)
    with patch.dict(sys.modules, {"boto3": types.SimpleNamespace(client=Mock())}):
        spec.loader.exec_module(module)
    return module


stop = load("stop_staging", "stop_staging.py")
startup = load("start_staging", "start_staging.py")


class ScheduleTests(unittest.TestCase):
    def setUp(self):
        self.ec2, self.rds = Mock(), Mock()
        self.ec2.describe_instances.return_value = {"Reservations": [{"Instances": [{"InstanceId": stop.INSTANCE, "State": {"Name": "running"}}]}]}
        self.rds.describe_db_instances.return_value = {"DBInstances": [{"DBInstanceIdentifier": stop.DATABASE, "DBInstanceStatus": "available"}]}
        self.env = patch.dict(os.environ, {"AWS_REGION": stop.REGION})
        self.env.start()
        self.clients = patch.object(stop.boto3, "client", side_effect=lambda service, **kwargs: {"ec2": self.ec2, "rds": self.rds}[service])
        self.clients.start()
        self.addCleanup(self.env.stop)
        self.addCleanup(self.clients.stop)

    def test_default_is_dry_run(self):
        self.assertTrue(stop.handler({}, None)["dry_run"])
        self.ec2.stop_instances.assert_not_called()
        self.rds.stop_db_instance.assert_not_called()

    def test_stops_exact_staging_ids(self):
        stop.handler({"dry_run": False}, None)
        self.ec2.stop_instances.assert_called_once_with(InstanceIds=[stop.INSTANCE])
        self.rds.stop_db_instance.assert_called_once_with(DBInstanceIdentifier=stop.DATABASE)

    def test_already_stopped_is_successful_noop(self):
        self.ec2.describe_instances.return_value["Reservations"][0]["Instances"][0]["State"]["Name"] = "stopped"
        self.rds.describe_db_instances.return_value["DBInstances"][0]["DBInstanceStatus"] = "stopped"
        stop.handler({"dry_run": False}, None)
        self.ec2.stop_instances.assert_not_called()
        self.rds.stop_db_instance.assert_not_called()

    def test_ec2_failure_does_not_leave_rds_running(self):
        self.ec2.stop_instances.side_effect = RuntimeError("sensitive-provider-detail")
        with self.assertRaises(RuntimeError) as raised:
            stop.handler({"dry_run": False}, None)
        self.assertNotIn("sensitive-provider-detail", str(raised.exception))
        self.rds.stop_db_instance.assert_called_once()

    def test_unexpected_instance_never_receives_stop(self):
        self.ec2.describe_instances.return_value["Reservations"][0]["Instances"][0]["InstanceId"] = "not-staging"
        with self.assertRaises(RuntimeError):
            stop.handler({"dry_run": False}, None)
        self.ec2.stop_instances.assert_not_called()

    def test_starting_rds_reports_retryable_failure(self):
        self.rds.describe_db_instances.return_value["DBInstances"][0]["DBInstanceStatus"] = "starting"
        with self.assertRaises(RuntimeError):
            stop.handler({"dry_run": False}, None)
        self.rds.stop_db_instance.assert_not_called()

    def test_wrong_region_and_invalid_dry_run_refused(self):
        with patch.dict(os.environ, {"AWS_REGION": "wrong-region"}):
            with self.assertRaises(ValueError): stop.handler({"dry_run": False}, None)
        with self.assertRaises(ValueError): stop.handler({"dry_run": "false"}, None)
        self.ec2.stop_instances.assert_not_called()
        self.rds.stop_db_instance.assert_not_called()

    def test_manual_start_waits_for_database_before_ec2(self):
        calls = []
        def fake(service, action, *args):
            calls.append(action)
            return {"get-caller-identity": {"Account": startup.ACCOUNT},
                    "describe-db-instances": {"DBInstances": [{"DBInstanceStatus": "stopped"}]},
                    "describe-instances": {"Reservations": [{"Instances": [{"State": {"Name": "stopped"}}]}]},
                    "send-command": {"Command": {"CommandId": "synthetic"}}}.get(action, {})
        with patch.object(startup, "aws", side_effect=fake), patch.object(startup, "wait") as wait:
            startup.start()
        self.assertLess(calls.index("start-db-instance"), calls.index("start-instances"))
        self.assertEqual(wait.call_args_list[0].args[0], "Staging RDS")
        self.assertEqual(wait.call_args_list[-1].args[0], "Staging backend health")

    def test_manual_start_wrong_account_refused(self):
        with patch.object(startup, "aws", return_value={"Account": "wrong"}) as aws:
            with self.assertRaises(RuntimeError): startup.start()
            self.assertEqual(aws.call_count, 1)

    def test_schedule_and_write_permissions_are_staging_only(self):
        t = json.loads((ROOT / "template.json").read_text())
        schedule = t["Resources"]["NightlyStop"]["Properties"]
        self.assertEqual(schedule["ScheduleExpression"], "cron(0 23 * * ? *)")
        self.assertEqual(schedule["ScheduleExpressionTimezone"], "Asia/Kuala_Lumpur")
        statements = t["Resources"]["StopRole"]["Properties"]["Policies"][0]["PolicyDocument"]["Statement"]
        for statement in statements:
            if statement["Resource"] == "*":
                self.assertEqual(statement["Action"], "ec2:DescribeInstances")
        text = json.dumps(t)
        self.assertNotIn("i-05ce2e3bce4766b49", text)
        self.assertNotIn("athleticaos-prod-db", text)
        self.assertNotIn("StartInstances", text)
        self.assertNotIn("DeleteDB", text)


if __name__ == "__main__":
    unittest.main()
