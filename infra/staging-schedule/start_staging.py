"""Owner-run manual staging startup; uses the existing AWS CLI login."""
import argparse
import json
import subprocess
import time

REGION = "ap-southeast-5"
ACCOUNT = "834517082662"
INSTANCE = "i-0723625b6c7ca52bf"
DATABASE = "athleticaos-staging-db"


def aws(service, action, *args):
    result = subprocess.run(["aws", service, action, "--region", REGION, "--output", "json", *args],
                            text=True, capture_output=True)
    if result.returncode:
        raise RuntimeError(f"AWS {service} {action} failed; check login, permissions and resource state.")
    return json.loads(result.stdout or "{}")


def wait(label, read, ready, timeout=2400):
    deadline = time.monotonic() + timeout
    while time.monotonic() < deadline:
        state = read()
        print(f"{label}: {state}", flush=True)
        if state in ready:
            return state
        if state in {"failed", "terminated", "shutting-down", "incompatible-restore"}:
            raise RuntimeError(f"{label} cannot start from {state}")
        time.sleep(15)
    raise TimeoutError(f"Timed out waiting for {label}; check AWS console. No resources were deleted.")


def db_state():
    return aws("rds", "describe-db-instances", "--db-instance-identifier", DATABASE)["DBInstances"][0]["DBInstanceStatus"]


def ec2_state():
    return aws("ec2", "describe-instances", "--instance-ids", INSTANCE)["Reservations"][0]["Instances"][0]["State"]["Name"]


def start():
    if aws("sts", "get-caller-identity")["Account"] != ACCOUNT:
        raise RuntimeError("Unexpected AWS account; refusing startup")
    state = db_state()
    if state == "stopping":
        wait("Staging RDS", db_state, {"stopped"})
        state = "stopped"
    if state == "stopped":
        aws("rds", "start-db-instance", "--db-instance-identifier", DATABASE)
    wait("Staging RDS", db_state, {"available"})
    state = ec2_state()
    if state == "stopping":
        wait("Staging EC2", ec2_state, {"stopped"}, 600)
        state = "stopped"
    if state == "stopped":
        aws("ec2", "start-instances", "--instance-ids", INSTANCE)
    wait("Staging EC2", ec2_state, {"running"}, 600)

    def online():
        rows = aws("ssm", "describe-instance-information", "--filters", f"Key=InstanceIds,Values={INSTANCE}")["InstanceInformationList"]
        return rows[0]["PingStatus"] if rows else "WaitingForSSM"

    wait("Staging management agent", online, {"Online"}, 600)
    commands = ["set -e", "docker start athleticaos-backend >/dev/null",
                "for i in $(seq 1 60); do if curl -fsS --max-time 4 http://localhost:8080/actuator/health >/dev/null 2>&1; then echo STAGING_READY; exit 0; fi; sleep 5; done; echo STAGING_NOT_READY; exit 1"]
    command = aws("ssm", "send-command", "--instance-ids", INSTANCE,
                  "--document-name", "AWS-RunShellScript", "--parameters", json.dumps({"commands": commands}))["Command"]["CommandId"]

    def command_state():
        rows = aws("ssm", "list-command-invocations", "--command-id", command, "--instance-id", INSTANCE)["CommandInvocations"]
        state = rows[0]["Status"] if rows else "Pending"
        if state in {"Failed", "Cancelled", "TimedOut"}:
            raise RuntimeError("Staging health check failed; inspect the SSM command in AWS. No application logs were printed.")
        return state

    wait("Staging backend health", command_state, {"Success"}, 600)
    print("Staging ready: https://staging.athleticaos.com (nightly stop23:00 MYT)")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("action", choices=["status", "start"])
    args = parser.parse_args()
    if args.action == "start":
        start()
    else:
        print(json.dumps({"staging_ec2": ec2_state(), "staging_rds": db_state()}))
