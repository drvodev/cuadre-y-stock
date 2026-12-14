# Actualizar sin perder movimientos

Consulta CAMBIOS-102.md para la edición avanzada y CAMBIOS-101.md para la instalación. Al conectar la copia antigua, confirma una segunda copia previa, selecciona una carpeta protegida y después la carpeta bin de PostgreSQL. Si cancelas, la migración no comienza.

Este procedimiento prepara el paso desde una beta o la versión 1.0 a la candidata 1.0.1 del PR 5. Es una guía propuesta: el recorrido completo, los permisos y la recuperación en el equipo del negocio deben comprobarse antes de usarlo con datos reales. No se afirma aquí que la candidata haya pasado pruebas o esté publicada.

## Antes de comenzar

1. Conserva la versión que funciona y la nueva en **carpetas separadas**. Mantén cada ejecutable junto a sus propias carpetas `app` y `runtime`; no sobrescribas la instalación anterior.
2. Identifica y anota servidor, base y nombre exacto del esquema actual. El procedimiento de respaldos de esta versión usa el mismo servidor local. Prepara herramientas PostgreSQL compatibles y los permisos necesarios; solicita a un administrador que cree una base destino distinta y vacía.
3. Coordina una ventana de mantenimiento: cierra todos los turnos de caja y detén ventas, compras, ajustes y cualquier otra escritura de todos los puestos. Comprueba que nadie siga modificando la base. No vuelvas a operar durante el corte y la decisión final.
4. Desde la **versión anterior**, abre Respaldos y crea una copia manual del esquema en una ubicación protegida. Conserva el archivo y la instalación anterior. La copia contiene datos del negocio y la aplicación no la cifra.

La exportación de inventario a Excel `.xls` sirve para consulta. **No es un respaldo restaurable** y no sustituye el archivo de Respaldos de PostgreSQL. Usa únicamente copias de origen confiable.

## Ensayar la actualización con una copia

1. Con la versión anterior conectada al origen, elige la copia manual y restáurala en la base nueva, distinta y vacía del **mismo servidor**, sin conexiones de otros usuarios. La aplicación no crea esa base por ti ni reemplaza la base original.
2. Abre primero la base recuperada con la versión anterior y el **mismo nombre de esquema que tenía el origen**. Comprueba que se puedan consultar artículos, saldos físicos y reservados, compras, ventas, separaciones, pagos y cierres. Compara totales, referencias y fechas con el origen y registra el resultado.
3. Cierra la versión anterior y abre la candidata 1.0.1 desde su carpeta separada. Conecta **solo a la base de ensayo recuperada**, con el nombre de esquema original, y deja que compruebe y aplique las migraciones que correspondan. Una versión anterior no debe conectarse a ese esquema una vez actualizado.
4. Prueba con datos de demostración o según un plan controlado: consulta catálogo y existencias, operaciones y separaciones; revisa caja y cierres, compras, devoluciones, reportes y recuperación. Compara saldos y totales antes y después. Documenta cualquier diferencia y no continúes hasta entenderla.

## Elegir el corte definitivo

Si durante el ensayo se reanudaron operaciones en la base original, la copia ensayada quedó desactualizada. Cierra nuevamente los turnos, detén todas las escrituras, crea una **copia final** y repite su restauración en otra base distinta y vacía, las comprobaciones con la versión anterior y el ensayo con la nueva. No uses una copia anterior como si contuviera los movimientos posteriores.

Una vez conciliada la copia final y terminado el ensayo, acuerda con el responsable qué base será la de trabajo y verifica explícitamente servidor, base, esquema y versión antes de permitir nuevas operaciones. Mantén la base original, el respaldo final y la instalación anterior protegidos y sin escrituras mientras se decide el cambio. Deja constancia de la hora de corte, la copia y la base elegidas.

## Reversión y movimientos posteriores

Antes de autorizar escrituras en la base actualizada, es posible volver a la versión anterior apuntándola a la base original que se mantuvo sin cambios; comprueba los datos del corte. No abras con ella el esquema que la versión nueva ya migró.

Si se registraron movimientos después de habilitar la versión nueva, volver directamente a la copia anterior u operar sobre la base original dejaría fuera esos movimientos. Detén las escrituras, conserva la base actualizada completa y crea una copia adicional. Identifica y concilia todas las operaciones posteriores al corte. Define y verifica con el responsable un procedimiento de recuperación o registro de esos movimientos antes de volver a operar; no se presupone una migración inversa automática ni se borran datos para resolverlo.

Si no es posible comprobar qué quedó confirmado, mantén detenida la operación y consulta los historiales antes de repetir cobros, entregas o compras. Una reversión solo queda completa cuando se han conciliado los movimientos posteriores y el responsable ha confirmado la base y versión que se usarán.

## Referencias

- [Copias manuales y recuperación](RESPALDOS.md): requisitos, restricciones y comprobaciones del respaldo.
- [Preparación de PostgreSQL y cuenta limitada](PREPARACION-POSTGRESQL.md): permisos y consideraciones del entorno.
- [Mejoras y límites de la versión](ISSUE-1-MEJORAS.md).
