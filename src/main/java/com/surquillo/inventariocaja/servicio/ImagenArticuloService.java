package com.surquillo.inventariocaja.servicio;

import javax.sql.DataSource;
import javax.imageio.ImageIO;
import java.nio.file.*;
import java.io.*;
import java.sql.*;

public final class ImagenArticuloService {
    private final DataSource ds;
    public ImagenArticuloService(DataSource ds){this.ds=ds;}
    public record Foto(byte[] datos,long version){}
    public Foto leer(String sku) throws SQLException {
        try(var c=ds.getConnection();var p=c.prepareStatement("SELECT datos,version FROM catalogo_imagen WHERE sku=?")){
            p.setString(1,sku);
            try(var r=p.executeQuery()){return r.next()?new Foto(r.getBytes(1),r.getLong(2)):new Foto(null,0);}
        }
    }
    public void guardar(String sku,long version,Path archivo) throws Exception {
        byte[] datos;
        try(var in=Files.newInputStream(archivo)){datos=in.readNBytes(5242881);}
        if(datos.length>5242880)throw new IOException("Máximo 5 MiB");
        try(var in=new javax.imageio.stream.MemoryCacheImageInputStream(new ByteArrayInputStream(datos))){
            var lectores=ImageIO.getImageReaders(in);
            if(!lectores.hasNext())throw new IOException("Imagen inválida");
            var lector=lectores.next();
            try {
                lector.setInput(in);
                if(!java.util.Set.of("PNG","JPEG").contains(lector.getFormatName().toUpperCase(java.util.Locale.ROOT))
                    || (long)lector.getWidth(0)*lector.getHeight(0)>16000000)throw new IOException("Usa JPEG o PNG de hasta 16 megapíxeles");
                lector.read(0);
            } finally {lector.dispose();}
        }
        String sql=version==0?"INSERT INTO catalogo_imagen(datos,sku) VALUES (?,?) ON CONFLICT DO NOTHING":
            "UPDATE catalogo_imagen SET datos=?,version=version+1 WHERE sku=? AND version=?";
        try(var c=ds.getConnection();var p=c.prepareStatement(sql)){
            p.setBytes(1,datos);p.setString(2,sku);if(version!=0)p.setLong(3,version);
            if(p.executeUpdate()!=1)throw new IllegalArgumentException("La foto cambió. Vuelve a abrir el artículo.");
        }
    }
}
