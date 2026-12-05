package com.onest.app.catalog.dashboard.dto;

import java.util.List;

/**
 * KPIs de accidentes de trabajo para el dashboard ligero, calculados en el rango
 * [fechaInicial,fechaFinal] a partir de Servcio/consulta_accidentes_fecha (ver
 * docs/ords-accidentes-dashboard.sql).
 */
public record DashboardAccidentesDto(
        String fechaInicial,
        String fechaFinal,
        long totalAccidentes,
        double totalCosto,
        List<ConteoCostoDto> porTipoRiesgo,
        List<ConteoCostoDto> porCausaRt,
        List<ConteoCostoDto> porStatusCalificacion,
        /** Desglose por predio (via el mapeo cuenta->predio). Alimenta el ranking del
         *  Dashboard Ejecutivo y el modulo Vista por Predio. */
        List<ConteoCostoDto> porPredio,
        List<PuntoMensualDto> tendenciaMensual,
        /** Predio x tipo de riesgo, para la barra apilada del modulo Accidentabilidad. */
        List<ConteoCruzadoDto> porPredioTipo,
        /** Accidentes por mes y tipo de riesgo (cantidad = accidentes). */
        List<SerieMensualDto> tipoMensual,
        /** 2-dic-2026: genero (FEM/MASC) para la grafica de SM «personas con ST7 por genero». */
        List<ConteoCostoDto> porGenero,
        /** 2-dic-2026: cuenta para la grafica de SM «riesgos por cuenta». */
        List<ConteoCostoDto> porCuenta,
        /**
         * 2-dic-2026: accidentes del año anterior al rango (barra «Año anterior» de la grafica mensual de SM,
         * decision del usuario: derivada de la fecha, no de MES REPORTADO). 0 si no hay o no aplica.
         */
        long arrastreAnioAnterior
) {
}
