# Cuadre y Stock 1.0.2 para Windows

Extrae el ZIP completo en una carpeta nueva y abre CuadreYStock.exe. Con PostgreSQL instalado basta el ZIP de actualización. Lee LEEME-PRIMERO.md y ensaya sobre una base restaurada. La migración 17 requiere la copia previa para bases existentes. Conserva intacta la base original para poder volver a la versión anterior antes de reanudar las ventas.

## Corregir un artículo

1. Busca el producto en Catálogo y selecciona su fila. Comprueba el SKU y la descripción. Guarda antes cualquier cambio del formulario normal.
2. Pulsa **Edición avanzada**. Corrige el SKU, la unidad de stock o la opción de fracciones. Escribe el motivo sin incluir datos personales.
3. Pulsa **Revisar cambios**. Comprueba los valores anteriores y nuevos. La segunda confirmación aplica la corrección. Puedes cancelar cualquiera de las dos sin guardar.
4. Busca el SKU vigente y abre **Historial avanzado** para consultar fecha, cuenta de PostgreSQL, motivo y los valores anteriores y nuevos. Una cuenta compartida no permite identificar a cada empleado.

## Reglas de inventario

- La unidad se corrige como etiqueta. Cambiar el texto de unidad a caja mantiene las mismas cantidades. Si necesitas convertir existencias, detente y revisa el inventario.
- Con ventas o compras vinculadas se conservan el código y la unidad. Las reservas también protegen el código. Un SKU retirado queda reservado.
- Al corregir el código se mantienen saldos, mínimos, movimientos, imagen e historial. Se conserva el código de origen de los movimientos.
- Para pasar a enteros se verifican todos los almacenes, mínimos, reservas activas y líneas de compra y venta. Una fracción incompatible impide el cambio. No se redondean las cantidades.
- Si otra persona guardó cambios entretanto, vuelve a buscar el artículo. Actualiza también las ventanas de operaciones abiertas antes de continuar.

Las consultas de compras, devoluciones y existencias históricas muestran las cantidades en decimal, por ejemplo 20, 100 y 20.125.
