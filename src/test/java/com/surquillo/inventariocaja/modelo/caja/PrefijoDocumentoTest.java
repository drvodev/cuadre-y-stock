package com.surquillo.inventariocaja.modelo.caja;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;

class PrefijoDocumentoTest {
    @Test void prefijosCorrespondenAlTipo() {
        assertEquals("F",Documento.Tipo.FACTURA.prefijo());
        assertEquals("B",Documento.Tipo.BOLETA.prefijo());
        assertEquals("N",Documento.Tipo.NOTA_VENTA.prefijo());
    }
}
