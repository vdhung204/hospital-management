param(
    [string]$Database = 'hospital_demo',
    [string]$User = 'root',
    [int]$Port = 3306
)
$ErrorActionPreference = 'Stop'
$path = Join-Path (Split-Path $PSScriptRoot -Parent) 'Backend/.hospital-local.properties'
if(Test-Path -LiteralPath $path){throw 'Local configuration exists. Nothing changed.'}
if($Database -notmatch '^[a-zA-Z0-9_]+$' -or $Port -lt 1 -or $Port -gt 65535){throw 'Invalid database or port'}
function ConvertTo-HospitalProperty([string]$value) {
    return -join ($value.ToCharArray() | ForEach-Object { '\u{0:x4}' -f [int]$_ })
}
$password = Read-Host "MySQL password for $User" -AsSecureString
$credential = New-Object System.Management.Automation.PSCredential($User,$password)
$key = New-Object byte[] 48
$rng = [Security.Cryptography.RandomNumberGenerator]::Create()
try {
    $rng.GetBytes($key)
    $lines = @(
        "spring.datasource.url=jdbc:mysql://localhost:$Port/$Database"
        "spring.datasource.username=$(ConvertTo-HospitalProperty $User)"
        "spring.datasource.password=$(ConvertTo-HospitalProperty $credential.GetNetworkCredential().Password)"
        "HOSPITAL_JWT_SECRET=$([Convert]::ToBase64String($key))"
    )
    $file = [IO.File]::Open($path,[IO.FileMode]::CreateNew,[IO.FileAccess]::Write)
    try {
        $bytes = [Text.Encoding]::ASCII.GetBytes(($lines -join [Environment]::NewLine))
        $file.Write($bytes,0,$bytes.Length)
    } finally { $file.Dispose() }
} finally {
    $rng.Dispose()
    $password.Dispose()
}
Write-Host "Created $path. Keep this file private."
