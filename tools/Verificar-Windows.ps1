param([Parameter(Mandatory)][string]$Carpeta)
$ErrorActionPreference='Stop'
. (Join-Path $PSScriptRoot 'Firma-Windows.ps1')
Comprobar-PaqueteWindows (Resolve-Path -LiteralPath $Carpeta).Path
