"""Build the owner-deployed CloudFormation template from the reviewed handler."""
import json
from pathlib import Path
p = Path(__file__).parent
sub = lambda value: {"Fn::Sub": value}
get = lambda name, key: {"Fn::GetAtt": [name, key]}
trust = lambda service: {"Version": "2012-10-17", "Statement": [{"Effect": "Allow", "Principal": {"Service": service}, "Action": "sts:AssumeRole"}]}
resources = {
 "LogGroup": {"Type":"AWS::Logs::LogGroup","Properties":{"LogGroupName":"/aws/lambda/athleticaos-staging-nightly-stop","RetentionInDays":14}},
 "StopRole": {"Type":"AWS::IAM::Role","Properties":{"AssumeRolePolicyDocument":trust("lambda.amazonaws.com"),"Policies":[{"PolicyName":"StagingStopOnly","PolicyDocument":{"Version":"2012-10-17","Statement":[
  {"Effect":"Allow","Action":"ec2:DescribeInstances","Resource":"*"},
  {"Effect":"Allow","Action":"ec2:StopInstances","Resource":sub("arn:${AWS::Partition}:ec2:ap-southeast-5:${AWS::AccountId}:instance/i-0723625b6c7ca52bf")},
  {"Effect":"Allow","Action":["rds:DescribeDBInstances","rds:StopDBInstance"],"Resource":sub("arn:${AWS::Partition}:rds:ap-southeast-5:${AWS::AccountId}:db:athleticaos-staging-db")},
  {"Effect":"Allow","Action":["logs:CreateLogStream","logs:PutLogEvents"],"Resource":sub("arn:${AWS::Partition}:logs:ap-southeast-5:${AWS::AccountId}:log-group:/aws/lambda/athleticaos-staging-nightly-stop:*")}
 ]}}]}},
 "StopFunction": {"Type":"AWS::Lambda::Function","DependsOn":"LogGroup","Properties":{"FunctionName":"athleticaos-staging-nightly-stop","Runtime":"python3.12","Handler":"index.handler","Timeout":60,"MemorySize":128,"Role":get("StopRole","Arn"),"Code":{"ZipFile":(p/'stop_staging.py').read_text()}}},
 "AsyncRetries": {"Type":"AWS::Lambda::EventInvokeConfig","Properties":{"FunctionName":{"Ref":"StopFunction"},"Qualifier":"$LATEST","MaximumRetryAttempts":2,"MaximumEventAgeInSeconds":3600}},
 "InvokeRole": {"Type":"AWS::IAM::Role","Properties":{"AssumeRolePolicyDocument":trust("scheduler.amazonaws.com"),"Policies":[{"PolicyName":"InvokeStagingStopOnly","PolicyDocument":{"Version":"2012-10-17","Statement":[{"Effect":"Allow","Action":"lambda:InvokeFunction","Resource":get("StopFunction","Arn")}]}}]}},
 "NightlyStop": {"Type":"AWS::Scheduler::Schedule","Properties":{"Name":"athleticaos-staging-nightly-stop","Description":"Owner-selected manual start; nightly staging-only shutdown at23:00 MYT","ScheduleExpression":"cron(0 23 * * ? *)","ScheduleExpressionTimezone":"Asia/Kuala_Lumpur","FlexibleTimeWindow":{"Mode":"OFF"},"State":{"Ref":"ScheduleState"},"Target":{"Arn":get("StopFunction","Arn"),"RoleArn":get("InvokeRole","Arn"),"Input":json.dumps({"dry_run":False}),"RetryPolicy":{"MaximumEventAgeInSeconds":3600,"MaximumRetryAttempts":2}}}}
}
template={"AWSTemplateFormatVersion":"2010-09-09","Description":"Staging-only nightly EC2/RDS stop. No automatic start, production permissions or deletions.","Parameters":{"ScheduleState":{"Type":"String","Default":"ENABLED","AllowedValues":["ENABLED","DISABLED"]}},"Resources":resources,"Outputs":{"FunctionName":{"Value":{"Ref":"StopFunction"}},"ScheduleName":{"Value":{"Ref":"NightlyStop"}}}}
(p/'template.json').write_text(json.dumps(template,indent=2)+'\n')
