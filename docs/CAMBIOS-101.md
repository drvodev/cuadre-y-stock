# Cuadre y Stock 1.0.1 para Windows

## Si ya tienes la aplicación

Lee LEEME-PRIMERO.md. Usa el ZIP de actualización, con Java incluido. No reinstales PostgreSQL. Elige la base restaurada y el mismo esquema. Cuando se solicite, confirma la copia previa, elige una carpeta protegida y la carpeta bin de PostgreSQL. La migración 16 agrega tablas y columnas. Si cancelas o falla la copia, no se aplica la actualización. Para migrar se requieren herramientas locales compatibles. Conserva la base original.

## Equipos nuevos

El paquete completo incluye el instalador EDB de PostgreSQL 17 para Windows x64. En PowerShell, desde la carpeta extraída, ejecuta ./Instalar.ps1 -Modo Nueva. Si falta el servidor, el asistente oficial permite configurar el servicio y su carpeta de datos fuera de la aplicación. Instala servidor y herramientas de consola. Stack Builder es opcional. Usa el puerto 5432 o indica -Puerto. El asistente solicita la clave del administrador local y una clave nueva para el usuario limitado. Crea la base cuadre_stock y el esquema tienda para cuadre_app. Al conectar desde el ejecutable se aplican las migraciones. Si los nombres existen, el asistente se detiene. Comprueba qué se creó antes de reintentar. Para una conexión existente o remota abre directamente CuadreYStock.exe. Los respaldos integrados requieren PostgreSQL local.

## Cambios de uso

- En Catálogo, doble clic para ver o reemplazar la foto. Se almacena el archivo original en PostgreSQL, incluidos sus metadatos. Se admite PNG o JPEG de hasta 5 MiB y 16 megapíxeles.
- Activa la comisión en Catálogo e indica soles por unidad. Al añadir una línea puedes desactivarla con motivo. El cálculo usa la tarifa al confirmar la venta y redondea por línea. Se muestran ventas directas y reemplazos, con ajustes por notas y anulaciones en el turno que las registra. Se excluyen separaciones. Pagar una comisión sigue siendo un movimiento manual.
- Cierre de caja propone el día siguiente y el mismo fondo inicial. Ambos se pueden editar. Corregir apunte exige motivo y dos confirmaciones para retirar apuntes manuales. Las ventas se anulan completas con devolución y elección de reingreso. Para corregir importes vuelve a registrar la operación correcta. No se borra el historial. Las compras vinculadas y las notas no admiten borrado directo.
- Ventas y abonos presenta cuatro medios. Los grupos se guardan como Transferencia y Yape. Los registros antiguos conservan Depósito y Plin. En conciliación comprueba las líneas históricas por separado.
- Factura para otra sede registra la solicitud en un historial separado sin afectar existencias ni caja local. No emite comprobantes fiscales.
- Las cantidades aparecen en formato decimal y se conservan solo los controles de ventana del sistema. Reportes permite exportar el inventario actual a Excel.
