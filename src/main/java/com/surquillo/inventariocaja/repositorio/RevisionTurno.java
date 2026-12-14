package com.surquillo.inventariocaja.repositorio;

import javax.sql.DataSource;
import java.math.BigDecimal;
import java.util.UUID;
import java.sql.SQLException;

public record RevisionTurno(DataSource ds) {
    public void anularManual(UUID turno,long version,UUID movimiento,String motivo){
        if(motivo==null || motivo.isBlank())throw new IllegalArgumentException("Indica un motivo.");
        try(var c=ds.getConnection()){
            c.setAutoCommit(false);
            try(var bloqueo=c.createStatement();
                var caja=c.prepareStatement("UPDATE caja_turno SET version=version+1 WHERE id=? AND version=? AND NOT cerrado");
                var anular=c.prepareStatement("""
                    UPDATE caja_movimiento SET anulada_version=?,motivo_anulacion=?
                    WHERE id=? AND turno=? AND anulada_version IS NULL AND tipo IN ('GASTO','RETIRO','OTRO_INGRESO','COMPRA')
                    AND NOT EXISTS(SELECT FROM compra_operacion WHERE solicitud=caja_movimiento.id)
                    AND NOT EXISTS(SELECT FROM venta_solicitud WHERE id=caja_movimiento.id)
                    """)){
                bloqueo.execute("SELECT pg_advisory_xact_lock(739102815)");
                caja.setObject(1,turno);caja.setLong(2,version);
                if(caja.executeUpdate()!=1)throw new IllegalArgumentException("Actualiza el turno. Cambió o está cerrado.");
                anular.setLong(1,version+1);anular.setString(2,motivo.strip());anular.setObject(3,movimiento);anular.setObject(4,turno);
                if(anular.executeUpdate()!=1)throw new IllegalArgumentException("Solo se pueden retirar apuntes manuales sin documentos vinculados.");
                c.commit();
            }catch(Exception e){c.rollback();throw e;}
        }catch(SQLException e){throw new IllegalStateException("No se pudo corregir el turno.",e);}
    }

    public String comisiones(UUID turno){
        String sql="""
            WITH eventos AS (
                SELECT operacion,posicion,turno_comision turno,cantidad FROM venta_item
                UNION ALL SELECT x.original,d.posicion,x.turno,-d.cantidad FROM venta_correccion x
                    JOIN venta_correccion_item d ON d.correccion=x.id
                UNION ALL SELECT a.operacion,v.posicion,a.turno,-v.cantidad FROM venta_anulacion a
                    JOIN venta_item v ON v.operacion=a.operacion
            )
            SELECT o.numero,i.descripcion,sum(e.cantidad),i.comision_unidad,i.motivo_sin_comision
            FROM eventos e JOIN venta_item i USING(operacion,posicion) JOIN venta_operacion o ON i.operacion=o.id
            WHERE e.turno=? AND o.modalidad='VENTA' AND i.comision_unidad>0
            GROUP BY o.id,i.operacion,i.posicion HAVING sum(e.cantidad)<>0 ORDER BY o.fecha,i.posicion
            """;
        try(var c=ds.getConnection();var p=c.prepareStatement(sql)){
            p.setObject(1,turno);
            var detalle=new StringBuilder();var total=new BigDecimal("0.00");
            try(var r=p.executeQuery()){
                while(r.next()){
                    var unidades=r.getBigDecimal(3);var tarifa=r.getBigDecimal(4);var motivo=r.getString(5);
                    var importe=motivo.isBlank()?unidades.multiply(tarifa).setScale(2,java.math.RoundingMode.HALF_UP):BigDecimal.ZERO;
                    total=total.add(importe);
                    detalle.append(r.getString(1)).append(" · ").append(r.getString(2)).append(" · ")
                        .append(unidades.toPlainString()).append(" × S/ ").append(tarifa.toPlainString())
                        .append(motivo.isBlank()?" = S/ "+importe.toPlainString():" · Desactivada por "+motivo).append('\n');
                }
            }
            return detalle+"Total S/ "+total.toPlainString();
        }catch(SQLException e){throw new IllegalStateException("No se pudieron consultar las comisiones.",e);}
    }
}
