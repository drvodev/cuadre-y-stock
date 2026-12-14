[CmdletBinding()]
param([ValidateSet('Nueva','Existente','Remota')][string]$Modo='Existente',
      [ValidateRange(1,65535)][int]$Puerto=5432,
      [string]$Binario='', [string]$Base='cuadre_stock', [string]$Rol='cuadre_app',
      [string]$Administrador='postgres',[switch]$SinAbrir)
$ErrorActionPreference='Stop'
if($Modo -eq 'Nueva'){
    if($Base -cnotmatch '^[a-z][a-z0-9_]{0,62}$' -or $Rol -cnotmatch '^[a-z][a-z0-9_]{0,62}$'){
        throw 'Revisa el nombre de la base y del usuario.'
    }
    if(-not $Binario){
        $binarios=Get-ChildItem -LiteralPath (Join-Path $env:ProgramFiles 'PostgreSQL') -Directory -ErrorAction SilentlyContinue |
            Where-Object {Test-Path (Join-Path $_.FullName 'bin\postgres.exe')} | Sort-Object LastWriteTime -Descending | Select-Object -First 1
        if(-not $binarios){
            $exe=Join-Path $PSScriptRoot 'instalador-postgresql.exe'
            $firma=Get-AuthenticodeSignature -LiteralPath $exe
            if($firma.Status -ne 'Valid' -or $firma.SignerCertificate.Subject -notmatch 'CN=EnterpriseDB Corporation,'){throw 'Firma de PostgreSQL no válida.'}
            Write-Host 'Instala el servidor y las herramientas de consola en la ruta estándar. Mantén los datos fuera de la carpeta de la aplicación.'
            $instalacion=Start-Process -FilePath $exe -Verb RunAs -Wait -PassThru
            if($instalacion.ExitCode){throw 'La instalación no terminó.'}
            $Binario=Join-Path $env:ProgramFiles 'PostgreSQL\17\bin'
        }else{$Binario=Join-Path $binarios.FullName 'bin'}
    }
    $conexion=@('-h','127.0.0.1','-p',"$Puerto",'-U',$Administrador)
    $clave=Read-Host 'Contraseña del administrador local' -AsSecureString
    $anterior=$env:PGPASSWORD
    try{
        $env:PGPASSWORD=[System.Net.NetworkCredential]::new('',$clave).Password
        $existe=& "$Binario\psql.exe" @conexion -X -w -d postgres -Atc "SELECT EXISTS(SELECT FROM pg_database WHERE datname='$Base') OR EXISTS(SELECT FROM pg_roles WHERE rolname='$Rol')"
        if($LASTEXITCODE -or $existe -ne 'f'){throw 'Comprueba el servicio y los permisos. Usa nombres nuevos para la base y el usuario. No se sustituyen los existentes.'}
        & "$Binario\createuser.exe" @conexion -w -P -S -D -R -- $Rol
        if($LASTEXITCODE){throw 'No se pudo crear el usuario.'}
        & "$Binario\createdb.exe" @conexion -w -- $Base
        if($LASTEXITCODE){throw 'Revisa el usuario creado. No se pudo crear la base.'}
        & "$Binario\psql.exe" @conexion -X -w -d $Base -v ON_ERROR_STOP=1 -c "CREATE SCHEMA tienda AUTHORIZATION ""$Rol"""
        if($LASTEXITCODE){throw 'Revisa la base y el usuario creados. Falta el esquema tienda.'}
    }finally{$env:PGPASSWORD=$anterior}
    Write-Host "Conecta a 127.0.0.1 puerto $Puerto, base $Base, usuario $Rol y esquema tienda. Al conectar se crean las tablas."
}
if(-not $SinAbrir){Start-Process -FilePath (Join-Path $PSScriptRoot 'CuadreYStock.exe')}
