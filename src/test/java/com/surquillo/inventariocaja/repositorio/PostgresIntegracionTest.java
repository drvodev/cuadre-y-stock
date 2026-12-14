package com.surquillo.inventariocaja.repositorio;

import com.surquillo.inventariocaja.modelo.stock.*;
import com.surquillo.inventariocaja.modelo.caja.*;
import com.surquillo.inventariocaja.servicio.*;
import com.surquillo.inventariocaja.excepcion.PersistenciaException;
import com.surquillo.inventariocaja.excepcion.ValidacionException;
import com.surquillo.inventariocaja.configuracion.MigracionesPostgres;
import com.surquillo.inventariocaja.configuracion.UnidadTrabajoPostgres;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.time.Clock;
import java.util.UUID;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.postgresql.ds.PGSimpleDataSource;
import static org.junit.jupiter.api.Assertions.*;

/** Requiere una instancia desechable y credenciales de prueba configuradas por entorno. */
@EnabledIfEnvironmentVariable(named="STOCK_TEST_DB",matches="true")
class PostgresIntegracionTest {
    private PGSimpleDataSource ds;
    private String esquema;
    private StockPostgresRepository stock;
    private InventarioService inventario;
    private ClaveStock clave;
    private BigDecimal n(String numero) { return new BigDecimal(numero); }
    private void igual(String esperado, BigDecimal valor) { assertEquals(0,n(esperado).compareTo(valor)); }

    @BeforeEach void preparar() throws Exception {
        ds=new PGSimpleDataSource();
        ds.setURL(System.getenv("STOCK_TEST_URL"));
        ds.setUser(System.getenv("STOCK_TEST_USER"));
        ds.setPassword(System.getenv("STOCK_TEST_PASSWORD"));
        esquema="prueba_"+UUID.randomUUID().toString().replace("-","");
        try (Connection c=ds.getConnection(); var s=c.createStatement()) { s.execute("CREATE SCHEMA "+esquema); }
        ds.setCurrentSchema(esquema);
        MigracionesPostgres.aplicar(ds);
        MigracionesPostgres.aplicar(ds);
        stock=new StockPostgresRepository(ds); inventario=new InventarioService(stock,Clock.systemUTC());
        clave=new ClaveStock("SKU-001","almacen-prueba");
    }
    @AfterEach void limpiar() throws Exception {
        if (ds == null || esquema == null) return;
        if (!esquema.matches("prueba_[a-f0-9]{32}")) throw new IllegalStateException("Esquema de prueba inválido");
        try (Connection c=ds.getConnection(); var s=c.createStatement()) { s.execute("DROP SCHEMA IF EXISTS "+esquema+" CASCADE"); }
    }
    private Variante muestra(String sku,boolean fraccion) {
        return new CatalogoService(new ProductoPostgresRepository(ds)).crear(
            new Variante(sku,"Demo","A","","","","unidad",fraccion,Variante.Origen.COMPRADO,null,"",n("10"),null,true,0));
    }
    @Test void validaMotivoYDosConfirmaciones(){
        var v=muestra("AB",false);
        var servicio=new EdicionCatalogoService(ds);
        var veces=new java.util.concurrent.atomic.AtomicInteger();
        assertThrows(ValidacionException.class,()->servicio.corregir(v,"XY","caja",true," ",p->true));
        assertThrows(ValidacionException.class,()->servicio.corregir(v,"ab","unidad",false,"igual",p->true));
        assertFalse(servicio.corregir(v,"XY","caja",true,"error",p->false));
        assertFalse(servicio.corregir(v,"XY","caja",true,"error",p->veces.incrementAndGet()==1));
        assertEquals(2,veces.get());
        assertTrue(servicio.historial("AB").isEmpty());
        assertEquals(v,new ProductoPostgresRepository(ds).buscarSku("AB").orElseThrow());
    }

    @Test void corrigeStockConHistorialSinReciclarCodigos(){
        var v=muestra(clave.sku(),false);
        var servicio=new EdicionCatalogoService(ds);
        inventario.iniciar(UUID.randomUUID(),clave,false,n("200"),"");
        stock.configurarMinimo(clave,n("20"));
        assertTrue(servicio.corregir(v," xyz ","caja",true,"Unidad mal escrita",p->true));
        var nueva=new ClaveStock("XYZ",clave.almacen());
        assertTrue(stock.buscar(clave).isEmpty());
        assertTrue(stock.buscar(nueva).orElseThrow().permiteFraccion());
        igual("200",stock.buscar(nueva).orElseThrow().fisico());
        igual("20",stock.minimo(nueva));
        assertEquals(1,stock.historial(nueva).size());
        var repo=new ProductoPostgresRepository(ds);
        assertEquals(2,repo.historial("XYZ",0,10).size());
        var actual=repo.buscarSku("XYZ").orElseThrow();
        assertEquals("caja",actual.unidad());
        assertThrows(ValidacionException.class,()->servicio.corregir(v,"ZZZ","caja",true,"antiguo",p->true));
        assertThrows(ValidacionException.class,()->servicio.corregir(actual,clave.sku(),"caja",true,"reutilizar",p->true));
        assertTrue(servicio.corregir(actual,"890","caja",true,"Segundo ajuste",p->true));
        var cambios=servicio.historial("890");
        assertEquals(2,cambios.size());
        assertTrue(cambios.getLast().contains("Unidad mal escrita"));
        assertTrue(cambios.getLast().contains(clave.sku()));
        assertTrue(cambios.getFirst().contains("XYZ"));
        assertEquals("891",new SkuAutomaticoService(ds,new CatalogoService(repo)).crear(v).sku());
    }

    @Test void impideFraccionesYConflictosSinCambiosParciales(){
        var v=muestra(clave.sku(),true);
        var servicio=new EdicionCatalogoService(ds);
        muestra("OCUPADO",false);
        inventario.iniciar(UUID.randomUUID(),clave,true,n("20"),"");
        assertThrows(ValidacionException.class,()->servicio.corregir(v,"OCUPADO","otra",true,"duplicado",p->true));
        stock.configurarMinimo(clave,n("0.5"));
        assertThrows(ValidacionException.class,()->servicio.corregir(v,"A","otra",false,"mínimo",p->true));
        stock.configurarMinimo(clave,n("1"));
        inventario.iniciar(UUID.randomUUID(),new ClaveStock(clave.sku(),"Otro"),true,n("1.25"),"");
        assertThrows(ValidacionException.class,()->servicio.corregir(v,"A","otra",false,"saldo",p->true));
        assertTrue(servicio.historial(clave.sku()).isEmpty());
        assertTrue(stock.buscar(clave).orElseThrow().permiteFraccion());
    }

    @Test void protegeReservasYRecuperaSolicitudAutomatica(){
        var v=muestra(clave.sku(),true);
        var servicio=new EdicionCatalogoService(ds);
        inventario.iniciar(UUID.randomUUID(),clave,true,n("30"),"");
        new ReservaService(stock,Clock.systemUTC(),id->{}).crear(UUID.randomUUID(),UUID.randomUUID(),
            UUID.randomUUID(),clave,n("2.5"),n("2.5"));
        assertThrows(ValidacionException.class,()->servicio.corregir(v,"OTRO","unidad",true,"reserva",p->true));
        assertThrows(ValidacionException.class,()->servicio.corregir(v,v.sku(),"unidad",false,"fracciones",p->true));
        igual("2.5",stock.buscar(clave).orElseThrow().reservado());
        var auto=new SkuAutomaticoService(ds,new CatalogoService(new ProductoPostgresRepository(ds)));
        var solicitud=UUID.randomUUID();
        var creado=auto.crear(solicitud,v);
        assertTrue(servicio.corregir(creado,"CORREGIDO","unidad",true,"etiqueta",p->true));
        assertEquals("CORREGIDO",auto.crear(solicitud,v).sku());
    }

    @Test void revierteTodoSiFallaElRegistroDeAuditoria()throws Exception{
        var v=muestra(clave.sku(),false);
        inventario.iniciar(UUID.randomUUID(),clave,false,n("10"),"");
        try(var c=ds.getConnection();var s=c.createStatement()){
            s.execute("ALTER TABLE catalogo_historial ADD CHECK(motivo_avanzado IS NULL)");
        }
        var servicio=new EdicionCatalogoService(ds);
        assertThrows(ValidacionException.class,()->servicio.corregir(v,"OTRO","caja",true,"prueba",p->true));
        assertEquals(v,new ProductoPostgresRepository(ds).buscarSku(v.sku()).orElseThrow());
        assertEquals(1,stock.historial(clave).size());
        assertFalse(stock.buscar(clave).orElseThrow().permiteFraccion());
        assertTrue(servicio.historial("OTRO").isEmpty());
        muestra("OTRO",false);
    }
    @Test void cantidadesEnDecimalSinExponentes(){
        for(String texto:java.util.List.of("20","100","200","1000","20.125")){
            var cantidad=n(texto);
            var compra=new DetalleCompra("","","Demo","unidad",cantidad,null);
            var devuelto=new DevolucionItem(0,cantidad,true);
            var venta=new ItemOperacion("","","Demo","unidad",cantidad,n("10"),"");
            for(var valor:java.util.List.of(compra.cantidad(),devuelto.cantidad(),venta.cantidad()))
                assertEquals(texto,com.surquillo.inventariocaja.vista.Ui.formato(valor));
        }
    }
    @Test void fotoReemplazableSinPerderCambiosConcurrentes(@org.junit.jupiter.api.io.TempDir java.nio.file.Path carpeta)throws Exception{
        var cat=new CatalogoService(new ProductoPostgresRepository(ds));
        cat.crear(new Variante("FOTO","Demo","A","","","","unidad",false,Variante.Origen.COMPRADO,null,"",n("10"),null,true,0));
        var fotos=new ImagenArticuloService(ds);
        var archivo=carpeta.resolve("foto.png");
        java.nio.file.Files.writeString(archivo,"inválida");
        assertThrows(java.io.IOException.class,()->fotos.guardar("FOTO",0,archivo));
        javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(2,2,1),"png",archivo.toFile());
        fotos.guardar("FOTO",0,archivo);
        assertArrayEquals(java.nio.file.Files.readAllBytes(archivo),fotos.leer("FOTO").datos());
        fotos.guardar("FOTO",1,archivo);
        assertThrows(IllegalArgumentException.class,()->fotos.guardar("FOTO",1,archivo));
        assertEquals(2,fotos.leer("FOTO").version());
        new EdicionCatalogoService(ds).corregir(cat.buscarSku("FOTO").orElseThrow(),"IMG","unidad",false,"código",p->true);
        assertArrayEquals(java.nio.file.Files.readAllBytes(archivo),fotos.leer("IMG").datos());
    }
    @Test void comisionCongeladaYAnulacionManual() throws Exception {
        var caja=new CajaService(new TurnoPostgresRepository(ds),Clock.systemUTC());
        var turno=UUID.randomUUID();var gasto=UUID.randomUUID();
        caja.abrir(UUID.randomUUID(),turno,"Demo",java.time.LocalDate.now(),"Prueba",n("100"));
        var estado=caja.pagarSueldo(gasto,turno,"Demo","",n("10"));
        var revision=new RevisionTurno(ds);
        revision.anularManual(turno,estado.turno().version(),gasto,"Duplicado");
        igual("100",caja.efectivoEsperado(turno));
        assertThrows(IllegalArgumentException.class,()->revision.anularManual(turno,estado.turno().version(),gasto,"Otra vez"));
        var cat=new CatalogoService(new ProductoPostgresRepository(ds));
        cat.crear(new Variante("D","Demo","A","","","","unidad",false,Variante.Origen.COMPRADO,null,"",n("10"),null,true,0,java.util.Map.of("comision_unitaria_pen","2")));
        var venta=new VentaService(ds,Clock.systemUTC());
        var op=UUID.randomUUID();
        var item=new ItemOperacion("D","Surquillo","Demo","unidad",n("20"),n("10"),"");
        assertEquals("20",com.surquillo.inventariocaja.vista.Ui.formato(item.cantidad()));
        var pagos=java.util.Map.of(MedioPago.EFECTIVO,n("210"));
        venta.registrar(UUID.randomUUID(),op,turno,Operacion.Modalidad.VENTA,new Documento(Documento.Tipo.BOLETA,"B1",true),"","",
            java.util.List.of(item,new ItemOperacion("D","Surquillo","Demo","unidad",n("1"),n("10"),"","Remate")),pagos,n("210"),java.util.Map.of());
        assertThrows(ValidacionException.class,()->new EdicionCatalogoService(ds).corregir(cat.buscarSku("D").orElseThrow(),"DD","unidad",false,"venta",p->true));
        try(var c=ds.getConnection();var s=c.createStatement()){s.execute("UPDATE catalogo_variante SET atributos='{}'");}
        assertTrue(revision.comisiones(turno).contains("Remate"));
        assertTrue(revision.comisiones(turno).contains("Total S/ 40.00"));
        venta.anular(UUID.randomUUID(),op,turno,"Error",pagos,java.util.Set.of());
        assertEquals("Total S/ 0.00",revision.comisiones(turno));
        igual("100",caja.efectivoEsperado(turno));
    }
    @Test void persisteCatalogoStockReservasYReintentos() {
        var catalogo=new CatalogoService(new ProductoPostgresRepository(ds));
        var producto=new Variante("sku-001","Bolsa","Material","Marca","25 kg","Gris","bolsa",false,
                Variante.Origen.COMPRADO,n("25"),"kg",n("20"),null,true,0);
        catalogo.crear(producto);
        assertEquals("SKU-001",catalogo.buscarSku("sku-001").orElseThrow().sku());
        assertEquals(1,catalogo.buscar("bolsa","",10,false).size());
        inventario.iniciar(UUID.randomUUID(),clave,false,n("2"),"");
        var reserva=new ReservaService(stock,Clock.systemUTC(),id->{});
        var reservaId=UUID.randomUUID(); var separacionId=UUID.randomUUID(); var solicitud=UUID.randomUUID();
        var primera=reserva.crear(solicitud,reservaId,separacionId,clave,n("5"),n("2"));
        var repetida=reserva.crear(solicitud,reservaId,separacionId,clave,n("5"),n("2"));
        igual("2",repetida.saldo().reservado()); igual("3",primera.reserva().faltante());
        inventario.entrada(UUID.randomUUID(),clave,MovimientoStock.Tipo.COMPRA,n("3"),"prueba");
        reserva.ampliar(UUID.randomUUID(),reservaId,clave,n("3"));
        reserva.despachar(UUID.randomUUID(),reservaId,clave);
        igual("0",stock.buscar(clave).orElseThrow().fisico());
        assertEquals(5,stock.historial(clave).size());
        assertEquals(ReservaOperacion.Estado.DESPACHADA,stock.buscarReserva(reservaId).orElseThrow().estado());
    }
    @Test void transaccionesConcurrentesNoDuplicanNiProducenNegativos() throws Exception {
        inventario.iniciar(UUID.randomUUID(),clave,false,n("1"),"");
        var pool=Executors.newFixedThreadPool(2); var inicio=new CountDownLatch(1);
        try {
            Callable<Void> vender=()->{ inicio.await(); inventario.venta(UUID.randomUUID(),clave,n("1"),"venta"); return null; };
            var a=pool.submit(vender); var b=pool.submit(vender); inicio.countDown(); a.get(20,TimeUnit.SECONDS); b.get(20,TimeUnit.SECONDS);
            igual("0",stock.buscar(clave).orElseThrow().fisico());
            var h=stock.historial(clave); assertEquals(3,h.size()); igual("-1",h.get(1).cambioFisico().add(h.get(2).cambioFisico()));
        } finally { pool.shutdownNow(); }
    }
    @Test void falloAlGuardarMovimientoRevierteElSaldo() throws Exception {
        inventario.iniciar(UUID.randomUUID(),clave,false,n("2"),"");
        try (Connection c=ds.getConnection(); var s=c.createStatement()) {
            s.execute("ALTER TABLE stock_movimiento ADD CONSTRAINT prueba_rechazo CHECK (tipo <> 'COMPRA')");
        }
        assertThrows(PersistenciaException.class,()->inventario.entrada(UUID.randomUUID(),clave,MovimientoStock.Tipo.COMPRA,n("3"),"prueba"));
        igual("2",stock.buscar(clave).orElseThrow().fisico());
        assertEquals(1,stock.historial(clave).size());
    }
    @Test void busquedaConCaracteresEspecialesNoAlteraConsultas() {
        var repo=new ProductoPostgresRepository(ds);
        var catalogo=new CatalogoService(repo);
        var v=new Variante("SKU-A","Pieza 50%_!","Material","Marca","","","unidad",false,
                Variante.Origen.COMPRADO,null,"",n("20"),null,true,0);
        catalogo.crear(v);
        assertEquals(1,catalogo.buscar("50%_!","",10,false).size());
        assertTrue(catalogo.buscar("' OR 1=1 --","",10,false).isEmpty());
        assertTrue(catalogo.buscarSku("SKU-A").isPresent());
    }
    @Test void catalogoMantieneUnidadYEvitaActualizacionesObsoletas() {
        var catalogo=new CatalogoService(new ProductoPostgresRepository(ds));
        var base=new Variante("SKU-C","Bolsa","","","","","bolsa",false,
                Variante.Origen.COMPRADO,null,"",n("20"),null,true,0);
        catalogo.crear(base);
        var otraUnidad=new Variante("SKU-C","Bolsa","","","","","caja",false,
                Variante.Origen.COMPRADO,null,"",n("20"),null,true,0);
        assertThrows(ValidacionException.class,()->catalogo.actualizar(otraUnidad));
        assertEquals(1,catalogo.actualizar(base).version());
        assertThrows(ValidacionException.class,()->catalogo.actualizar(base));
        assertEquals("bolsa",catalogo.buscarSku("SKU-C").orElseThrow().unidad());
    }
    @Test void guardaMinimosEHistorialYDetectaMigracionAlterada() throws Exception {
        inventario.iniciar(UUID.randomUUID(),clave,false,n("2"),"");
        inventario.configurarMinimo(clave,n("3"));
        assertTrue(new InventarioService(new StockPostgresRepository(ds),Clock.systemUTC()).stockBajo(clave));
        assertThrows(ValidacionException.class,()->inventario.configurarMinimo(clave,n("0.5")));
        var catalogo=new CatalogoService(new ProductoPostgresRepository(ds));
        var v=new Variante("SKU-H","Bolsa","","","","","bolsa",false,Variante.Origen.COMPRADO,null,"",n("20"),null,true,0);
        catalogo.crear(v); catalogo.actualizar(v);
        assertEquals(2,catalogo.historial("SKU-H",0,10).size());
        assertEquals(1,catalogo.historial("SKU-H",catalogo.historial("SKU-H",0,1).get(0).secuencia(),10).size());
        assertEquals(java.util.List.of("bolsa"),catalogo.opciones(ListaCatalogo.UNIDAD,10));
        try(Connection c=ds.getConnection(); var s=c.createStatement()) {
            try(var r=s.executeQuery("SELECT count(*) FROM catalogo_historial WHERE sku='SKU-H'")) { r.next(); assertEquals(2,r.getInt(1)); }
            s.executeUpdate("UPDATE app_migracion SET hash='alterado' WHERE version=1");
        }
        assertThrows(java.sql.SQLException.class,()->MigracionesPostgres.aplicar(ds));
    }
    @Test void cajaPersisteCierreYRecuperaReintentosOriginales() {
        var caja=new CajaService(new TurnoPostgresRepository(ds),Clock.systemUTC());
        var turno=UUID.randomUUID(); var abrir=UUID.randomUUID();
        var inicial=caja.abrir(abrir,turno,"Caja A",java.time.LocalDate.of(2026,1,1),"Encargado",n("100"));
        var cobroId=UUID.randomUUID(); var pagos=java.util.Map.of(com.surquillo.inventariocaja.modelo.caja.MedioPago.EFECTIVO,n("50"),com.surquillo.inventariocaja.modelo.caja.MedioPago.YAPE,n("100"));
        var cobro=caja.cobrar(cobroId,turno,n("150"),pagos,n("100"),"B3847");
        long version=caja.consultar(turno).turno().version();
        var cierre=caja.cerrar(UUID.randomUUID(),turno,version,n("150"),"Encargado","",java.util.Map.of(com.surquillo.inventariocaja.modelo.caja.MedioPago.YAPE,new com.surquillo.inventariocaja.modelo.caja.VerificacionMedio(n("100"),n("0"),n("0"),n("0"))));
        var reinicio=new CajaService(new TurnoPostgresRepository(ds),Clock.systemUTC());
        assertEquals(cierre,reinicio.consultar(turno));
        assertEquals(inicial,reinicio.abrir(abrir,turno,"Caja A",java.time.LocalDate.of(2026,1,1),"Encargado",n("100")));
        assertEquals(cobro,reinicio.cobrar(cobroId,turno,n("150"),pagos,n("100"),"B3847"));
        assertThrows(ValidacionException.class,()->reinicio.cobrar(cobroId,turno,n("150"),pagos,n("200"),"B3847"));
        assertThrows(ValidacionException.class,()->reinicio.cobrar(UUID.randomUUID(),turno,n("150"),pagos,n("100"),"otra"));
    }
    @Test void sueldoConcurrenteValidaEfectivoEnTransaccionYReintentaTrasReinicio() throws Exception {
        var caja=new CajaService(new TurnoPostgresRepository(ds),Clock.systemUTC()); var turno=UUID.randomUUID();
        caja.abrir(UUID.randomUUID(),turno,"Sueldos",java.time.LocalDate.now(),"Encargado",n("100"));
        var pool=Executors.newFixedThreadPool(2); var inicio=new CountDownLatch(1);
        var id1=UUID.randomUUID(); var id2=UUID.randomUUID();
        try {
            java.util.function.Function<UUID,Callable<Boolean>> tarea=id->()->{ inicio.await(); try { caja.pagarSueldo(id,turno,"Ana","semana",n("70")); return true; } catch(ValidacionException e) { return false; } };
            var a=pool.submit(tarea.apply(id1)); var b=pool.submit(tarea.apply(id2)); inicio.countDown();
            boolean primero=a.get(20,TimeUnit.SECONDS), segundo=b.get(20,TimeUnit.SECONDS); assertNotEquals(primero,segundo);
            igual("30",caja.efectivoEsperado(turno));
            var reiniciado=new CajaService(new TurnoPostgresRepository(ds),Clock.systemUTC());
            reiniciado.pagarSueldo(primero?id1:id2,turno,"Ana","semana",n("70"));
            assertEquals(1,reiniciado.consultar(turno).movimientos().size());
            assertThrows(ValidacionException.class,()->reiniciado.pagarSueldo(UUID.randomUUID(),turno,"Ana","",n("31")));
        } finally { pool.shutdownNow(); }
    }
    @Test void reporteXlsReconciliaCajaYStockAlCorteSinSobrescribir(@org.junit.jupiter.api.io.TempDir java.nio.file.Path carpeta) throws Exception {
        var dia=java.time.LocalDate.of(2026,2,1);
        var reloj=Clock.fixed(java.time.Instant.parse("2026-02-01T17:00:00Z"),java.time.ZoneOffset.UTC);
        var caja=new CajaService(new TurnoPostgresRepository(ds),reloj);var turno=UUID.randomUUID();
        caja.abrir(UUID.randomUUID(),turno,"Prueba",dia,"Ana",n("100"));
        caja.cobrar(UUID.randomUUID(),turno,n("50"),java.util.Map.of(MedioPago.EFECTIVO,n("50")),n("50"),"Cobro");
        caja.pagarSueldo(UUID.randomUUID(),turno,"Luis","semana",n("70"));
        caja.cerrar(UUID.randomUUID(),turno,caja.consultar(turno).turno().version(),n("80"),"Ana","");
        var inventarioDia=new InventarioService(stock,reloj);
        inventarioDia.iniciar(UUID.randomUUID(),clave,false,n("10"),"");
        inventarioDia.venta(UUID.randomUUID(),clave,n("2"),"venta");
        new InventarioService(stock,Clock.fixed(java.time.Instant.parse("2026-03-01T17:00:00Z"),java.time.ZoneOffset.UTC))
                .entrada(UUID.randomUUID(),clave,MovimientoStock.Tipo.COMPRA,n("5"),"posterior");
        var ruta=carpeta.resolve("reporte.xls");var reportes=new ReporteService(ds);reportes.exportar(dia,dia,ruta);
        try(var in=java.nio.file.Files.newInputStream(ruta);var libro=new org.apache.poi.hssf.usermodel.HSSFWorkbook(in)) {
            assertNotNull(libro.getSheet("Resumen")); assertNotNull(libro.getSheet("Anulaciones y cambios"));
            var cierre=libro.getSheet("Cuadres").getRow(1); assertEquals(80,cierre.getCell(5).getNumericCellValue());
            assertEquals(80,cierre.getCell(6).getNumericCellValue());
            var saldo=libro.getSheet("Saldos Stock").getRow(1); assertEquals("SKU-001",saldo.getCell(0).getStringCellValue());
            assertEquals(8,saldo.getCell(2).getNumericCellValue());
            var egreso=libro.getSheet("Egresos").getRow(1);assertEquals("Sueldo · Luis · semana",egreso.getCell(4).getStringCellValue());
            assertEquals(70,egreso.getCell(6).getNumericCellValue());
        }
        long tamano=java.nio.file.Files.size(ruta);
        assertThrows(IllegalArgumentException.class,()->reportes.exportar(dia,dia,ruta));
        assertEquals(tamano,java.nio.file.Files.size(ruta));
        reportes.exportar(dia,dia,carpeta.resolve("segundo.xls"));
    }
    @Test void exportacionDeInventarioIncluyeCatalogoSaldosYListasSinSobrescribir(@org.junit.jupiter.api.io.TempDir java.nio.file.Path carpeta) throws Exception {
        var catalogo=new CatalogoService(new ProductoPostgresRepository(ds));
        catalogo.crear(new Variante("001","Artículo ficticio","Pisos","Marca","Caja","","caja",false,
                Variante.Origen.COMPRADO,null,"",n("20"),n("10"),true,0));
        var producto=new ClaveStock("001","Surquillo");
        inventario.iniciar(UUID.randomUUID(),producto,false,n("8"),"");
        inventario.configurarMinimo(producto,n("2"));
        var ruta=carpeta.resolve("inventario.xls");var servicio=new ReporteService(ds);servicio.exportarCatalogoStock(ruta);
        try(var in=java.nio.file.Files.newInputStream(ruta);var libro=new org.apache.poi.hssf.usermodel.HSSFWorkbook(in)) {
            var articulo=libro.getSheet("Catálogo").getRow(1);
            assertEquals("001",articulo.getCell(0).getStringCellValue());assertEquals("Artículo ficticio",articulo.getCell(1).getStringCellValue());
            assertEquals(20,articulo.getCell(11).getNumericCellValue());
            var saldo=libro.getSheet("Stock").getRow(1);
            assertEquals("Surquillo",saldo.getCell(1).getStringCellValue());assertEquals(8,saldo.getCell(2).getNumericCellValue());assertEquals(2,saldo.getCell(5).getNumericCellValue());
            assertNotNull(libro.getSheet("Listas"));
        }
        assertThrows(IllegalArgumentException.class,()->servicio.exportarCatalogoStock(ruta));
        assertThrows(IllegalArgumentException.class,()->servicio.exportarCatalogoStock(carpeta.resolve("no-es-excel.csv")));
    }
    @Test void reporteSemanalIncluyeSabadoYExcluyeDomingo(@org.junit.jupiter.api.io.TempDir java.nio.file.Path carpeta) throws Exception {
        var caja=new CajaService(new TurnoPostgresRepository(ds),Clock.systemUTC());
        caja.abrir(UUID.randomUUID(),UUID.randomUUID(),"Lunes",java.time.LocalDate.of(2026,11,23),"Ana",n("0"));
        caja.abrir(UUID.randomUUID(),UUID.randomUUID(),"Sabado",java.time.LocalDate.of(2026,11,28),"Ana",n("0"));
        caja.abrir(UUID.randomUUID(),UUID.randomUUID(),"Domingo",java.time.LocalDate.of(2026,11,29),"Ana",n("0"));
        var ruta=carpeta.resolve("semana.xls");
        new com.surquillo.inventariocaja.controlador.ReporteController(new ReporteService(ds)).semanal(java.time.LocalDate.of(2026,11,25),ruta);
        try(var in=java.nio.file.Files.newInputStream(ruta);var libro=new org.apache.poi.hssf.usermodel.HSSFWorkbook(in)) {
            var hoja=libro.getSheet("Cuadres");var cajas=new java.util.HashSet<String>();
            for(int i=1;i<=hoja.getLastRowNum();i++)cajas.add(hoja.getRow(i).getCell(1).getStringCellValue());
            assertEquals(java.util.Set.of("Lunes","Sabado"),cajas);
        }
    }
    @Test void reporteRecuperaEstadoYSaldoHistoricosSinInventarDatos(@org.junit.jupiter.api.io.TempDir java.nio.file.Path carpeta) throws Exception {
        var febrero=Clock.fixed(java.time.Instant.parse("2026-02-01T17:00:00Z"),java.time.ZoneOffset.UTC);
        var marzo=Clock.fixed(java.time.Instant.parse("2026-03-01T17:00:00Z"),java.time.ZoneOffset.UTC);
        var caja=new CajaService(new TurnoPostgresRepository(ds),febrero);var turno=UUID.randomUUID();var op=UUID.randomUUID();
        caja.abrir(UUID.randomUUID(),turno,"Prueba",java.time.LocalDate.of(2026,2,1),"Ana",n("0"));
        var item=new ItemOperacion("","","Artículo ficticio","unidad",n("1"),n("100"),"");
        new VentaService(ds,febrero).registrar(UUID.randomUUID(),op,turno,Operacion.Modalidad.SEPARACION,
                new Documento(Documento.Tipo.NOTA_VENTA,"N-PRUEBA",true),"Cliente ficticio","",java.util.List.of(item),java.util.Map.of(MedioPago.EFECTIVO,n("40")),n("40"),java.util.Map.of());
        new VentaService(ds,marzo).abonar(UUID.randomUUID(),op,turno,java.util.Map.of(MedioPago.EFECTIVO,n("60")),n("60"));
        try(var c=ds.getConnection();var p=c.prepareStatement("UPDATE venta_estado_historial SET fecha=CASE WHEN abonado=40 THEN ?::timestamptz ELSE ?::timestamptz END WHERE operacion=?")) {
            p.setTimestamp(1,java.sql.Timestamp.from(febrero.instant()));p.setTimestamp(2,java.sql.Timestamp.from(marzo.instant()));p.setObject(3,op);p.executeUpdate();
        }
        var archivo=carpeta.resolve("febrero.xls");new ReporteService(ds).exportar(java.time.LocalDate.of(2026,2,1),java.time.LocalDate.of(2026,2,28),archivo);
        try(var in=java.nio.file.Files.newInputStream(archivo);var libro=new org.apache.poi.hssf.usermodel.HSSFWorkbook(in)) {
            var fila=libro.getSheet("Operaciones").getRow(1);
            assertEquals(40,fila.getCell(5).getNumericCellValue());assertEquals(60,fila.getCell(6).getNumericCellValue());assertEquals("CON_SALDO",fila.getCell(7).getStringCellValue());
        }
        try(var c=ds.getConnection();var p=c.prepareStatement("DELETE FROM venta_estado_historial WHERE operacion=?")) { p.setObject(1,op);p.executeUpdate(); }
        var incompleto=carpeta.resolve("sin-historial.xls");new ReporteService(ds).exportar(java.time.LocalDate.of(2026,2,1),java.time.LocalDate.of(2026,2,28),incompleto);
        try(var in=java.nio.file.Files.newInputStream(incompleto);var libro=new org.apache.poi.hssf.usermodel.HSSFWorkbook(in)) {
            var fila=libro.getSheet("Operaciones").getRow(1);assertNull(fila.getCell(5));assertNull(fila.getCell(6));assertEquals("NO DISPONIBLE",fila.getCell(7).getStringCellValue());
        }
    }
    @Test void reporteNoPresentaComoHistoricoUnCierrePosterior(@org.junit.jupiter.api.io.TempDir java.nio.file.Path carpeta) throws Exception {
        var dia=java.time.LocalDate.of(2026,2,1);var turno=UUID.randomUUID();
        var anterior=new CajaService(new TurnoPostgresRepository(ds),Clock.fixed(java.time.Instant.parse("2026-02-01T17:00:00Z"),java.time.ZoneOffset.UTC));
        anterior.abrir(UUID.randomUUID(),turno,"Prueba",dia,"Ana",n("100"));
        var siguiente=new CajaService(new TurnoPostgresRepository(ds),Clock.fixed(java.time.Instant.parse("2026-02-02T17:00:00Z"),java.time.ZoneOffset.UTC));
        siguiente.cerrar(UUID.randomUUID(),turno,siguiente.consultar(turno).turno().version(),n("100"),"Ana","");
        var ruta=carpeta.resolve("anterior.xls");new ReporteService(ds).exportar(dia,dia,ruta);
        try(var in=java.nio.file.Files.newInputStream(ruta);var libro=new org.apache.poi.hssf.usermodel.HSSFWorkbook(in)) {
            var fila=libro.getSheet("Cuadres").getRow(1);assertFalse(fila.getCell(4).getBooleanCellValue());
            assertNull(fila.getCell(5));assertNull(fila.getCell(6));
        }
    }
    @Test void migracionDeEstadoConservaOperacionAnteriorYRegistraCambios() throws Exception {
        try(var c=ds.getConnection();var s=c.createStatement()) {
            s.execute("DROP TRIGGER venta_estado_auditoria ON venta_operacion");
            s.execute("DROP FUNCTION auditar_venta_estado()");
            s.execute("DROP TABLE venta_estado_historial");
            s.execute("DELETE FROM app_migracion WHERE version=13");
        }
        var reloj=Clock.systemUTC();var caja=new CajaService(new TurnoPostgresRepository(ds),reloj);var turno=UUID.randomUUID();var op=UUID.randomUUID();
        caja.abrir(UUID.randomUUID(),turno,"Prueba",java.time.LocalDate.now(),"Ana",n("0"));
        var item=new ItemOperacion("","","Artículo ficticio","unidad",n("1"),n("100"),"");
        var ventas=new VentaService(ds,reloj);
        ventas.registrar(UUID.randomUUID(),op,turno,Operacion.Modalidad.SEPARACION,new Documento(Documento.Tipo.NOTA_VENTA,"N-ANTERIOR",true),"Cliente","",java.util.List.of(item),java.util.Map.of(MedioPago.EFECTIVO,n("40")),n("40"),java.util.Map.of());
        MigracionesPostgres.aplicar(ds);
        ventas.abonar(UUID.randomUUID(),op,turno,java.util.Map.of(MedioPago.EFECTIVO,n("60")),n("60"));
        try(var c=ds.getConnection();var p=c.prepareStatement("SELECT origen,estado,abonado FROM venta_estado_historial WHERE operacion=? ORDER BY secuencia")) {
            p.setObject(1,op);try(var r=p.executeQuery()) {
                assertTrue(r.next());assertEquals("MIGRACION",r.getString(1));assertEquals("CON_SALDO",r.getString(2));igual("40",r.getBigDecimal(3));
                assertTrue(r.next());assertEquals("OPERACION",r.getString(1));assertEquals("PAGADA",r.getString(2));igual("100",r.getBigDecimal(3));assertFalse(r.next());
            }
        }
    }
    @Test void cuentaLimitadaPuedeOperarEnSuEsquemaSinCrearBases() throws Exception {
        String rol="oper_"+UUID.randomUUID().toString().replace("-","");String clave=UUID.randomUUID().toString().replace("-","");
        try(var c=ds.getConnection();var s=c.createStatement()) {
            s.execute("CREATE ROLE "+rol+" LOGIN PASSWORD '"+clave+"' NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION");
            s.execute("CREATE SCHEMA "+rol+" AUTHORIZATION "+rol);
        }
        try {
            var limitada=com.surquillo.inventariocaja.configuracion.PreparacionBeta.preparar(System.getenv("STOCK_TEST_URL"),rol,clave,rol);
            var caja=new CajaService(new TurnoPostgresRepository(limitada),Clock.systemUTC());var turno=UUID.randomUUID();
            caja.abrir(UUID.randomUUID(),turno,"Prueba",java.time.LocalDate.now(),"Ana",n("50"));
            caja.pagarSueldo(UUID.randomUUID(),turno,"Luis","",n("20"));igual("30",caja.efectivoEsperado(turno));
            try(var c=limitada.getConnection();var s=c.createStatement()) { assertThrows(java.sql.SQLException.class,()->s.execute("CREATE DATABASE prohibida_prueba")); }
        } finally {
            try(var c=ds.getConnection();var s=c.createStatement()) { s.execute("DROP SCHEMA IF EXISTS "+rol+" CASCADE");s.execute("DROP ROLE IF EXISTS "+rol); }
        }
    }
    @Test void skuAutomaticoConservaExistentesSupera999YNoReutiliza() throws Exception {
        var catalogo=new CatalogoService(new ProductoPostgresRepository(ds));
        var plantilla=new Variante("999","Material","","","","","unidad",false,Variante.Origen.COMPRADO,null,"",n("20"),null,true,0);
        try(var c=ds.getConnection();var s=c.createStatement()) {
            s.execute("DROP TRIGGER reservar_correccion ON catalogo_variante");
            s.execute("DROP TRIGGER catalogo_sku_no_reutilizar ON catalogo_variante");s.execute("DROP FUNCTION reservar_sku_catalogo()");
            s.execute("DROP TABLE catalogo_sku_utilizado");s.execute("DROP SEQUENCE catalogo_sku_secuencia");
            s.execute("DROP TABLE catalogo_creacion_solicitud");s.execute("DELETE FROM app_migracion WHERE version IN (14,15)");
        }
        catalogo.crear(plantilla);MigracionesPostgres.aplicar(ds);
        var automatico=new SkuAutomaticoService(ds,catalogo);var creado=automatico.crear(plantilla);assertEquals("1000",creado.sku());
        assertTrue(catalogo.buscarSku("999").isPresent());
        try(var c=ds.getConnection();var p=c.prepareStatement("DELETE FROM catalogo_variante WHERE sku=?")){p.setString(1,creado.sku());p.executeUpdate();}
        assertThrows(ValidacionException.class,()->catalogo.crear(creado));
        var pool=Executors.newFixedThreadPool(4);
        try {
            var tareas=new java.util.ArrayList<Future<String>>();for(int i=0;i<8;i++)tareas.add(pool.submit(()->automatico.crear(plantilla).sku()));
            var codigos=new java.util.HashSet<String>();for(var tarea:tareas)codigos.add(tarea.get(20,TimeUnit.SECONDS));assertEquals(8,codigos.size());assertFalse(codigos.contains("1000"));
        } finally {pool.shutdownNow();}
    }
    @Test void skuAutomaticoComienzaEn001YMantieneCodigoManualExistente() {
        var catalogo=new CatalogoService(new ProductoPostgresRepository(ds));
        var plantilla=new Variante("MANUAL","Material","","","","","unidad",false,Variante.Origen.COMPRADO,null,"",n("20"),null,true,0);
        catalogo.crear(plantilla);var automatico=new SkuAutomaticoService(ds,catalogo);
        assertEquals("001",automatico.crear(plantilla).sku());assertEquals("002",automatico.crear(plantilla).sku());
        assertEquals("MANUAL",catalogo.buscarSku("MANUAL").orElseThrow().sku());
    }
    @Test void skuAutomaticoContinuaDespuesDeUnCodigoManualAlto() {
        var catalogo=new CatalogoService(new ProductoPostgresRepository(ds));
        var plantilla=new Variante("999","Material","","","","","unidad",false,Variante.Origen.COMPRADO,null,"",n("20"),null,true,0);
        catalogo.crear(plantilla);
        assertEquals("1000",new SkuAutomaticoService(ds,catalogo).crear(UUID.randomUUID(),plantilla).sku());
    }
    @Test void migracion15RecogeSkuManualCreadoConVersion14() throws Exception {
        try(var c=ds.getConnection();var s=c.createStatement()) {
            s.execute("DROP TABLE catalogo_creacion_solicitud");s.execute("DELETE FROM app_migracion WHERE version=15");
            s.execute("CREATE OR REPLACE FUNCTION reservar_sku_catalogo() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN INSERT INTO catalogo_sku_utilizado(sku) VALUES(NEW.sku); RETURN NEW; END; $$");
        }
        var catalogo=new CatalogoService(new ProductoPostgresRepository(ds));
        var articulo=new Variante("999","Material","","","","","unidad",false,Variante.Origen.COMPRADO,null,"",n("20"),null,true,0);
        catalogo.crear(articulo);MigracionesPostgres.aplicar(ds);
        assertEquals("1000",new SkuAutomaticoService(ds,catalogo).crear(UUID.randomUUID(),articulo).sku());
    }
    @Test void skuAutomaticoRecuperaResultadoSiSePierdeRespuestaDelCommit() throws Exception {
        var perdido=new java.util.concurrent.atomic.AtomicBoolean();
        javax.sql.DataSource fallos=(javax.sql.DataSource)java.lang.reflect.Proxy.newProxyInstance(javax.sql.DataSource.class.getClassLoader(),new Class<?>[]{javax.sql.DataSource.class},(proxy,metodo,args)->{
            Object resultado;try{resultado=metodo.invoke(ds,args);}catch(java.lang.reflect.InvocationTargetException e){throw e.getCause();}
            if(!metodo.getName().equals("getConnection"))return resultado;
            var conexion=(java.sql.Connection)resultado;
            return java.lang.reflect.Proxy.newProxyInstance(java.sql.Connection.class.getClassLoader(),new Class<?>[]{java.sql.Connection.class},(pc,cm,ca)->{
                Object valor;try{valor=cm.invoke(conexion,ca);}catch(java.lang.reflect.InvocationTargetException e){throw e.getCause();}
                if(cm.getName().equals("commit")&&perdido.compareAndSet(false,true))throw new java.sql.SQLException("Respuesta de commit perdida");
                return valor;
            });
        });
        var catalogo=new CatalogoService(new ProductoPostgresRepository(fallos));var servicio=new SkuAutomaticoService(fallos,catalogo);
        var articulo=new Variante("PENDIENTE","Material","","","","","unidad",false,Variante.Origen.COMPRADO,null,"",n("20"),null,true,0);
        var solicitud=UUID.randomUUID();
        assertThrows(PersistenciaException.class,()->servicio.crear(solicitud,articulo));
        assertEquals("001",servicio.crear(solicitud,articulo).sku());
        assertEquals(1,catalogo.buscar("Material","",10,true).size());
        var cambiado=new Variante("PENDIENTE","Otro material","","","","","unidad",false,Variante.Origen.COMPRADO,null,"",n("20"),null,true,0);
        assertThrows(ValidacionException.class,()->servicio.crear(solicitud,cambiado));
        var pool=Executors.newFixedThreadPool(2);var inicio=new CountDownLatch(1);var id=UUID.randomUUID();
        try {
            Callable<Variante> tarea=()->{inicio.await();return servicio.crear(id,articulo);};var a=pool.submit(tarea);var b=pool.submit(tarea);inicio.countDown();
            assertEquals(a.get(20,TimeUnit.SECONDS).sku(),b.get(20,TimeUnit.SECONDS).sku());
            assertEquals(2,catalogo.buscar("Material","",10,true).size());
        } finally {pool.shutdownNow();}
    }
    @Test void ajustesRapidosConcurrentesRechazanLaVistaObsoleta() throws Exception {
        inventario.iniciar(UUID.randomUUID(),clave,false,n("4"),"");
        var pool=Executors.newFixedThreadPool(2);var inicio=new CountDownLatch(1);
        try {
            Callable<Boolean> tarea=()->{inicio.await();try{inventario.ajustarDisponible(UUID.randomUUID(),clave,n("4"),n("2"),"Conteo");return true;}catch(ValidacionException e){return false;}};
            var a=pool.submit(tarea);var b=pool.submit(tarea);inicio.countDown();assertNotEquals(a.get(20,TimeUnit.SECONDS),b.get(20,TimeUnit.SECONDS));
            igual("2",inventario.consultar(clave).orElseThrow().fisico());assertEquals(2,inventario.historial(clave).size());
        } finally { pool.shutdownNow(); }
    }
    @Test void cajaRevierteMovimientoCuandoFallaUnaLinea() throws Exception {
        var caja=new CajaService(new TurnoPostgresRepository(ds),Clock.systemUTC()); var turno=UUID.randomUUID();
        caja.abrir(UUID.randomUUID(),turno,"Caja A",java.time.LocalDate.now(),"Encargado",n("0"));
        try(Connection c=ds.getConnection();var s=c.createStatement()) { s.execute("ALTER TABLE caja_linea ADD CONSTRAINT prueba_linea CHECK (medio <> 'VISA')"); }
        assertThrows(PersistenciaException.class,()->caja.cobrar(UUID.randomUUID(),turno,n("150"),java.util.Map.of(com.surquillo.inventariocaja.modelo.caja.MedioPago.EFECTIVO,n("50"),com.surquillo.inventariocaja.modelo.caja.MedioPago.VISA,n("100")),n("50"),"venta"));
        assertTrue(caja.consultar(turno).movimientos().isEmpty()); assertEquals(0,caja.consultar(turno).turno().version());
    }
    @Test void cajaYStockSeConfirmanOReviertenJuntos() throws Exception {
        var unidad=new UnidadTrabajoPostgres(ds);
        var caja=new CajaService(new TurnoPostgresRepository(unidad),Clock.systemUTC());
        var inventarioCompartido=new InventarioService(new StockPostgresRepository(unidad),Clock.systemUTC());
        var turno=UUID.randomUUID(); var cobro=UUID.randomUUID();
        caja.abrir(UUID.randomUUID(),turno,"Caja A",java.time.LocalDate.now(),"Encargado",n("0"));
        inventarioCompartido.iniciar(UUID.randomUUID(),clave,false,n("2"),"");
        var pagos=java.util.Map.of(com.surquillo.inventariocaja.modelo.caja.MedioPago.EFECTIVO,n("20"));
        assertThrows(ValidacionException.class,()->unidad.ejecutar(()-> {
            caja.cobrar(cobro,turno,n("20"),pagos,n("20"),"B1");
            inventarioCompartido.venta(UUID.randomUUID(),clave,n("-1"),"B1"); return null;
        }));
        assertTrue(caja.consultar(turno).movimientos().isEmpty()); igual("2",inventarioCompartido.consultar(clave).orElseThrow().fisico());
        unidad.ejecutar(()-> {
            caja.cobrar(cobro,turno,n("20"),pagos,n("20"),"B1");
            inventarioCompartido.venta(UUID.randomUUID(),clave,n("1"),"B1"); return null;
        });
        igual("1",inventarioCompartido.consultar(clave).orElseThrow().fisico()); assertEquals(1,caja.consultar(turno).movimientos().size());
    }
    @Test void ventaCompletaPersisteDocumentoCobroEItemsLibresConStockCero() {
        var caja=new CajaService(new TurnoPostgresRepository(ds),Clock.systemUTC()); var turno=UUID.randomUUID();
        caja.abrir(UUID.randomUUID(),turno,"Caja A",java.time.LocalDate.now(),"Encargado",n("0"));
        inventario.iniciar(UUID.randomUUID(),clave,false,n("0"),"");
        var ventas=new VentaService(ds,Clock.systemUTC()); var id=UUID.randomUUID(); var solicitud=UUID.randomUUID();
        var items=java.util.List.of(new ItemOperacion(clave.sku(),clave.almacen(),"Bolsa","bolsa",n("1"),n("20"),""),new ItemOperacion("","","Caja 45x45","caja",n("1"),n("30"),"Blanco"));
        var doc=new Documento(Documento.Tipo.BOLETA,"B3847",true); var pagos=java.util.Map.of(MedioPago.EFECTIVO,n("50"));
        ventas.registrar(solicitud,id,turno,Operacion.Modalidad.VENTA,doc,"","",items,pagos,n("100"),java.util.Map.of());
        ventas.registrar(solicitud,id,turno,Operacion.Modalidad.VENTA,doc,"","",items,pagos,n("100"),java.util.Map.of());
        assertEquals(Operacion.Estado.ENTREGADA,ventas.consultar(id).estado()); assertEquals(2,ventas.consultar(id).items().size());
        igual("0",inventario.consultar(clave).orElseThrow().fisico()); igual("50",caja.efectivoEsperado(turno));
        assertEquals(1,caja.consultar(turno).movimientos().size()); assertEquals("B3848",ventas.sugerirNumero(Documento.Tipo.BOLETA,"B").orElseThrow());
    }
    @Test void separacionIntegraFaltanteAbonosEIngresoSinDuplicarEntrega() {
        var caja=new CajaService(new TurnoPostgresRepository(ds),Clock.systemUTC()); var turno=UUID.randomUUID();
        caja.abrir(UUID.randomUUID(),turno,"Caja A",java.time.LocalDate.now(),"Encargado",n("0")); inventario.iniciar(UUID.randomUUID(),clave,false,n("2"),"");
        var ventas=new VentaService(ds,Clock.systemUTC()); var id=UUID.randomUUID();
        var items=java.util.List.of(new ItemOperacion(clave.sku(),clave.almacen(),"Material","unidad",n("5"),n("100"),""));
        var doc=new Documento(Documento.Tipo.NOTA_VENTA,"N100",true); var pago=java.util.Map.of(MedioPago.EFECTIVO,n("200"));
        assertThrows(ValidacionException.class,()->ventas.registrar(UUID.randomUUID(),id,turno,Operacion.Modalidad.SEPARACION,doc,"Cliente","Contacto",items,pago,n("200"),java.util.Map.of()));
        assertTrue(caja.consultar(turno).movimientos().isEmpty());
        ventas.registrar(UUID.randomUUID(),id,turno,Operacion.Modalidad.SEPARACION,doc,"Cliente","Contacto",items,pago,n("200"),java.util.Map.of(0,n("2")));
        assertThrows(ValidacionException.class,()->ventas.entregar(UUID.randomUUID(),id,null));
        var abono=UUID.randomUUID(); var adicionales=java.util.Map.of(MedioPago.YAPE,n("300"));
        ventas.abonar(abono,id,turno,adicionales,n("0")); ventas.abonar(abono,id,turno,adicionales,n("0"));
        assertThrows(ValidacionException.class,()->ventas.entregar(UUID.randomUUID(),id,null));
        inventario.entrada(UUID.randomUUID(),clave,MovimientoStock.Tipo.COMPRA,n("3"),"reposición");
        var entrega=UUID.randomUUID(); var finalDoc=new Documento(Documento.Tipo.BOLETA,"B1",true);
        ventas.entregar(entrega,id,finalDoc); ventas.entregar(entrega,id,finalDoc);
        assertThrows(ValidacionException.class,()->ventas.entregar(UUID.randomUUID(),id,null));
        assertEquals(Operacion.Estado.ENTREGADA,ventas.consultar(id).estado()); igual("0",inventario.consultar(clave).orElseThrow().fisico());
        assertEquals(2,caja.consultar(turno).movimientos().size()); igual("200",caja.efectivoEsperado(turno));
    }
    @Test void documentoDuplicadoNoCobraDosVecesYVentaIncompletaSeRechaza() {
        var caja=new CajaService(new TurnoPostgresRepository(ds),Clock.systemUTC()); var turno=UUID.randomUUID();
        caja.abrir(UUID.randomUUID(),turno,"Caja A",java.time.LocalDate.now(),"Encargado",n("0")); var ventas=new VentaService(ds,Clock.systemUTC());
        var items=java.util.List.of(new ItemOperacion("","","Espejo","unidad",n("1"),n("100"),""));
        var doc=new Documento(Documento.Tipo.BOLETA,"B3900",true); var pago=java.util.Map.of(MedioPago.EFECTIVO,n("100"));
        assertThrows(ValidacionException.class,()->ventas.registrar(UUID.randomUUID(),UUID.randomUUID(),turno,Operacion.Modalidad.VENTA,doc,"","",items,java.util.Map.of(MedioPago.EFECTIVO,n("50")),n("50"),java.util.Map.of()));
        ventas.registrar(UUID.randomUUID(),UUID.randomUUID(),turno,Operacion.Modalidad.VENTA,doc,"","",items,pago,n("100"),java.util.Map.of());
        assertThrows(PersistenciaException.class,()->ventas.registrar(UUID.randomUUID(),UUID.randomUUID(),turno,Operacion.Modalidad.VENTA,doc,"","",items,pago,n("100"),java.util.Map.of()));
        igual("100",caja.efectivoEsperado(turno)); assertEquals(1,caja.consultar(turno).movimientos().size());
        assertEquals("B3901",ventas.sugerirNumero(Documento.Tipo.BOLETA,"B").orElseThrow());
    }
    @Test void anulacionPosteriorDevuelveDineroYStockSinAlterarCierre() {
        var caja=new CajaService(new TurnoPostgresRepository(ds),Clock.systemUTC()); var turno=UUID.randomUUID();
        caja.abrir(UUID.randomUUID(),turno,"Caja A",java.time.LocalDate.of(2026,1,1),"Encargado",n("0")); inventario.iniciar(UUID.randomUUID(),clave,false,n("1"),"");
        var ventas=new VentaService(ds,Clock.systemUTC()); var op=UUID.randomUUID(); var pagos=java.util.Map.of(MedioPago.EFECTIVO,n("100"));
        ventas.registrar(UUID.randomUUID(),op,turno,Operacion.Modalidad.VENTA,new Documento(Documento.Tipo.BOLETA,"B1",true),"","",java.util.List.of(new ItemOperacion(clave.sku(),clave.almacen(),"Espejo","unidad",n("1"),n("100"),"")),pagos,n("100"),java.util.Map.of());
        var cierre=caja.cerrar(UUID.randomUUID(),turno,caja.consultar(turno).turno().version(),n("100"),"Encargado","");
        var siguiente=UUID.randomUUID(); caja.abrir(UUID.randomUUID(),siguiente,"Caja A",java.time.LocalDate.of(2026,1,2),"Encargado",n("100"));
        var solicitud=UUID.randomUUID(); ventas.anular(solicitud,op,siguiente,"Devolución completa",pagos,java.util.Set.of(0)); ventas.anular(solicitud,op,siguiente,"Devolución completa",pagos,java.util.Set.of(0));
        assertEquals(cierre,caja.consultar(turno)); igual("0",caja.efectivoEsperado(siguiente)); igual("1",inventario.consultar(clave).orElseThrow().fisico());
        assertEquals(Operacion.Estado.ANULADA,ventas.buscarDocumento(Documento.Tipo.BOLETA,"b1").estado()); igual("0",ventas.consultar(op).saldo());
        assertThrows(ValidacionException.class,()->ventas.anular(UUID.randomUUID(),op,siguiente,"Otra",pagos,java.util.Set.of(0)));
    }
    @Test void sesionDePruebasCargaDemoSinSobrescribirYRecuperaTurnos() throws Exception {
        var preparado=com.surquillo.inventariocaja.configuracion.PreparacionBeta.preparar(System.getenv("STOCK_TEST_URL"),System.getenv("STOCK_TEST_USER"),System.getenv("STOCK_TEST_PASSWORD"),esquema);
        var demo=new DatosDemostracionService(preparado,Clock.systemUTC());demo.cargar();
        var stockDemo=new InventarioService(new StockPostgresRepository(preparado),Clock.systemUTC());var claveDemo=new ClaveStock("DEMO-RIN-GI","Surquillo");
        stockDemo.venta(UUID.randomUUID(),claveDemo,n("1"),"prueba");demo.cargar();igual("9",stockDemo.consultar(claveDemo).orElseThrow().fisico());
        var repositorio=new TurnoPostgresRepository(preparado);var servicio=new CajaService(repositorio,Clock.systemUTC());var id=UUID.randomUUID();
        servicio.abrir(UUID.randomUUID(),id,"Surquillo",java.time.LocalDate.now(),"Pruebas",n("100"));
        assertEquals(id,new TurnoPostgresRepository(preparado).abierto("Surquillo").orElseThrow().turno().id());assertEquals(1,repositorio.listar(100).size());
        var ventas=new VentaService(preparado,Clock.systemUTC());assertTrue(ventas.listar(100).isEmpty());
    }
    @Test void stockPaginaYReconstruyeFisicoYReservasEnPostgres() {
        StockConsultasTest.verificarCorteYPaginas(stock);
    }
    @Test void listaStockDistingueMinimosAgotadosYSinIniciar() {
        var catalogo=new CatalogoService(new ProductoPostgresRepository(ds));
        for(String sku:java.util.List.of("BAJO","AGOTADO","NORMAL","SIN-INICIAR")) {
            catalogo.crear(new Variante(sku,sku,"","","","","unidad",false,Variante.Origen.COMPRADO,null,"",null,null,true,0));
            if(!sku.equals("SIN-INICIAR")) {
                var k=new ClaveStock(sku,"Surquillo");inventario.iniciar(UUID.randomUUID(),k,false,n(sku.equals("AGOTADO")?"0":sku.equals("BAJO")?"2":"8"),"");
                inventario.configurarMinimo(k,n("3"));
            }
        }
        var lista=new ListaStockRepository(ds);
        assertEquals(java.util.List.of("AGOTADO","BAJO"),lista.buscar("Surquillo","","",ListaStockRepository.Estado.BAJOS).stream().map(ListaStockRepository.Articulo::sku).toList());
        assertEquals(java.util.List.of("AGOTADO"),lista.buscar("Surquillo","","",ListaStockRepository.Estado.AGOTADOS).stream().map(ListaStockRepository.Articulo::sku).toList());
        assertEquals(java.util.List.of("SIN-INICIAR"),lista.buscar("Surquillo","","",ListaStockRepository.Estado.SIN_INICIAR).stream().map(ListaStockRepository.Articulo::sku).toList());
        assertEquals(4,lista.buscar("Surquillo","","").size());
    }
    @Test void listaStockConsultaDisponibilidadYCostoSinPerderCaracteristicas() {
        var catalogo=new CatalogoService(new ProductoPostgresRepository(ds));
        var articulo=new Variante("LISTA-01","Lavadero 50%_!","Baños","Marca","Unidad","","unidad",false,
            Variante.Origen.COMPRADO,null,"",n("90"),null,true,0,java.util.Map.of("color","Blanco"));
        catalogo.crear(articulo);
        var lista=new ListaStockRepository(ds);
        assertNull(lista.buscar("Surquillo","50%_!","").getFirst().disponible());
        var claveLista=new ClaveStock("LISTA-01","Surquillo");
        inventario.iniciar(UUID.randomUUID(),claveLista,false,n("10"),"prueba");
        new ReservaService(stock,Clock.systemUTC(),id->{}).crear(UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),claveLista,n("3"),n("3"));
        igual("7",lista.buscar("Surquillo","50%_!","").getFirst().disponible());
        assertTrue(lista.buscar("Surquillo","' OR 1=1 --","").isEmpty());
        assertNull(lista.buscar("Surquillo","","").getFirst().costo());
        catalogo.actualizar(new Variante(articulo.sku(),articulo.descripcion(),articulo.categoria(),articulo.marca(),articulo.presentacion(),
            articulo.tipo(),articulo.unidad(),articulo.permiteFraccion(),articulo.origen(),articulo.contenido(),articulo.unidadContenido(),
            articulo.precioVenta(),n("40"),true,articulo.version(),articulo.atributos()));
        igual("40",lista.buscar("Surquillo","","").getFirst().costo());
        assertEquals(java.util.Map.of("color","Blanco"),catalogo.buscarSku("LISTA-01").orElseThrow().atributos());
        assertEquals(1,lista.buscar("Surquillo","","").getFirst().version());
        assertTrue(lista.buscar("Surquillo","","LISTA-01").isEmpty());
    }
    @Test void gananciaManualConservaCierreYDetectaEdicionSimultanea() throws Exception {
        var caja = new CajaService(new TurnoPostgresRepository(ds), Clock.systemUTC());
        var turno = UUID.randomUUID();
        caja.abrir(UUID.randomUUID(), turno, "Principal", java.time.LocalDate.now(), "Ana", n("0"));
        var solicitud = UUID.randomUUID();
        var operacion = UUID.randomUUID();
        var ventas = new VentaService(ds, Clock.systemUTC());
        var item = new ItemOperacion("", "", "Lavadero", "unidad", n("1"), n("50"), "");
        ventas.registrar(solicitud, operacion, turno, Operacion.Modalidad.VENTA,
                new Documento(Documento.Tipo.FACTURA, "F1", true), "", "", java.util.List.of(item),
                java.util.Map.of(MedioPago.EFECTIVO, n("50")), n("60"), java.util.Map.of());
        var cerrado = caja.cerrar(UUID.randomUUID(), turno, caja.consultar(turno).turno().version(), n("50"), "Ana", "");
        var libro = new LibroCajaRepository(ds);
        var fila = libro.documentos(turno).get(solicitud);
        assertEquals("1 unidad · Lavadero", fila.items());
        assertNull(fila.ganancia());
        libro.guardarGanancia(operacion, n("10"), null);
        assertThrows(IllegalStateException.class, () -> libro.guardarGanancia(operacion, n("12"), null));
        libro.guardarGanancia(operacion, n("-2.50"), n("10"));
        assertThrows(IllegalStateException.class, () -> libro.guardarGanancia(operacion, n("12"), n("10")));
        igual("-2.50", libro.documentos(turno).get(solicitud).ganancia());
        assertEquals(cerrado, caja.consultar(turno));
        try (var c = ds.getConnection(); var p = c.prepareStatement("SELECT count(*) FROM venta_ganancia_historial WHERE operacion=?")) {
            p.setObject(1, operacion);
            try (var r = p.executeQuery()) { r.next(); assertEquals(2, r.getInt(1)); }
        }
    }
}
