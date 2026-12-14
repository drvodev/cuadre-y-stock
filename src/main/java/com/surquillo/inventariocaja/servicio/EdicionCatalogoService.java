package com.surquillo.inventariocaja.servicio;

import com.surquillo.inventariocaja.configuracion.UnidadTrabajoPostgres;
import com.surquillo.inventariocaja.excepcion.ValidacionException;
import com.surquillo.inventariocaja.modelo.stock.Variante;
import java.sql.*;
import java.util.*;
import java.util.function.Predicate;
import javax.sql.DataSource;

public final class EdicionCatalogoService {
    private final UnidadTrabajoPostgres unidad;
    public EdicionCatalogoService(DataSource ds) { unidad=new UnidadTrabajoPostgres(ds); }

    private static String detalle(String sku,String medida,boolean fraccion) {
        return sku+" · "+medida+" · "+(fraccion?"admite fracciones":"solo enteros");
    }

    public boolean corregir(Variante v,String codigo,String medida,boolean fraccion,String motivo,
                            Predicate<String> confirmar) {
        String sku=codigo.strip().toUpperCase(Locale.ROOT), nombre=medida.strip(), razon=motivo.strip();
        if(sku.isBlank() || nombre.isBlank() || razon.isBlank())
            throw new ValidacionException("Indica SKU, unidad y motivo de la corrección.");
        if(sku.equals(v.sku()) && nombre.equals(v.unidad()) && fraccion==v.permiteFraccion())
            throw new ValidacionException("No hay cambios que guardar.");
        String resumen=v.descripcion()+"\nAntes  "+detalle(v.sku(),v.unidad(),v.permiteFraccion())
            +"\nDespués  "+detalle(sku,nombre,fraccion)+"\nMotivo  "+razon;
        if(!confirmar.test(resumen+"\n¿Son correctos los cambios?"))return false;
        if(!confirmar.test(resumen+"\nLas cantidades se mantienen sin conversión. El cambio quedará registrado. ¿Aplicar ahora?"))return false;
        try {
            return unidad.ejecutar(()->{
                try(var c=unidad.getConnection()){
                    aplicar(c,v,sku,nombre,fraccion,razon);
                    return true;
                }
            });
        } catch(ValidacionException e){throw e;}
        catch(SQLException e){
            if("23505".equals(e.getSQLState()))throw new ValidacionException("Ese SKU existe o ya se utilizó.");
            throw new ValidacionException("Revisa la conexión y el historial antes de reintentar la corrección.",e);
        } catch(Exception e){throw new ValidacionException("No se pudo verificar la corrección.",e);}
    }

    private void aplicar(Connection c,Variante v,String sku,String nombre,boolean fraccion,String motivo)throws SQLException{
        String antes=v.sku();
        boolean renombrar=!antes.equals(sku);
        try(var s=c.createStatement()){
            s.execute("SET LOCAL lock_timeout='5s'");
            s.execute("SELECT pg_advisory_xact_lock(739102813)");
            s.execute("SELECT pg_advisory_xact_lock(739102817)");
            s.execute("LOCK TABLE stock_minimo IN SHARE ROW EXCLUSIVE MODE");
        }
        if(renombrar){
            if(existe(c,"SELECT 1 FROM stock_saldo WHERE sku=?",sku))
                throw new ValidacionException("El nuevo SKU ya tiene existencias registradas.");
            if(existe(c,"SELECT 1 FROM stock_reserva WHERE sku=?",antes))
                throw new ValidacionException("El SKU tiene reservas vinculadas y debe conservarse.");
        }
        if(renombrar || !nombre.equals(v.unidad())){
            for(String codigo:new LinkedHashSet<>(List.of(antes,sku))){
                if(existe(c,"SELECT 1 FROM venta_item WHERE sku=?",codigo)
                    || existe(c,"SELECT 1 FROM compra_item WHERE sku=?",codigo))
                    throw new ValidacionException("Hay ventas o compras asociadas. Conserva el SKU y la unidad originales.");
            }
        }
        if(!fraccion && (existe(c,"SELECT 1 FROM stock_saldo WHERE sku=? AND (fisico<>trunc(fisico) OR reservado<>trunc(reservado))",antes)
            || existe(c,"SELECT 1 FROM stock_minimo WHERE sku=? AND cantidad<>trunc(cantidad)",antes)
            || existe(c,"SELECT 1 FROM stock_reserva WHERE sku=? AND estado='ACTIVA' AND (solicitada<>trunc(solicitada) OR reservada<>trunc(reservada))",antes)
            || existe(c,"SELECT 1 FROM venta_item WHERE sku=? AND cantidad<>trunc(cantidad)",antes)
            || existe(c,"SELECT 1 FROM compra_item WHERE sku=? AND cantidad<>trunc(cantidad)",antes)))
            throw new ValidacionException("Hay fracciones en stock, mínimos, reservas o documentos. No se redondeará ninguna cantidad.");
        int n=ejecutar(c,"UPDATE catalogo_variante SET sku=?,unidad=?,permite_fraccion=?,version=version+1 WHERE sku=? AND version=? AND unidad=? AND permite_fraccion=?",
                sku,nombre,fraccion,antes,v.version(),v.unidad(),v.permiteFraccion());
        if(n!=1)throw new ValidacionException("El artículo cambió. Vuelve a buscarlo antes de editar.");
        if(renombrar){
            ejecutar(c,"UPDATE stock_movimiento SET sku_original=sku WHERE sku=? AND sku_original IS NULL",antes);
            ejecutar(c,"UPDATE catalogo_creacion_solicitud SET sku=? WHERE sku=?",sku,antes);
            ejecutar(c,"UPDATE catalogo_historial SET sku=? WHERE sku=?",sku,antes);
        }
        ejecutar(c,"UPDATE stock_saldo SET sku=?,permite_fraccion=? WHERE sku=?",sku,fraccion,antes);
        if(ejecutar(c,"UPDATE catalogo_historial SET motivo_avanzado=?,usuario_bd=current_user WHERE secuencia=(SELECT max(secuencia) FROM catalogo_historial WHERE sku=?) AND posterior->>'version'=?",
                motivo,sku,Long.toString(v.version()+1))!=1)
            throw new ValidacionException("No se pudo registrar el historial. Cambios cancelados.");
    }

    private static boolean existe(Connection c,String sql,String sku)throws SQLException{
        try(var p=c.prepareStatement(sql)){
            p.setString(1,sku);
            try(var r=p.executeQuery()){return r.next();}
        }
    }
    private static int ejecutar(Connection c,String sql,Object... valores)throws SQLException{
        try(var p=c.prepareStatement(sql)){
            for(int i=0;i<valores.length;i++)p.setObject(i+1,valores[i]);
            return p.executeUpdate();
        }
    }

    public List<String> historial(String sku) {
        String sql="""
            SELECT fecha,usuario_bd,motivo_avanzado,
              anterior->>'sku', anterior->>'unidad', anterior->>'permite_fraccion',
              posterior->>'sku', posterior->>'unidad', posterior->>'permite_fraccion'
            FROM catalogo_historial WHERE sku=? AND motivo_avanzado IS NOT NULL ORDER BY secuencia DESC
            """;
        try(var c=unidad.getConnection();var p=c.prepareStatement(sql)){
            p.setString(1,sku);
            var lista=new ArrayList<String>();
            try(var r=p.executeQuery()){
                while(r.next())lista.add(r.getTimestamp(1).toLocalDateTime().withNano(0).toString().replace('T',' ')
                    +" · "+r.getString(2)+"\n"+detalle(r.getString(4),r.getString(5),r.getBoolean(6))
                    +"  →  "+detalle(r.getString(7),r.getString(8),r.getBoolean(9))+"\n"+r.getString(3));
            }
            return List.copyOf(lista);
        } catch(SQLException e){throw new ValidacionException("No se pudo consultar el historial.",e);}
    }
}
