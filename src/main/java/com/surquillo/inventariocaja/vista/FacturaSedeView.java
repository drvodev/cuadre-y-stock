package com.surquillo.inventariocaja.vista;

import javafx.scene.control.*;
import javafx.scene.Parent;
import java.util.UUID;
import javax.sql.DataSource;
import java.sql.SQLException;

public final class FacturaSedeView {
    private final DataSource ds;
    private final TextArea historial=new TextArea();
    public FacturaSedeView(DataSource ds){this.ds=ds;}
    public Parent crear(){
        var sede=new ComboBox<String>();sede.setEditable(true);sede.setPromptText("Sede solicitante");
        var numero=Ui.campo("Número de factura F…");
        var datos=Ui.campo("Datos de facturación");
        var detalle=Ui.campo("Descripción breve");
        historial.setEditable(false);
        var guardar=Ui.boton("Registrar factura para otra sede",()->{
            var tienda=sede.getEditor().getText().strip();var doc=numero.getText().strip().toUpperCase(java.util.Locale.ROOT);
            if(tienda.isBlank() || !doc.matches("F.+") || datos.getText().isBlank() || detalle.getText().isBlank())
                throw new IllegalArgumentException("Completa los datos y el número de factura con F.");
            try(var c=ds.getConnection();var p=c.prepareStatement("INSERT INTO factura_sede(id,sede,numero,datos,descripcion) VALUES(?,?,?,?,?)")){
                p.setObject(1,UUID.randomUUID());p.setString(2,tienda);p.setString(3,doc);p.setString(4,datos.getText().strip());p.setString(5,detalle.getText().strip());p.executeUpdate();
            }catch(SQLException ex){throw new IllegalArgumentException("Revisa si el número ya existe y comprueba la conexión.");}
            numero.clear();datos.clear();detalle.clear();cargar(sede);
        });
        cargar(sede);
        return Ui.desplazar(Ui.panel(new Label("Registro interno de facturas solicitadas por otra sede. Sin cobro ni salida de stock local."),
            sede,numero,datos,detalle,guardar,new Label("Historial de las últimas 100 solicitudes"),historial,Ui.boton("Actualizar",()->cargar(sede))));
    }
    private void cargar(ComboBox<String> sede){
        try(var c=ds.getConnection();var s=c.createStatement()){
            try(var r=s.executeQuery("SELECT DISTINCT sede FROM factura_sede ORDER BY sede")){
                sede.getItems().clear();while(r.next())sede.getItems().add(r.getString(1));
            }
            try(var r=s.executeQuery("SELECT fecha,numero,sede,descripcion,datos FROM factura_sede ORDER BY fecha DESC LIMIT 100")){
                historial.clear();while(r.next())historial.appendText(r.getString(1)+" · "+r.getString(2)+" · "+r.getString(3)+" · "+r.getString(4)+" · "+r.getString(5)+"\n");
            }
        }catch(SQLException e){throw new IllegalStateException("No se pudo abrir el historial de facturas de otras sedes.");}
    }
}
