# Starts the demo environment. Costs money until scripts/demo-down.ps1 has finished.
$ErrorActionPreference = "Stop"
$tf = Join-Path $PSScriptRoot "..\infrastructure\terraform\environments\demo"
if (-not (Test-Path "$tf\terraform.tfvars")) { throw "Create $tf\terraform.tfvars first (allowed_cidr, admin_email)" }

foreach ($app in "api-gateway", "user-service", "product-service", "inventory-service", "cart-service",
    "order-service", "payment-service", "shipping-service", "notification-service", "order-orchestrator") {
    aws ecr describe-images --region ap-southeast-1 --repository-name "ecommerce/$app" --image-ids imageTag=latest | Out-Null
    if ($LASTEXITCODE -ne 0) { throw "No image for $app. Run the push-images workflow first." }
}

terraform "-chdir=$tf" init -input=false
if ($LASTEXITCODE -ne 0) { throw "terraform init failed" }
terraform "-chdir=$tf" apply -var app_count=0
if ($LASTEXITCODE -ne 0) { throw "apply failed. Run demo-down.ps1 to stop the costs." }
& (Join-Path $PSScriptRoot "aws-init.ps1")
terraform "-chdir=$tf" apply -var app_count=1
if ($LASTEXITCODE -ne 0) { throw "apply failed. Run demo-down.ps1 to stop the costs." }

terraform "-chdir=$tf" output url
Write-Host "Services need a few minutes to start. Run scripts\demo-down.ps1 when finished."
