# Creates the databases and Kafka topics. Run once after "terraform apply".
$ErrorActionPreference = "Stop"
$tf = Join-Path $PSScriptRoot "..\infrastructure\terraform\environments\demo"
$out = terraform "-chdir=$tf" output -json | ConvertFrom-Json
$cluster = $out.cluster_name.value
$subnets = $out.private_subnet_ids.value -join ","
$network = "awsvpcConfiguration={subnets=[$subnets],securityGroups=[$($out.ops_security_group_id.value)],assignPublicIp=DISABLED}"

aws ecs wait services-stable --cluster $cluster --services redis kafka
if ($LASTEXITCODE -ne 0) { throw "redis/kafka did not become stable" }

foreach ($job in "db-init", "topic-init") {
    $arn = aws ecs run-task --cluster $cluster --task-definition "ecommerce-$job" --launch-type FARGATE `
        --network-configuration $network --query "tasks[0].taskArn" --output text
    if ($LASTEXITCODE -ne 0 -or $arn -eq "None") { throw "$job could not start" }
    aws ecs wait tasks-stopped --cluster $cluster --tasks $arn
    $code = aws ecs describe-tasks --cluster $cluster --tasks $arn --query "tasks[0].containers[0].exitCode" --output text
    if ($code -ne "0") { throw "$job failed (exit $code), see log group /ecommerce/demo" }
    Write-Host "$job done"
}
