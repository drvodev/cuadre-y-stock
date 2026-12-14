param([Parameter(Mandatory)][string]$Carpeta)
$ErrorActionPreference='Stop'
$crear = Join-Path $PSScriptRoot 'Construir-Version.ps1'
$verificar = Join-Path $PSScriptRoot 'Verificar-Windows.ps1'
function Esperar-Rechazo([scriptblock]$Accion,[string]$Patron) {
    try { & $Accion }
    catch {
        if ($_.Exception.Message -notmatch $Patron) { throw }
        Write-Output "OK · Rechazo previsto ($Patron)"
        return
    }
    throw "Faltó el rechazo esperado ($Patron)"
}
$exe=Join-Path $Carpeta 'CuadreYStock.exe'
$original=(Get-FileHash -LiteralPath $exe).Hash
Esperar-Rechazo { & $crear } 'Indica la huella'
Esperar-Rechazo { & $crear -HuellaFirma ('0'*40) } 'certificado de firma de código vigente'
Esperar-Rechazo { & $crear -HuellaFirma ('0'*40) -SoloPruebasSinFirma } 'Elige firma'
Esperar-Rechazo { & $verificar -Carpeta $PSScriptRoot } 'Paquete incompleto'
Esperar-Rechazo { & $verificar -Carpeta $Carpeta } 'CuadreYStock.exe \(NotSigned\).*glass.dll \(NotSigned\)'
if ((Get-FileHash -LiteralPath $exe).Hash -ne $original) { throw 'Cambió el ejecutable durante la revisión.' }
Write-Output 'OK · Ejecutable intacto'
