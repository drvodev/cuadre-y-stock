# Cuadre y Stock

> **Windows** · La descarga 1.0.2 RC1 sigue sin firma. Mantén la versión de trabajo hasta validar una distribución firmada. [Estado y guía de firma](docs/FIRMA-WINDOWS.md).

> **Candidata 1.0.2 (PR 5)** · [Edición avanzada y límites](docs/CAMBIOS-102.md) · [Actualizar sin perder movimientos](docs/ACTUALIZAR.md) · [Instalación y cambios anteriores](docs/CAMBIOS-101.md)

> Versión 1.0.0 preparada para su primera prueba en el equipo del negocio. La aceptación de los recorridos y la recuperación en ese equipo siguen pendientes.

**Una aplicación de escritorio para organizar el inventario y el cuadre de caja de una tienda.**

Cuadre y Stock nace de una necesidad cotidiana en Surquillo: registrar ventas, gastos e ingresos sin depender de varios cuadernos y poder encontrar una operación cuando hace falta. Reúne productos, existencias y movimientos de dinero para ayudar al encargado a revisar el día.

La aplicación está pensada inicialmente para trabajar en un equipo Windows con PostgreSQL local. Más adelante se contempla conectar varias sedes; esa expansión todavía requiere diseño y pruebas.

## Funciones

- **Catálogo:** registra artículos, categorías, marcas, unidades y presentaciones. Puedes asignar un SKU manual o dejar que se genere uno automático. El costo desconocido puede quedar vacío.
- **Inventario:** consulta existencias físicas, reservadas y disponibles; registra entradas, ajustes justificados y mínimos. También puedes revisar movimientos y el stock al cierre de una fecha.
- **Ventas y separaciones:** busca productos por nombre o SKU, registra comprobantes internos, combina medios de pago y recibe abonos desde el mismo apartado. El número comienza por F para factura, B para boleta y N para nota. Una separación se entrega cuando está pagada y hay existencias para completar la reserva.
- **Compras:** registra en una misma operación el documento, los productos recibidos y el pago completo.
- **Caja:** abre y cierra turnos, anota gastos y retiros, cuenta el efectivo y revisa por separado los medios digitales. El registro de sueldos es manual y está sujeto al efectivo esperado del turno.
- **Devoluciones y cambios:** vincula una nota con la operación original y registra el importe acordado y el dinero que realmente entra o sale. Por ejemplo, si se reconoce S/ 90 de una venta de S/ 100, los S/ 10 no devueltos no se convierten automáticamente en ganancia.
- **Reportes y copias:** exporta reportes diarios, semanales (lunes a sábado) o mensuales en Excel `.xls` y crea respaldos manuales para recuperarlos en otra base vacía.
- **Consulta de inventario:** desde Reportes exporta el catálogo, los saldos de todos los almacenes y las listas a Excel. Es un archivo de consulta; para recuperar datos usa la copia de Respaldos.

Los comprobantes sirven para **control interno**: la aplicación no emite comprobantes electrónicos a SUNAT ni comprueba pagos con el banco. El registro de sueldos no calcula planillas.

La aplicación permite registrar una venta aunque el stock figure en cero, sin generar existencias negativas. Por eso conviene contrastar el registro con la mercancía efectivamente entregada.

## Cómo empezar

1. Extrae el paquete de la versión 1.0.0 completo en una carpeta del equipo Windows.
2. Abre `CuadreYStock.exe` y conserva junto a él las carpetas `app` y `runtime`. El paquete incluye Java.
3. Conecta con PostgreSQL y utiliza un esquema nuevo para las pruebas. Consulta `LEEME-PRIMERO.md` del paquete.
4. Usa productos, pagos y clientes ficticios. Si encuentras un problema, anota los pasos y el mensaje mostrado.

La versión incluye una herramienta opcional para preparar PostgreSQL. La instalación interactiva en un equipo limpio y la recuperación completa con una cuenta limitada aún deben probarse. Encontrarás el procedimiento y sus límites en [preparación de PostgreSQL](docs/ISSUE-1-MEJORAS.md#preparar-postgresql-en-windows).

Para preparar la actualización desde una beta o la versión 1.0, conserva cada versión en su propia carpeta y sigue el [procedimiento de actualización y reversión](docs/ACTUALIZAR.md). Cierra los turnos, detén las escrituras y ensaya con una copia restaurada en otra base vacía del mismo servidor antes de decidir el cambio. El Excel de inventario es solo de consulta; para recuperar datos se necesita el respaldo manual de PostgreSQL. Las copias y los reportes contienen información del negocio y la aplicación no los cifra.

## Estado de la versión

La suite de la versión 1.0.0 ejecutó **131 pruebas sin fallos ni omisiones** con PostgreSQL aislado. Incluyó respaldo y recuperación, comprobaciones de reintentos, migración de SKU y reporte semanal. El ejecutable abrió y se conectó a una base temporal; se revisaron sus pantallas principales y el prefijo de factura. Los recorridos completos todavía requieren aceptación manual en el equipo del negocio.

Los reportes calculan el stock al final del período elegido. El historial de estado y abonos se registra desde la migración 13; cuando no hay datos anteriores, el reporte indica **«no disponible»**.

En Stock, busca por nombre o SKU y selecciona un producto con un clic para aumentar, reducir o configurar la alerta mínima. Los ajustes requieren motivo y conservan las reservas. Para un artículo sin existencias registradas, «Aumentar stock» permite registrar el stock inicial.

Antes de considerar el uso real falta:

- Probar los recorridos y la recuperación en el equipo Windows del negocio, con su configuración y permisos.
- Completar la aceptación de pantallas, reportes y operaciones con el encargado.
- Definir gastos con documento, consulta comercial general paginada y cómo corregir compras confirmadas sin perder el historial.
- Medir el comportamiento con el volumen real y preparar, en una etapa posterior, usuarios, sedes y conexiones seguras.

La candidata admite fotos de artículos. El detalle de las mejoras está en [beta 0.1.6](docs/BETA-0.1.6.md) y [mejoras del issue 1](docs/ISSUE-1-MEJORAS.md); el seguimiento completo está en el [plan actual](docs/PLAN-ACTUAL.md) y las [condiciones de aceptación](docs/BETA-ACEPTACION.md).

## Desarrollo

El proyecto utiliza **Java 21 o superior, JavaFX, Maven y PostgreSQL**. Abre la carpeta o el archivo `pom.xml` como proyecto Maven. Apache POI se utiliza para los reportes `.xls`.

```bash
mvn test
```

Las pruebas de integración se omiten si no se configura `STOCK_TEST_DB=true`. Utilizan una base desechable y crean y eliminan esquemas de prueba; la prueba de recuperación también necesita `STOCK_TEST_PGBIN`. Consulta [estado y operación](docs/ESTADO-Y-OPERACION.md) antes de ejecutarlas y conserva las credenciales fuera del repositorio.

Después de ejecutar las pruebas, `tools/Construir-Version.ps1` prepara el paquete mediante Maven y un JDK con `jpackage`. El empaquetador requiere la huella del certificado para distribución. Para un ensayo interno usa `-SoloPruebasSinFirma`. [Guía de firma y verificación](docs/FIRMA-WINDOWS.md).

El empaquetador también admite `-InstaladorPostgres` para incluir un instalador de EnterpriseDB con firma válida. La preparación detecta este archivo, pero la instalación completa en Windows limpio y la conservación de datos durante una actualización aún no están verificadas; esta opción por sí sola no satisface el asistente completo solicitado.

## Documentación

- [Reportes y pago de sueldos](docs/REPORTES-Y-SUELDOS.md)
- [Preparación de PostgreSQL y cuenta limitada](docs/PREPARACION-POSTGRESQL.md)
- [Actualizar sin perder movimientos](docs/ACTUALIZAR.md)
- [Copias manuales y recuperación](docs/RESPALDOS.md)
- [Catálogo](docs/CATALOGO.md) · [Stock](docs/STOCK-CONSULTAS.md) · [Compras](docs/COMPRAS.md) · [Devoluciones y cambios](docs/DEVOLUCIONES-Y-CAMBIOS.md)
- [Clases y responsabilidades](docs/CLASES.md) · [Pruebas y seguridad](README-PRUEBAS-SEGURIDAD.md)
- [Guía de usuario 0.1.4](docs/GUIA-USUARIO-014.md): describe el circuito anterior; los reportes, sueldos y mejoras posteriores se detallan en los documentos específicos.
