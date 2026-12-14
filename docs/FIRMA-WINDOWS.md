# Distribución en Windows

## Estado de la candidata 1.0.2 RC1

La descarga de la candidata sigue sin firmar. En el equipo de prueba, Windows registró un bloqueo de CuadreYStock.exe antes de abrir la conexión a la base de datos. El equipo del negocio requiere su propia comprobación. Mantén la versión en uso hasta validar el arranque y la actualización sobre una copia.

Para identificar la descarga examinada, compara las huellas SHA-256. Sirven para comprobar los archivos y no acreditan al editor.

| Archivo | SHA-256 |
| --- | --- |
| Actualizar-1.0.2.zip | 06ecbd84f933e67b0fa74e5ab1978bfe2d391f3296d4292a00a44e0b5d24c622 |
| CuadreYStock.exe | f46cf4d197cc6bca78d8dcb65fe778188e844d53ae84dbe4f7f9799b4dd1dabb |

## Para el responsable de distribución

El publicador debe contar con un certificado de firma de código de un proveedor admitido por Windows. Consulta la [guía de Microsoft para Smart App Control](https://learn.microsoft.com/windows/apps/develop/smart-app-control/code-signing-for-smart-app-control). La configuración de la empresa puede exigir condiciones adicionales. Mantén las protecciones activas.

1. Usa una máquina de compilación de confianza, PowerShell 7 para Windows, Maven, un JDK con jpackage y [SignTool del SDK de Windows](https://learn.microsoft.com/en-us/windows/win32/seccrypto/using-signtool-to-sign-a-file) en PATH. El certificado debe estar en el almacén personal del usuario con su clave privada disponible localmente. No se necesitan archivos de clave en el repositorio.
2. Revisa el origen de las dependencias y confirma que el titular puede firmar las bibliotecas redistribuidas. Ejecuta las pruebas del proyecto. Selecciona la huella del certificado autorizado.
3. Compila en una carpeta nueva. La huella identifica el certificado. La firma y el sello de tiempo usan SHA-256.

~~~powershell
Get-ChildItem Cert:\CurrentUser\My -CodeSigningCert | Select-Object Subject,Thumbprint,NotAfter
$huella = Read-Host 'Huella del certificado autorizado'
./tools/Construir-Version.ps1 -Destino ./salida-firmada -HuellaFirma $huella
./tools/Verificar-Windows.ps1 -Carpeta ./salida-firmada/CuadreYStock
~~~

El proceso usa el servicio de sellado de tiempo de DigiCert. Firma el lanzador, los dos scripts de preparación y siete bibliotecas nativas de la copia empaquetada de JavaFX 21.0.6. Verifica la huella del JAR antes de modificarlo y vuelve a comprobar las firmas al extraer los componentes. Mantiene las firmas de terceros ya válidas y conserva la caché Maven. Un cambio de JavaFX requiere revisar la lista de bibliotecas y la huella antes de distribuir.

El verificador comprueba ejecutables, DLL y scripts PowerShell, incluidos binarios nativos dentro de archivos JAR. No certifica la integridad de todo el código Java ni la aceptación por cada política corporativa. Tras la verificación, prueba el arranque con Windows protegido y la conexión a una base aislada. Publica en una versión nueva con la huella SHA-256 del ZIP y conserva la descarga anterior. Descarta cualquier carpeta temporal de una compilación fallida.

## Ensayo sin certificado

~~~powershell
./tools/Construir-Version.ps1 -Destino ./ensayo -SoloPruebasSinFirma
./tools/Probar-Firma.ps1 -Carpeta ./ensayo/CuadreYStock
~~~

Este modo genera un paquete marcado para pruebas internas. La prueba comprueba los rechazos y la conservación del ejecutable original. El ensayo de firma real y el arranque protegido siguen pendientes hasta disponer de un certificado autorizado.
