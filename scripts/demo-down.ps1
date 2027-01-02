# Removes the demo environment (the ECR images and budget alerts stay).
$tf = Join-Path $PSScriptRoot "..\infrastructure\terraform\environments\demo"
terraform "-chdir=$tf" destroy
if ($LASTEXITCODE -ne 0) { throw "destroy did NOT finish: resources are still billed. Run it again." }
