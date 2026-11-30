"""Staging-only nightly stop. No credentials or application configuration are read."""
import json
import os

import boto3

REGION = "ap-southeast-5"
INSTANCE = "i-0723625b6c7ca52bf"
DATABASE = "athleticaos-staging-db"


def handler(event, context):
    if os.environ.get("AWS_REGION") != REGION:
        raise ValueError("Unexpected region; staging stop refused")
    dry_run = event.get("dry_run", True)
    if not isinstance(dry_run, bool):
        raise ValueError("dry_run must be a boolean")
    ec2 = boto3.client("ec2", region_name=REGION)
    rds = boto3.client("rds", region_name=REGION)
    result = {"dry_run": dry_run}
    errors = []
    # Try both independently, so a transient failure cannot leave the other running.
    try:
        reservations = ec2.describe_instances(InstanceIds=[INSTANCE])["Reservations"]
        instances = [i for r in reservations for i in r["Instances"]]
        if len(instances) != 1 or instances[0]["InstanceId"] != INSTANCE:
            raise ValueError("Unexpected staging EC2 response")
        state = instances[0]["State"]["Name"]
        result["ec2_state"] = state
        if state == "running" and not dry_run:
            ec2.stop_instances(InstanceIds=[INSTANCE])
        result["ec2_stop_requested"] = state == "running" and not dry_run
        if state not in ("running", "stopped", "stopping"):
            errors.append("ec2:transitional-state")
    except Exception as exc:
        errors.append("ec2:" + type(exc).__name__)
    try:
        databases = rds.describe_db_instances(DBInstanceIdentifier=DATABASE)["DBInstances"]
        if len(databases) != 1 or databases[0]["DBInstanceIdentifier"] != DATABASE:
            raise ValueError("Unexpected staging RDS response")
        state = databases[0]["DBInstanceStatus"]
        result["rds_state"] = state
        if state == "available" and not dry_run:
            rds.stop_db_instance(DBInstanceIdentifier=DATABASE)
        result["rds_stop_requested"] = state == "available" and not dry_run
        if state not in ("available", "stopped", "stopping"):
            errors.append("rds:transitional-state")
    except Exception as exc:
        errors.append("rds:" + type(exc).__name__)
    print(json.dumps(result))
    if errors:
        # Sanitised summary: never log AWS exception bodies or application secrets.
        raise RuntimeError("Staging stop incomplete: " + ",".join(errors))
    return result
