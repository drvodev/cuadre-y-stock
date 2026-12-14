param([string]$MavenCommand = 'mvn', [string]$MavenRepository = '', [string]$Destino = '', [string]$InstaladorPostgres = '', [switch]$SinConexion, [string]$HuellaFirma, [switch]$SoloPruebasSinFirma)
$ErrorActionPreference='Stop'
. (Join-Path $PSScriptRoot 'Firma-Windows.ps1')
if ($SoloPruebasSinFirma -and $HuellaFirma) { throw 'Elige firma o pruebas sin firma, no ambas.' }
if (!$SoloPruebasSinFirma) {
    $firmante = Obtener-FirmanteWindows $HuellaFirma
    $null = Get-Command signtool.exe -CommandType Application -ErrorAction Stop
}
$proyecto=(Resolve-Path (Join-Path $PSScriptRoot '..')).Path
Set-Location -LiteralPath $proyecto
if($InstaladorPostgres) {
    $instaladorResuelto=(Resolve-Path -LiteralPath $InstaladorPostgres -ErrorAction Stop).Path
    if([System.IO.Path]::GetExtension($instaladorResuelto) -ine '.exe') { throw 'El instalador PostgreSQL debe ser un archivo .exe.' }
    $firma=Get-AuthenticodeSignature -LiteralPath $instaladorResuelto
    if($firma.Status -ne 'Valid' -or $firma.SignerCertificate.Subject -notmatch '(?i)EnterpriseDB') { throw 'El instalador PostgreSQL debe tener una firma válida de EnterpriseDB.' }
}
if([string]::IsNullOrWhiteSpace($Destino)) { $Destino=Join-Path $proyecto 'distribucion' }
if(Test-Path -LiteralPath (Join-Path $Destino 'CuadreYStock')) { throw 'Ya existe una aplicación en ese destino. Elige otro para conservarla.' }
New-Item -ItemType Directory -Force -Path $Destino | Out-Null
$salida=Join-Path (Resolve-Path -LiteralPath $Destino).Path 'CuadreYStock'
$Destino=Join-Path ([IO.Path]::GetDirectoryName($salida)) ('preparando-'+[guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Path $Destino | Out-Null
$version='1.0.2'
$preparacion=Join-Path $proyecto ("target\version-"+[guid]::NewGuid().ToString('N'))
$bibliotecas=Join-Path $preparacion 'lib'
$argumentos=@('-B','-DskipTests','package','dependency:copy-dependencies','-DincludeScope=runtime',"-DoutputDirectory=$bibliotecas")
if($MavenRepository) { $argumentos += "-Dmaven.repo.local=$MavenRepository" }
if($SinConexion) { $argumentos += '-o' }
& $MavenCommand @argumentos
if($LASTEXITCODE -ne 0) { throw 'Falló la compilación o la descarga de dependencias.' }
$jar="inventario-caja-$version.jar"
Copy-Item -LiteralPath (Join-Path $proyecto "target\$jar") -Destination $preparacion
$jpackage=if($env:JAVA_HOME -and (Test-Path (Join-Path $env:JAVA_HOME 'bin\jpackage.exe'))) { Join-Path $env:JAVA_HOME 'bin\jpackage.exe' } else { (Get-Command jpackage.exe -ErrorAction Stop).Source }
& $jpackage --type app-image --input $preparacion --dest $Destino --name CuadreYStock --app-version $version --main-jar $jar --main-class com.surquillo.inventariocaja.Lanzador --vendor Drvo --description 'Cuadre y Stock 1.0.2' --java-options '--enable-native-access=ALL-UNNAMED' --add-modules java.sql,java.naming,java.desktop,java.logging,jdk.unsupported,java.xml,java.net.http,java.management,jdk.crypto.ec
if($LASTEXITCODE -ne 0) { throw 'No se pudo crear el paquete.' }
Copy-Item -LiteralPath (Join-Path $PSScriptRoot 'Preparar-PostgreSQL.ps1') -Destination (Join-Path $Destino 'CuadreYStock\Preparar-PostgreSQL.ps1')
if($InstaladorPostgres) {
    $copia=Join-Path $Destino 'CuadreYStock\instalador-postgresql.exe'
    Copy-Item -LiteralPath $instaladorResuelto -Destination $copia
    if((Get-FileHash -LiteralPath $instaladorResuelto -Algorithm SHA256).Hash -ne (Get-FileHash -LiteralPath $copia -Algorithm SHA256).Hash) { throw 'La copia del instalador PostgreSQL no coincide con el original.' }
}
Copy-Item -LiteralPath (Join-Path $proyecto 'docs\ACTUALIZAR.md') -Destination (Join-Path $Destino 'CuadreYStock\LEEME-PRIMERO.md')
Copy-Item -LiteralPath (Join-Path $PSScriptRoot "Instalar.ps1") -Destination (Join-Path $Destino "CuadreYStock")
foreach($doc in @("RESPALDOS.md","PREPARACION-POSTGRESQL.md","ISSUE-1-MEJORAS.md","CAMBIOS-101.md","CAMBIOS-102.md")){
    Copy-Item -LiteralPath (Join-Path $proyecto "docs\$doc") -Destination (Join-Path $Destino "CuadreYStock")
}
$carpeta = Join-Path $Destino 'CuadreYStock'
if ($SoloPruebasSinFirma) {
    Write-Warning 'Paquete local sin firma. No distribuir como versión de trabajo.'
    Set-Content -LiteralPath (Join-Path $carpeta 'SOLO-PRUEBAS-SIN-FIRMA.txt') -Value 'Pruebas internas. Pendiente de firma de código.' -Encoding utf8
} else {
    foreach ($nombre in 'CuadreYStock.exe','Instalar.ps1','Preparar-PostgreSQL.ps1') {
        Firmar-ArchivoWindows (Join-Path $carpeta $nombre) $firmante
    }
    $pendientes = @(Revisar-NativosWindows $carpeta $firmante)
    if ($pendientes.Count) { throw ('Revisa las bibliotecas de Windows. '+($pendientes -join ', ')) }
    Comprobar-PaqueteWindows $carpeta
}
if ([IO.Path]::GetDirectoryName($Destino) -ne [IO.Path]::GetDirectoryName($salida)) { throw 'Ruta de distribución incorrecta' }
[IO.Directory]::Move($carpeta,$salida)
Write-Output "Aplicación generada en $salida"
[IO.Directory]::Delete($Destino)
