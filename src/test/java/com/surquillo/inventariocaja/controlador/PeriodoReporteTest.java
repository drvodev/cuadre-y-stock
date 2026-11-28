package com.surquillo.inventariocaja.controlador;

import org.junit.jupiter.api.Test;
import java.time.LocalDate;
import static org.junit.jupiter.api.Assertions.assertEquals;

class PeriodoReporteTest {
    @Test void semanaIncluyeLunesASabadoAunqueSeElijaDomingo() {
        var esperado=new ReporteController.Periodo(LocalDate.of(2026,11,23),LocalDate.of(2026,11,28));
        for(int dia=23;dia<=29;dia++) assertEquals(esperado,ReporteController.periodoSemanal(LocalDate.of(2026,11,dia)));
    }
    @Test void semanaPuedeCruzarMesYAnio() {
        assertEquals(new ReporteController.Periodo(LocalDate.of(2025,12,29),LocalDate.of(2026,1,3)),
                ReporteController.periodoSemanal(LocalDate.of(2026,1,1)));
        assertEquals(new ReporteController.Periodo(LocalDate.of(2026,1,5),LocalDate.of(2026,1,10)),
                ReporteController.periodoSemanal(LocalDate.of(2026,1,5)));
    }
}
