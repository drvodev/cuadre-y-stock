package com.surquillo.inventariocaja.vista;

import com.surquillo.inventariocaja.controlador.ReporteController;
import com.surquillo.inventariocaja.servicio.ReporteService;
import javafx.concurrent.Task;
import javafx.scene.Parent;
import javafx.scene.control.*;
import javafx.scene.layout.FlowPane;
import javafx.stage.FileChooser;
import java.time.*;

public final class ReporteView {
    private final SesionBeta sesion;
    public ReporteView(SesionBeta sesion) { this.sesion=sesion; }
    public Parent crear() {
        var fecha=new DatePicker(LocalDate.now(sesion.reloj));
        var periodo=new ComboBox<String>(); periodo.getItems().setAll("Día seleccionado","Semana (lunes a sábado)","Mes seleccionado");periodo.setValue("Día seleccionado");
        var estado=new Label("El archivo contendrá información del negocio. Elige una ubicación protegida.");estado.setWrapText(true);
        var generar=new Button("Guardar reporte Excel (.xls)");
        var inventario=new Button("Exportar catálogo y stock (.xls)");
        inventario.setOnAction(e->Ui.accion(()->{
            var elegir=new FileChooser();elegir.setTitle("Exportar catálogo y stock");
            elegir.getExtensionFilters().add(new FileChooser.ExtensionFilter("Excel 97-2003 (*.xls)","*.xls"));
            elegir.setInitialFileName("catalogo-stock-"+LocalDate.now(sesion.reloj)+".xls");
            var archivo=elegir.showSaveDialog(inventario.getScene().getWindow());if(archivo==null)return;
            var tarea=new Task<Void>() { protected Void call() throws Exception {
                new ReporteService(sesion.ds).exportarCatalogoStock(archivo.toPath());return null;
            }};
            inventario.setDisable(true);estado.setText("Exportando catálogo y stock…");
            tarea.setOnSucceeded(x->{inventario.setDisable(false);estado.setText("Archivo de consulta guardado: "+archivo.getAbsolutePath()+". Para restaurar usa Respaldos.");});
            tarea.setOnFailed(x->{inventario.setDisable(false);estado.setText("No se pudo exportar. Comprueba que el archivo no exista, los permisos y la conexión.");});
            var hilo=new Thread(tarea,"exportacion-inventario");hilo.setDaemon(true);hilo.start();
        }));
        generar.setOnAction(e->Ui.accion(()->{
            if(fecha.getValue()==null)throw new IllegalArgumentException("Selecciona una fecha.");
            LocalDate dia=fecha.getValue();boolean mensual=periodo.getValue().equals("Mes seleccionado");boolean semanal=periodo.getValue().startsWith("Semana");
            var elegir=new FileChooser();elegir.setTitle("Guardar reporte");
            elegir.getExtensionFilters().add(new FileChooser.ExtensionFilter("Excel 97-2003 (*.xls)","*.xls"));
            elegir.setInitialFileName("cuadre-"+(mensual?YearMonth.from(dia):semanal?"semana-"+ReporteController.periodoSemanal(dia).inicio():dia)+".xls");
            var archivo=elegir.showSaveDialog(generar.getScene().getWindow());if(archivo==null)return;
            var tarea=new Task<Void>() { protected Void call() throws Exception {
                var controlador=new ReporteController(new ReporteService(sesion.ds));
                if(mensual)controlador.mensual(YearMonth.from(dia),archivo.toPath());else if(semanal)controlador.semanal(dia,archivo.toPath());else controlador.diario(dia,archivo.toPath());return null;
            }};
            generar.setDisable(true);estado.setText("Generando reporte…");
            tarea.setOnSucceeded(x->{generar.setDisable(false);estado.setText("Reporte guardado: "+archivo.getAbsolutePath());});
            tarea.setOnFailed(x->{generar.setDisable(false);estado.setText("No se pudo guardar el reporte. Comprueba el nombre, los permisos y la conexión.");});
            var hilo=new Thread(tarea,"reporte-excel");hilo.setDaemon(true);hilo.start();
        }));
        var titulo=new Label("Reportes");titulo.getStyleClass().add("page-title");
        return Ui.desplazar(Ui.panel(titulo,new Label("Elige un día, una semana de lunes a sábado o un mes. El domingo selecciona la semana anterior. Caja usa la fecha operativa del turno."),
                new FlowPane(10,10,periodo,fecha,generar),new Label("El archivo de consulta no es una copia restaurable."),inventario,estado));
    }
}
