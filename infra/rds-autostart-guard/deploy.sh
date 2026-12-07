#!/usr/bin/env bash
# Deploys the staging RDS auto-start guard (ap-southeast-5). Safe to re-run.
# Owner-run after `aws login` as athleticaos-admin. Account ID is read from the
# current login, so nothing account-specific is stored in this public repo.
set -euo pipefail
R=ap-southeast-5
DB=athleticaos-staging-db
NAME=athleticaos-staging-rds-autostart-guard
ACCT=$(aws sts get-caller-identity --query Account --output text)
DB_ARN="arn:aws:rds:${R}:${ACCT}:db:${DB}"
cd "$(dirname "$0")"
WORK=$(mktemp -d); trap 'rm -rf "$WORK"' EXIT

# 1. IAM role: may only stop/tag THIS one database and write its own logs
aws iam create-role --role-name "$NAME" --assume-role-policy-document '{
 "Version":"2012-10-17","Statement":[{"Effect":"Allow","Principal":{"Service":"lambda.amazonaws.com"},"Action":"sts:AssumeRole"}]}' >/dev/null 2>&1 || true
aws iam put-role-policy --role-name "$NAME" --policy-name guard --policy-document "{
 \"Version\":\"2012-10-17\",\"Statement\":[
  {\"Effect\":\"Allow\",\"Action\":[\"rds:StopDBInstance\",\"rds:AddTagsToResource\",\"rds:RemoveTagsFromResource\",\"rds:ListTagsForResource\"],\"Resource\":\"${DB_ARN}\"},
  {\"Effect\":\"Allow\",\"Action\":[\"logs:CreateLogGroup\",\"logs:CreateLogStream\",\"logs:PutLogEvents\"],\"Resource\":\"arn:aws:logs:${R}:${ACCT}:*\"}]}"
sleep 10  # IAM propagation

# 2. Lambda
zip -q "$WORK/fn.zip" lambda_function.py
if aws lambda get-function --region "$R" --function-name "$NAME" >/dev/null 2>&1; then
  aws lambda update-function-code --region "$R" --function-name "$NAME" --zip-file "fileb://$WORK/fn.zip" >/dev/null
else
  aws lambda create-function --region "$R" --function-name "$NAME" --runtime python3.13 \
    --handler lambda_function.handler --role "arn:aws:iam::${ACCT}:role/${NAME}" \
    --timeout 30 --zip-file "fileb://$WORK/fn.zip" >/dev/null
fi

# 3. EventBridge rule: only events 0154 (auto-start) / 0088 (started) for the staging DB
aws events put-rule --region "$R" --name "$NAME" --event-pattern "{
 \"source\":[\"aws.rds\"],\"detail-type\":[\"RDS DB Instance Event\"],
 \"detail\":{\"SourceIdentifier\":[\"${DB}\"],\"EventID\":[\"RDS-EVENT-0154\",\"RDS-EVENT-0088\"]}}" >/dev/null
aws lambda add-permission --region "$R" --function-name "$NAME" --statement-id eventbridge \
  --action lambda:InvokeFunction --principal events.amazonaws.com \
  --source-arn "arn:aws:events:${R}:${ACCT}:rule/${NAME}" >/dev/null 2>&1 || true
aws events put-targets --region "$R" --rule "$NAME" \
  --targets "Id=1,Arn=arn:aws:lambda:${R}:${ACCT}:function:${NAME}" >/dev/null
echo "Deployed ${NAME}"
