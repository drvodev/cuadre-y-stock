# Firma únicamente la copia destinada a distribución. No cambia el almacén de confianza.
function Obtener-FirmanteWindows([string]$Huella) {
    if ($Huella -notmatch '^[A-Fa-f0-9]{40}$') {
        throw 'Indica la huella del certificado de firma de código o usa -SoloPruebasSinFirma para desarrollo.'
    }
    $cert = Get-ChildItem Cert:\CurrentUser\My -CodeSigningCert |
        Where-Object { $_.Thumbprint -eq $Huella -and $_.HasPrivateKey }
    $ahora = Get-Date
    if (!$cert -or $cert.NotBefore -gt $ahora -or $cert.NotAfter -le $ahora -or
        $cert.Subject -eq $cert.Issuer -or !$cert.Verify()) {
        throw 'Se necesita un certificado de firma de código vigente y de confianza con clave privada en el almacén del usuario.'
    }
    return $cert
}

function Firmar-ArchivoWindows([string]$Ruta,$Certificado) {
    if ((Get-AuthenticodeSignature -LiteralPath $Ruta).Status -ne 'NotSigned') {
        throw "Se esperaba un archivo sin firma en $Ruta"
    }
    $tool = (Get-Command signtool.exe -CommandType Application -ErrorAction Stop).Source
    if ((Get-AuthenticodeSignature -LiteralPath $tool).Status -ne 'Valid') { throw 'SignTool no es de confianza.' }
    & $tool sign /sha1 $Certificado.Thumbprint /fd SHA256 /tr http://timestamp.digicert.com /td SHA256 $Ruta | Out-Host
    if ($LASTEXITCODE -ne 0) { throw "Falló la firma de $Ruta" }
    $firma = Get-AuthenticodeSignature -LiteralPath $Ruta
    if ($firma.Status -ne 'Valid' -or $firma.SignerCertificate.Thumbprint -ne $Certificado.Thumbprint -or
        !$firma.TimeStamperCertificate) { throw "No se verificaron el firmante y el sello de tiempo de $Ruta" }
}

function Revisar-NativosWindows([string]$Carpeta,$FirmanteJavaFX=$null) {
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    $fx = @('decora_sse.dll','glass.dll','javafx_font.dll','javafx_iio.dll','prism_common.dll','prism_d3d.dll','prism_sw.dll')
    $temporal = New-Item -ItemType Directory -Path (Join-Path ([IO.Path]::GetTempPath()) ([guid]::NewGuid().ToString('N')))
    try {
        foreach ($jar in Get-ChildItem -LiteralPath $Carpeta -File -Recurse -Filter '*.jar') {
            $editar = $FirmanteJavaFX -and $jar.Name -eq 'javafx-graphics-21.0.6-win.jar'
            if ($editar -and (Get-FileHash -LiteralPath $jar.FullName).Hash -ne '4B0981384551F39A0CA9679672F2ABBEDD9D0966763205534FCA230B1CF314A5') {
                throw 'El JAR de JavaFX difiere del revisado. Verifica el proveedor y la versión antes de firmar.'
            }
            $modo = if ($editar) { [IO.Compression.ZipArchiveMode]::Update } else { [IO.Compression.ZipArchiveMode]::Read }
            $zip = [IO.Compression.ZipFile]::Open($jar.FullName,$modo)
            try {
                foreach ($entrada in @($zip.Entries | Where-Object { $_.Name -match '\.(exe|dll)$' })) {
                    $archivo = Join-Path $temporal.FullName ([guid]::NewGuid().ToString('N')+[IO.Path]::GetExtension($entrada.Name))
                    try {
                        [IO.Compression.ZipFileExtensions]::ExtractToFile($entrada,$archivo)
                        $estado = (Get-AuthenticodeSignature -LiteralPath $archivo).Status
                        if ($editar -and $estado -eq 'NotSigned' -and $entrada.FullName -in $fx) {
                            Firmar-ArchivoWindows $archivo $FirmanteJavaFX
                            $nombre = $entrada.FullName
                            $entrada.Delete()
                            [void][IO.Compression.ZipFileExtensions]::CreateEntryFromFile($zip,$archivo,$nombre)
                        } elseif ($estado -ne 'Valid') {
                            "$($jar.Name)/$($entrada.FullName) ($estado)"
                        }
                    } finally { if (Test-Path -LiteralPath $archivo) { Remove-Item -LiteralPath $archivo } }
                }
            } finally { $zip.Dispose() }
        }
    } finally { [IO.Directory]::Delete($temporal.FullName) }
}

function Comprobar-PaqueteWindows([string]$Carpeta) {
    foreach ($patron in 'CuadreYStock.exe','runtime\bin\server\jvm.dll','app\inventario-caja-*.jar','app\lib\javafx-graphics-*-win.jar') {
        if (!(Test-Path -Path (Join-Path $Carpeta $patron) -PathType Leaf)) { throw "Paquete incompleto. Falta $patron" }
    }
    $fallos = @(Get-ChildItem -LiteralPath $Carpeta -File -Recurse |
        Where-Object { $_.Extension -in '.dll','.exe','.ps1' } | ForEach-Object {
            $estado = (Get-AuthenticodeSignature -LiteralPath $_.FullName).Status
            if ($estado -ne 'Valid') { "$($_.Name) ($estado)" }
        })
    $fallos += @(Revisar-NativosWindows $Carpeta)
    if ($fallos.Count) { throw ("Firmas pendientes o inválidas. "+($fallos -join ', ')) }
    Write-Output 'Firmas de Windows válidas. Falta comprobar el arranque en el equipo de destino.'
}
