package com.surquillo.inventariocaja.vista;

import com.surquillo.inventariocaja.repositorio.ListaStockRepository;
import com.surquillo.inventariocaja.repositorio.ListaStockRepository.Articulo;
import com.surquillo.inventariocaja.modelo.stock.Variante;
import javafx.scene.Parent;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import java.math.BigDecimal;

public class ListaStockView {
    private final SesionBeta sesion;
    private final ListaStockRepository lista;
    private final TableView<Articulo> tabla = new TableView<>();
    private final TextField buscar = Ui.campo("Buscar por nombre o SKU");
    private final TextField almacen = Ui.campo("Almacén");
    private final ComboBox<String> precio = new ComboBox<>();
    private final ComboBox<ListaStockRepository.Estado> estado=new ComboBox<>();
    private final Button mas = new Button("Mostrar más");
    private String cursor = "";
    private final javafx.beans.property.StringProperty almacenConfirmado=new javafx.beans.property.SimpleStringProperty("");
    private java.util.UUID ajusteRapidoId=java.util.UUID.randomUUID();
    public ListaStockView(SesionBeta sesion) {
        this.sesion = sesion;
        lista = new ListaStockRepository(sesion.ds);
    }
    public Parent crear() {
        var titulo = new Label("Stock"); titulo.getStyleClass().add("page-title");
        almacen.setText("Surquillo"); precio.getItems().setAll("Precio sugerido", "Costo"); precio.getSelectionModel().selectFirst();
        estado.getItems().setAll(ListaStockRepository.Estado.values());estado.setValue(ListaStockRepository.Estado.TODOS);
        estado.setOnAction(e->Ui.accion(this::refrescar));
        tabla.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        tabla.getColumns().add(Ui.columna("SKU", Articulo::sku, 180));
        tabla.getColumns().add(Ui.columna("Producto", Articulo::producto, 420));
        tabla.getColumns().add(Ui.columna("Unidad", Articulo::unidad, 120));
        tabla.getColumns().add(Ui.columna("Disponibilidad", a -> a.disponible() == null ? "Sin stock inicial" : a.disponible().stripTrailingZeros().toPlainString(), 150));
        var columnaPrecio = Ui.<Articulo>columna("", a -> soles(esCosto() ? a.costo() : a.sugerido()), 150);
        columnaPrecio.textProperty().bind(precio.valueProperty()); tabla.getColumns().add(columnaPrecio);
        precio.setOnAction(e -> tabla.refresh());
        tabla.setPrefHeight(320); tabla.setPlaceholder(new Label("Sin productos para esta búsqueda."));
        var editar = Ui.boton("Editar precio", this::editar);
        editar.disableProperty().bind(tabla.getSelectionModel().selectedItemProperty().isNull());
        var vistaStock=new StockView(sesion.stock);
        var gestion = new TitledPane("Más opciones e historial del producto", vistaStock.crear());
        gestion.setExpanded(false);
        var seleccionado=new Label("Selecciona un producto con un clic para gestionar su stock.");
        tabla.getSelectionModel().selectedItemProperty().addListener((o, anterior, actual)->{
            if(actual==null){seleccionado.setText("Selecciona un producto con un clic para gestionar su stock.");return;}
            seleccionado.setText("Producto seleccionado: "+actual.producto()+" · "+actual.unidad());
            vistaStock.seleccionar(actual.sku(),almacenAplicado);
        });
        tabla.setRowFactory(t->{
            var fila=new TableRow<Articulo>();
            fila.setOnMouseClicked(e->{if(e.getClickCount()==2 && !fila.isEmpty() && !gestion.isDisabled())gestion.setExpanded(true);});
            return fila;
        });
        gestion.disableProperty().bind(tabla.getSelectionModel().selectedItemProperty().isNull().or(almacen.textProperty().isNotEqualTo(almacenConfirmado)));
        var aumentar=Ui.boton("Aumentar stock",()->ajusteRapido(true));
        var reducir=Ui.boton("Reducir stock",()->ajusteRapido(false));
        var minimo=Ui.boton("Alerta de mínimo",this::configurarMinimo);
        minimo.disableProperty().bind(tabla.getSelectionModel().selectedItemProperty().isNull());
        aumentar.disableProperty().bind(tabla.getSelectionModel().selectedItemProperty().isNull());
        reducir.disableProperty().bind(tabla.getSelectionModel().selectedItemProperty().isNull());
        buscar.setOnAction(e -> Ui.accion(this::refrescar)); almacen.setOnAction(e -> Ui.accion(this::refrescar));
        mas.setOnAction(e -> Ui.accion(() -> cargar(true)));
        var filtros = new FlowPane(10, 8, buscar, new Label("Almacén"), almacen, Ui.boton("Buscar", this::refrescar), estado, precio);
        refrescar();
        return Ui.desplazar(Ui.panel(titulo, filtros, tabla, seleccionado, new FlowPane(8, 8, aumentar, reducir, minimo, editar, mas), gestion));
    }
    private void configurarMinimo() {
        verificarAlmacen(); var articulo=tabla.getSelectionModel().getSelectedItem();
        var dialogo=new TextInputDialog();dialogo.setTitle("Alerta de stock mínimo");
        dialogo.setHeaderText(articulo.producto());dialogo.setContentText("Cantidad mínima ("+articulo.unidad()+")");
        var valor=Ui.tema(dialogo).showAndWait();if(valor.isEmpty())return;
        sesion.stock.configurarMinimo(articulo.sku(),almacenAplicado,Ui.numero(valor.get()));
        Ui.informar("Alerta de mínimo guardada.");
    }
    private void ajusteRapido(boolean aumentar) {
        verificarAlmacen();
        var articulo=tabla.getSelectionModel().getSelectedItem();
        if(articulo.disponible()==null){
            if(!aumentar)throw new IllegalArgumentException("Este producto aún no tiene stock inicial.");
            var inicial=new TextInputDialog("0");inicial.setTitle("Registrar stock inicial");inicial.setHeaderText(articulo.producto());inicial.setContentText("Cantidad inicial");
            var valor=Ui.tema(inicial).showAndWait();if(valor.isEmpty())return;
            sesion.stock.iniciar(ajusteRapidoId,articulo.sku(),almacenAplicado,Ui.numero(valor.get()));
            ajusteRapidoId=java.util.UUID.randomUUID();refrescar();return;
        }
        var dialogo=new TextInputDialog("1");dialogo.setTitle("Ajustar disponibilidad");
        dialogo.setHeaderText(articulo.producto()+" · Disponible: "+articulo.disponible().toPlainString());
        dialogo.setContentText(aumentar?"Cantidad a aumentar":"Cantidad a reducir");
        var valor=Ui.tema(dialogo).showAndWait();if(valor.isEmpty())return;
        var diferencia=Ui.numero(valor.get());if(diferencia.signum()<=0)throw new IllegalArgumentException("La cantidad debe ser positiva.");
        var nuevo=aumentar?articulo.disponible().add(diferencia):articulo.disponible().subtract(diferencia);
        if(nuevo.signum()<0)throw new IllegalArgumentException("La disponibilidad no puede ser negativa.");
        var razon=new TextInputDialog();razon.setTitle("Motivo del ajuste");razon.setHeaderText("Indica por qué cambió la existencia física.");
        var motivo=Ui.tema(razon).showAndWait();if(motivo.isEmpty())return;
        if(!Ui.confirmar("¿Cambiar la disponibilidad de "+articulo.disponible().toPlainString()+" a "+nuevo.toPlainString()+"?"))return;
        sesion.stock.ajustarDisponible(ajusteRapidoId,articulo.sku(),almacenAplicado,articulo.disponible(),nuevo,motivo.get());
        ajusteRapidoId=java.util.UUID.randomUUID();refrescar();
    }
    private void verificarAlmacen() {
        if(almacenAplicado==null || !almacen.getText().strip().equals(almacenAplicado))
            throw new IllegalArgumentException("El almacén cambió. Pulsa Buscar antes de continuar.");
    }
    private boolean esCosto() { return precio.getSelectionModel().getSelectedIndex() == 1; }
    private static String soles(BigDecimal n) { return n == null ? "Por definir" : "S/ " + n.setScale(2).toPlainString(); }
    public void refrescar() { cargar(false); }
    private String textoAplicado, almacenAplicado;
    private ListaStockRepository.Estado estadoAplicado;
    private void cargar(boolean continuar) {
        String texto = buscar.getText().strip(), ubicacion = almacen.getText().strip();
        if (ubicacion.isEmpty()) throw new IllegalArgumentException("Indica el almacén.");
        boolean anexar = continuar && texto.equals(textoAplicado) && ubicacion.equals(almacenAplicado) && estado.getValue()==estadoAplicado;
        var resultados = lista.buscar(ubicacion, texto, anexar ? cursor : "",estado.getValue());
        if (!anexar) tabla.getItems().clear();
        int cantidad = Math.min(100, resultados.size());
        tabla.getItems().addAll(resultados.subList(0, cantidad));
        if (cantidad > 0) cursor = resultados.get(cantidad - 1).sku();
        textoAplicado = texto; almacenAplicado = ubicacion; almacenConfirmado.set(ubicacion); estadoAplicado=estado.getValue(); mas.setVisible(resultados.size() > cantidad); mas.setManaged(mas.isVisible());
    }
    private void editar() {
        var articulo = tabla.getSelectionModel().getSelectedItem();
        var v = sesion.catalogo.buscarSku(articulo.sku()).orElseThrow();
        if (v.version() != articulo.version()) throw new IllegalArgumentException("El producto cambió. Pulsa Buscar para actualizar.");
        BigDecimal previo = esCosto() ? v.costo() : v.precioVenta();
        var dialogo = new TextInputDialog(previo == null ? "" : previo.toPlainString());
        dialogo.setTitle("Editar precio"); dialogo.setHeaderText(v.descripcion()); dialogo.setContentText(precio.getValue() + " (S/)");
        Ui.tema(dialogo).showAndWait().ifPresent(texto -> {
            var nuevo = Ui.opcional(texto);
            sesion.catalogo.actualizar(new Variante(v.sku(),v.descripcion(),v.categoria(),v.marca(),v.presentacion(),v.tipo(),
                    v.unidad(),v.permiteFraccion(),v.origen(),v.contenido(),v.unidadContenido(),esCosto()?v.precioVenta():nuevo,
                    esCosto()?nuevo:v.costo(),v.activo(),v.version(),v.atributos()));
            refrescar();
        });
    }
}
