# Staging nightly stop

Owner-approved behaviour: manual startup only; stop staging every day at23:00 Malaysia time. No automatic startup. No production permissions. Does not delete EC2, RDS, disks, IPs, backups or data.

## Owner deployment

Run from the project terminal after `aws login`. This creates a CloudFormation stack containing Lambda, its log group (14-day retention), two narrowly scoped IAM roles, asynchronous retry settings and one EventBridge Scheduler schedule. It does not immediately stop staging; the first stop occurs at the next23:00 cutoff.

```bash
aws cloudformation deploy \
  --region ap-southeast-5 \
  --stack-name athleticaos-staging-nightly-stop \
  --template-file /Users/futureflash/Developer/athleticaos/infra/staging-schedule/template.json \
  --capabilities CAPABILITY_IAM \
  --parameter-overrides ScheduleState=ENABLED
```

After the command succeeds, tell Codex so it can check the deployed configuration read-only. Inspect CloudFormation stack status CREATE_COMPLETE/UPDATE_COMPLETE, EventBridge Scheduler `athleticaos-staging-nightly-stop` (cron0 23 daily, Asia/Kuala_Lumpur, ENABLED), Lambda of the same name, and its CloudWatch logs. The schedule has no flexible time window, but invocation is not guaranteed at the exact second.

## Manual startup

```bash
python3 /Users/futureflash/Developer/athleticaos/infra/staging-schedule/start_staging.py start
```

This checks the AWS account, starts RDS first and waits for availability, then starts EC2, waits for SSM, starts the existing backend container and checks health. It may take tens of minutes when RDS is stopped. The script prints only status messages; no secrets or application logs. It does not deploy a new image. Keep the existing backend container and named upload volume.

Read current staging status without starting anything:

```bash
python3 /Users/futureflash/Developer/athleticaos/infra/staging-schedule/start_staging.py status
```

## Late testing / deployments

The stop is a hard cutoff; it does not detect testers, requests or an active GitHub deployment. Before a staging deployment, start staging manually and wait for ready. If testing/deploying across23:00, temporarily disable the schedule with the same CloudFormation deployment command, changing `ScheduleState=ENABLED` to `ScheduleState=DISABLED`. Re-enable after the session. Disabling does not restart stopped resources. Existing staging CI is intentionally not modified to auto-start resources.

## Billing and backups

Stopped EC2/RDS compute avoids instance-hour charges. EBS, database storage, retained Elastic IP and eligible backup storage still cost money. RDS automatically restarts after7 days stopped; the next nightly invocation stops it again when available, so some compute hours may accrue. This is not an hourly idle detector or a guarantee of zero idle compute. Automated RDS backups are not produced while stopped. Production and its backups are unaffected.

The handler skips already-stopped resources, reports transitional/error states for Lambda retries, and attempts EC2/RDS independently. Scheduler retries submission failures; Lambda retries handler failures separately. Retries are bounded, so check CloudWatch after failures/maintenance rather than assuming an eventual stop is guaranteed. No email alert is configured.

## Validation / maintenance

```bash
python3 /Users/futureflash/Developer/athleticaos/infra/staging-schedule/build_template.py
python3 -m unittest discover -s /Users/futureflash/Developer/athleticaos/infra/staging-schedule -p 'test_*.py'
aws cloudformation validate-template --region ap-southeast-5 --template-body file:///Users/futureflash/Developer/athleticaos/infra/staging-schedule/template.json
```

10 offline regression tests cover dry-run default, exact staging targets, already-stopped behaviour, partial failures, unexpected resource/region/account guards, transient RDS status, startup ordering and scheduler/IAM configuration. AWS validate-template checks template structure, not a real deployment. No live start/stop has been tested or executed by Codex.

To test Lambda safely after deployment, use its Test action with `{"dry_run":true}`; it reads state but does not stop resources. Do not use `false` unless intentionally shutting staging down.
