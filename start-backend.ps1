param(
    [string]$ProjectId = "foodspot-66ebe",
    [string]$AdminEmail = $env:INITIAL_ADMIN_EMAIL
)

$ErrorActionPreference = "Stop"
$Root = $PSScriptRoot
$EnvFile = Join-Path $Root ".env"
if (Test-Path $EnvFile) {
    Get-Content $EnvFile | ForEach-Object {
        $line = $_.Trim()
        if ($line -and -not $line.StartsWith("#") -and $line.Contains("=")) {
            $parts = $line.Split("=", 2)
            $key = $parts[0].Trim()
            $val = $parts[1].Trim()
            if ($key -and -not (Test-Path "Env:$key")) {
                Set-Item -Path "Env:$key" -Value $val
            }
        }
    }
}

$ServiceAccountPath = if ($env:FIREBASE_SERVICE_ACCOUNT_PATH) { $env:FIREBASE_SERVICE_ACCOUNT_PATH } else { Join-Path $Root "secrets\firebase-service-account.json" }
if (-not [System.IO.Path]::IsPathRooted($ServiceAccountPath)) {
    $ServiceAccountPath = Join-Path $Root $ServiceAccountPath
}

if (-not $env:FIREBASE_SERVICE_ACCOUNT_JSON -and -not (Test-Path $ServiceAccountPath)) {
    Write-Error "Missing service account key at $ServiceAccountPath"
    exit 1
}

$env:JAVA_HOME = "C:\Program Files\Android\Android Studio1\jbr"
if (-not $env:FIREBASE_PROJECT_ID) { $env:FIREBASE_PROJECT_ID = $ProjectId }
if (-not $env:FIREBASE_SERVICE_ACCOUNT_JSON) { $env:FIREBASE_SERVICE_ACCOUNT_PATH = $ServiceAccountPath }
if ($AdminEmail) {
    $env:INITIAL_ADMIN_EMAIL = $AdminEmail
}

Write-Host "Starting FoodSpot Spring Boot backend on http://localhost:8080 (Project: $env:FIREBASE_PROJECT_ID)..." -ForegroundColor Green
& "C:\Users\Shravan Acharya\.m2\wrapper\dists\apache-maven-3.9.9\bin\mvn.cmd" -f (Join-Path $Root "backend\pom.xml") spring-boot:run
