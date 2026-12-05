# Builds the server jar and starts the whole stack (server + PostgreSQL) in Docker.
$ErrorActionPreference = 'Stop'
Set-Location (Split-Path $PSScriptRoot -Parent)
if (-not (Test-Path .env.server)) { Copy-Item .env.server.example .env.server; Write-Host "Made .env.server from .env.server.example" }
./gradlew :server:bootJar
docker compose --env-file .env.server up --build -d
Write-Host "Server: http://localhost:8080/api/v1/health"
