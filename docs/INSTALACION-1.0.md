# Cuadre y Stock 1.0.0: instalación y primera prueba

1. Extrae el ZIP completo en una carpeta del equipo Windows. No muevas el ejecutable fuera de la carpeta: necesita `app` y `runtime` a su lado. No necesitas instalar Java.
2. Instala PostgreSQL y crea una base accesible con un usuario autorizado. PostgreSQL no viene incluido. El script `Preparar-PostgreSQL.ps1` es opcional; consulta `PREPARACION-POSTGRESQL.md` en el repositorio para sus pasos y permisos.
3. Abre `CuadreYStock.exe`, introduce servidor, puerto, base, usuario y contraseña, y elige un esquema nuevo para las primeras pruebas, por ejemplo `cuadre_pruebas`. La contraseña se usa durante la sesión y no se guarda en las preferencias.
4. Comprueba primero con productos, importes y clientes ficticios: catálogo, stock, venta, separación y abono, compra, devolución, cierre de caja y reportes. Verifica los resultados con el encargado.
5. Crea una copia manual desde Respaldos y comprueba su restauración en otra base nueva y vacía. Las copias y reportes no están cifrados: guárdalos en una ubicación protegida.

La aplicación no emite comprobantes electrónicos a SUNAT, no comprueba pagos bancarios y no calcula planillas. Una venta puede registrarse con stock disponible cero; verifica la entrega física. Esta versión aún requiere aceptación del flujo y recuperación en el equipo del negocio. Antes de actualizar cualquier base existente, crea una copia y verifica que puedas restaurarla; no conectes versiones antiguas a un esquema actualizado.
