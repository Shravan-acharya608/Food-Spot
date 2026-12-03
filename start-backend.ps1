param(
    [string]$ProjectId = "foodspot-66ebe",
    [string]$AdminEmail = $env:INITIAL_ADMIN_EMAIL
)

$ErrorActionPreference = "Stop"
$Root = $PSScriptRoot
$ServiceAccountPath = Join-Path $Root "secrets\firebase-service-account.json"

if (-not (Test-Path $ServiceAccountPath)) {
    Write-Error "Missing service account key at $ServiceAccountPath"
    exit 1
}

$env:JAVA_HOME = "C:\Program Files\Android\Android Studio1\jbr"
$env:FIREBASE_PROJECT_ID = $ProjectId
$env:FIREBASE_SERVICE_ACCOUNT_PATH = $ServiceAccountPath
if ($AdminEmail) {
    $env:INITIAL_ADMIN_EMAIL = $AdminEmail
}

Write-Host "Starting FoodSpot Spring Boot backend on http://localhost:8080 (Project: $ProjectId)..." -ForegroundColor Green
& "C:\Users\Shravan Acharya\.m2\wrapper\dists\apache-maven-3.9.9\bin\mvn.cmd" -f (Join-Path $Root "backend\pom.xml") spring-boot:run
