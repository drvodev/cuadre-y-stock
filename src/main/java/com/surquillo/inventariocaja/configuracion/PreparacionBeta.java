package com.surquillo.inventariocaja.configuracion;

import javax.sql.DataSource;
public final class PreparacionBeta {
    private PreparacionBeta() {}
    public static DataSource preparar(String url,String usuario,String clave,String esquema) throws Exception {
        return preparar(url,usuario,clave,esquema,null,null);
    }
    public static final class RequiereCopia extends Exception {}
    public static DataSource preparar(String url,String usuario,String clave,String esquema,java.nio.file.Path carpeta,java.nio.file.Path bin) throws Exception {
        if(esquema==null||!esquema.matches("[a-z][a-z0-9_]{0,62}")||esquema.equals("public")||esquema.startsWith("pg_"))
            throw new IllegalArgumentException("Elige un esquema: letras minúsculas, números y guion bajo; por ejemplo cuadre_pruebas");
        if(url.contains("currentSchema="))throw new IllegalArgumentException("Configura el esquema por separado");
        var base=new ConexionPostgres(url,usuario,clave);
        try(var c=base.getConnection();var p=c.prepareStatement("SELECT 1 FROM pg_namespace WHERE nspname=?")) {
            p.setString(1,esquema);
            try(var r=p.executeQuery()) {
                if(!r.next()) try(var s=c.createStatement()) { s.execute("CREATE SCHEMA IF NOT EXISTS "+esquema); }
            }
        }
        var ds=new ConexionPostgres(url+(url.contains("?")?"&":"?")+"currentSchema="+esquema,usuario,clave);
        MigracionesPostgres.aplicar(ds,()->{
            if(carpeta==null || bin==null)throw new RequiereCopia();
            var uri=java.net.URI.create(url.substring(5));
            if(uri.getQuery()!=null)throw new IllegalArgumentException("Conexión con opciones adicionales");
            return new com.surquillo.inventariocaja.servicio.RespaldoService(uri.getHost(),
                Integer.toString(uri.getPort()<0?5432:uri.getPort()),uri.getPath().substring(1),usuario,clave,esquema,bin).crear(carpeta);
        });return ds;
    }
}
