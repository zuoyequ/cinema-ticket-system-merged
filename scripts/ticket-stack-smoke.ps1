param([switch]$TestOutage)

$ErrorActionPreference = 'Stop'
$baseUrl = 'http://127.0.0.1:8080'
$project = Split-Path -Parent $PSScriptRoot
$composeFile = Join-Path $project 'docker-compose.yml'

function Get-Status($Path, $Headers = @{}) {
    try {
        return [int](Invoke-WebRequest -UseBasicParsing -Uri "$baseUrl$Path" -Headers $Headers -TimeoutSec 8).StatusCode
    } catch {
        if ($null -eq $_.Exception.Response) { throw }
        return [int]$_.Exception.Response.StatusCode
    }
}

function Assert-Status($Label, $Actual, $Expected) {
    if ($Actual -ne $Expected) { throw "$Label expected $Expected, got $Actual" }
    "$($Label): HTTP $Actual"
}

function Invoke-CinemaCompose([string[]]$Command) {
    & docker compose -f $composeFile @Command
    if ($LASTEXITCODE -ne 0) { throw "Docker Compose failed: $Command" }
}

function Wait-ForNotification($OrderId, $Headers) {
    $deadline = (Get-Date).AddSeconds(75)
    do {
        $notices = Invoke-RestMethod -Uri "$baseUrl/ticket_notifications" -Headers $Headers -TimeoutSec 8
        $matches = @($notices | Where-Object { $_.orderId -eq $OrderId }).Count
        if ($matches -eq 1) { "Notification delivered once: orderId=$OrderId"; return }
        if ($matches -gt 1) { throw "Duplicate notification for $OrderId" }
        Start-Sleep -Seconds 2
    } while ((Get-Date) -lt $deadline)
    throw "Notification timed out for orderId=$OrderId"
}

$health = Invoke-RestMethod -Uri "$baseUrl/actuator/health" -TimeoutSec 8
if ($health.status -ne 'UP') { throw "Backend health: $($health.status)" }
"Backend health: $($health.status)"
Assert-Status 'No token' (Get-Status '/ticket_orders') 401
Assert-Status 'Invalid token' (Get-Status '/ticket_orders' @{Authorization='Bearer invalid'}) 401

# Demo account from README. Never print the access token.
$loginArgs = @{
    Method='Post'; Uri="$baseUrl/check_login"; ContentType='application/x-www-form-urlencoded'
    Body=@{telephone='12454657781'; password='123456'; type=1}; TimeoutSec=8
}
$login = Invoke-RestMethod @loginArgs
if (!$login.accessToken -or $login.PSObject.Properties.Name -contains 'password') {
    throw 'Expected a token and no password in the response'
}
$headers = @{Authorization = "Bearer $($login.accessToken)"}
"Login returned a token for accountId=$($login.id), without password"
Assert-Status 'Own orders' (Get-Status '/ticket_orders' $headers) 200
Assert-Status 'Forged owner' (Get-Status "/ticket_orders?id=$($login.id + 1)&type=1" $headers) 403

$showId = 1
$seats = Invoke-RestMethod -Uri "$baseUrl/ticket_seats?showId=$showId" -TimeoutSec 8
$seat = $seats | Where-Object { $_.state -eq 1 } | Select-Object -First 1
if (!$seat) { throw 'No available seat in demo show 1' }
$bookingArgs = @{
    Method='Post'; Uri="$baseUrl/ticket_orders"; ContentType='application/json'; Headers=$headers; TimeoutSec=8
    Body=(@{showId=$showId; seatIds=@([int]$seat.id); requestId=[guid]::NewGuid().ToString()} | ConvertTo-Json -Compress)
}
if ($TestOutage) {
    Invoke-CinemaCompose @('stop', 'rabbitmq')
}
try {
    $book = Invoke-RestMethod @bookingArgs
    $replayed = Invoke-RestMethod @bookingArgs
    if (!$book.id -or $book.id -ne $replayed.id) { throw 'Booking replay returned a different order' }
    "Booking and replay returned the same order: orderId=$($book.id)"
    if ($TestOutage) {
        $notices = Invoke-RestMethod -Uri "$baseUrl/ticket_notifications" -Headers $headers -TimeoutSec 8
        if (@($notices | Where-Object { $_.orderId -eq $book.id }).Count) { throw 'Unexpected notification during outage' }
        "RabbitMQ stopped: booking succeeded, notification pending (orderId=$($book.id))"
        Start-Sleep -Seconds 5
    }
} finally {
    if ($TestOutage) { Invoke-CinemaCompose @('start', 'rabbitmq') }
}
Wait-ForNotification $book.id $headers
"Demo order retained for the recording: orderId=$($book.id)"
