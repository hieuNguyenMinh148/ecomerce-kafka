# Smoke test through the public entry point (ALB or local gateway). Creates fake data only.
#   .\scripts\smoke-aws.ps1 -BaseUrl http://<alb-dns> -AdminEmail <admin_email>
# The admin password is asked for interactively (terraform output -raw admin_password).
param(
    [Parameter(Mandatory = $true)][string]$BaseUrl,
    [Parameter(Mandatory = $true)][string]$AdminEmail,
    [securestring]$AdminPassword
)
$ErrorActionPreference = 'Stop'
$BaseUrl = $BaseUrl.TrimEnd('/')
if (-not $AdminPassword) { $AdminPassword = Read-Host 'Admin password' -AsSecureString }
$plain = (New-Object System.Net.NetworkCredential('', $AdminPassword)).Password
$suffix = [DateTimeOffset]::UtcNow.ToUnixTimeSeconds()

function Call($Method, $Path, $Token, $Body, $Headers = @{}) {
    $h = @{} + $Headers
    if ($Token) { $h['Authorization'] = "Bearer $Token" }
    $p = @{ Method = $Method; Uri = "$BaseUrl$Path"; Headers = $h; TimeoutSec = 30 }
    if ($Body) { $p['Body'] = ($Body | ConvertTo-Json -Depth 5); $p['ContentType'] = 'application/json' }
    Invoke-RestMethod @p
}
function StatusOf($Method, $Path, $Token) {
    $h = @{}
    if ($Token) { $h['Authorization'] = "Bearer $Token" }
    try { [int](Invoke-WebRequest -UseBasicParsing -Method $Method -Uri "$BaseUrl$Path" -Headers $h -TimeoutSec 30).StatusCode }
    catch { if ($_.Exception.Response) { [int]$_.Exception.Response.StatusCode } else { throw } }
}
function Expect($Code, $What, $Method, $Path, $Token) {
    $actual = StatusOf $Method $Path $Token
    if ($actual -ne $Code) { throw "FAILED: $What - expected $Code, got $actual" }
    Write-Host "  ok: $What ($actual)"
}
function Wait-Until($What, [scriptblock]$Check, $Seconds = 90) {
    $end = (Get-Date).AddSeconds($Seconds)
    $last = $null
    while ((Get-Date) -lt $end) {
        try { if (& $Check) { Write-Host "  ok: $What"; return } } catch { $last = $_.Exception.Message }
        Start-Sleep -Seconds 2
    }
    throw "FAILED: timed out waiting for: $What. Last error: $last"
}

Write-Host '== 1. Entry point'
Expect 200 'health' GET '/actuator/health'
Expect 200 'public catalog' GET '/api/products'
Expect 401 'orders without token' GET '/api/orders'
Expect 401 'prometheus without token' GET '/actuator/prometheus'

Write-Host '== 2. Accounts'
$admin = (Call POST '/api/auth/login' $null @{ email = $AdminEmail; password = $plain }).accessToken
$email = "smoke-$suffix@example.test"
$password = 'Smoke-' + [guid]::NewGuid().ToString('N').Substring(0, 12) + '1'
Call POST '/api/auth/register' $null @{ email = $email; password = $password; fullName = 'Smoke Test' } | Out-Null
$customer = (Call POST '/api/auth/login' $null @{ email = $email; password = $password }).accessToken
Expect 403 'customer on admin path' GET '/api/admin/orders' $customer
Expect 200 'admin on admin path' GET '/api/admin/orders' $admin

Write-Host '== 3. Catalog, stock, cart'
$category = (Call POST '/api/admin/categories' $admin @{ name = "Smoke $suffix"; slug = "smoke-$suffix"; sortOrder = 0; active = $true }).id

function New-Product($Tag, $Price) {
    $id = (Call POST '/api/admin/products' $admin @{ sku = "SMOKE-$suffix-$Tag"; name = "Smoke $Tag"; price = $Price;
            currency = 'VND'; categoryId = $category; status = 'ACTIVE'; images = @() }).id
    # The stock row is created asynchronously from the ProductCreated event.
    Wait-Until "stock added for product $Tag" {
        Call POST "/api/admin/inventory/$id/adjust" $admin @{ delta = 10; reason = 'smoke' } | Out-Null; $true
    } | Out-Host
    $id
}
function New-Order($ProductId) {
    (Call POST '/api/orders' $customer @{
            items           = @(@{ productId = $ProductId; quantity = 1 })
            shippingAddress = @{ recipientName = 'An'; phone = '0901234567'; addressLine = '1 Main St'; province = 'Ho Chi Minh' }
        } @{ 'Idempotency-Key' = [guid]::NewGuid().ToString() }).id
}

$productA = New-Product 'A' 199000
$cart = Call POST '/api/cart/items' $customer @{ productId = $productA; quantity = 1 }
if ($cart.itemCount -lt 1) { throw 'FAILED: cart is empty after adding an item' }
Write-Host '  ok: cart'

Write-Host '== 4. Saga: confirm, then cancel and refund'
$orderA = New-Order $productA
Wait-Until 'order CONFIRMED' { (Call GET "/api/orders/$orderA" $customer).order.status -eq 'CONFIRMED' }
Wait-Until 'saga COMPLETED' { (Call GET "/api/admin/sagas/orders/$orderA" $admin).saga.state -eq 'COMPLETED' }
Expect 202 'cancel accepted' POST "/api/orders/$orderA/cancel" $customer
Wait-Until 'order CANCELLED' { (Call GET "/api/orders/$orderA" $customer).order.status -eq 'CANCELLED' }
Wait-Until 'payment REFUNDED' { (Call GET "/api/admin/payments/orders/$orderA" $admin).payment.status -eq 'REFUNDED' }
Wait-Until 'stock restored' {
    $s = Call GET "/api/admin/inventory/$productA" $admin; $s.available -eq 10 -and $s.reserved -eq 0 }

Write-Host '== 5. Saga: declined payment is compensated'
# The mock provider declines amounts ending in .13
$productB = New-Product 'B' 150000.13
$orderB = New-Order $productB
Wait-Until 'order CANCELLED' { (Call GET "/api/orders/$orderB" $customer).order.status -eq 'CANCELLED' }
Wait-Until 'payment FAILED' { (Call GET "/api/admin/payments/orders/$orderB" $admin).payment.status -eq 'FAILED' }
Wait-Until 'stock released' {
    $s = Call GET "/api/admin/inventory/$productB" $admin; $s.available -eq 10 -and $s.reserved -eq 0 }

Write-Host "`nSMOKE TEST OK"
