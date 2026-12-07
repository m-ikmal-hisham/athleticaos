"""Keep athleticaos-staging-db stopped when AWS auto-starts it after 7 days.

AWS auto-starts a stopped RDS instance after 7 days and emits RDS-EVENT-0154.
Manual starts do NOT emit 0154, so they are left alone.

Flow:
  RDS-EVENT-0154 (auto-start begun)  -> tag instance AutoRestartGuard=pending
  RDS-EVENT-0088 (instance started)  -> if tagged pending: stop it, remove tag
"""
import boto3

rds = boto3.client("rds")
TAG = "AutoRestartGuard"


def handler(event, context):
    d = event.get("detail", {})
    event_id = d.get("EventID")
    db_id = d.get("SourceIdentifier")
    arn = d.get("SourceArn")
    print(f"{event_id} for {db_id}")

    if event_id == "RDS-EVENT-0154":
        rds.add_tags_to_resource(ResourceName=arn, Tags=[{"Key": TAG, "Value": "pending"}])
        return {"action": "tagged"}

    if event_id == "RDS-EVENT-0088":
        tags = {t["Key"]: t["Value"] for t in rds.list_tags_for_resource(ResourceName=arn)["TagList"]}
        if tags.get(TAG) != "pending":
            return {"action": "none (manual start)"}
        rds.stop_db_instance(DBInstanceIdentifier=db_id)
        rds.remove_tags_from_resource(ResourceName=arn, TagKeys=[TAG])
        return {"action": "stopped"}

    return {"action": "ignored"}
