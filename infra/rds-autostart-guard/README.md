# Staging RDS auto-start guard

Owner-approved behaviour: `athleticaos-staging-db` starts **only when someone starts it**. AWS automatically starts a stopped RDS instance after 7 days; this guard stops it again as soon as it is available. Deployed 2 Dec 2026. Works alongside `infra/staging-schedule` (manual start + 23:00 nightly stop).

## How it works

| AWS event | Meaning | Guard action |
|---|---|---|
| `RDS-EVENT-0154` | AWS is starting the instance because it has been stopped for 7 days | Tags it `AutoRestartGuard=pending` |
| `RDS-EVENT-0088` | Instance has started | If tagged: stop it and remove the tag. If not tagged (a manual start, e.g. `start_staging.py start`): do nothing |

Parts: one Lambda, one EventBridge rule (both named `athleticaos-staging-rds-autostart-guard`, ap-southeast-5) and an IAM role that may only stop/tag this one staging database and write its own logs. Production is never touched. Cost: effectively $0.

## Owner deployment (already deployed; re-run after changing the code)

```bash
/Users/futureflash/Developer/athleticaos/infra/rds-autostart-guard/deploy.sh
```

## Offline checks

```bash
python3 -I /Users/futureflash/Developer/athleticaos/infra/rds-autostart-guard/test_lambda_function.py
```

## Check that it worked after an automatic start

```bash
aws rds describe-events --region ap-southeast-5 --source-type db-instance --source-identifier athleticaos-staging-db --duration 1440 --query 'Events[].[Date,Message]' --output text
```

```bash
aws logs tail /aws/lambda/athleticaos-staging-rds-autostart-guard --region ap-southeast-5 --since 1d
```

## Remove

Delete the EventBridge rule (remove its target first), the Lambda function and the IAM role of the same name.
