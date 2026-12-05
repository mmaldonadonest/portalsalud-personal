package com.onest.app.catalog.dashboard.repository;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * WHERE con parametros sobre las vistas SERV_MED_V_* (alias "e"): fechas sobre FECHA, predio y
 * cuenta por igualdad sin mayusculas. Compartido por los repositorios de la fase 2 para que el
 * mismo filtro de pantalla corte igual en todas las tarjetas.
 */
final class VistaFiltro {

    /** Mismo texto que DashboardPredioFiltro.SIN_ASIGNAR: el filtro de pantalla lo manda tal cual. */
    static final String SIN_ASIGNAR = "Sin asignar";
    static final String SIN_DATO = "Sin dato";
    static final String MES = "TO_CHAR(e.FECHA, 'YYYY-MM')";
    static final String PREDIO = "NVL(e.PREDIO, '" + SIN_ASIGNAR + "')";

    private final StringBuilder sql;
    private final List<Object> params = new ArrayList<>();
    private boolean conWhere;
    /** Columna por la que se corta el periodo (desde/hasta). Por defecto la fecha de la vista; ver {@link #fechaConteo}. */
    private String fechaCol = "e.FECHA";

    VistaFiltro(String base) {
        this.sql = new StringBuilder(base);
    }

    /**
     * 4-dic-2026: cambia la columna con la que se corta el periodo (desde/hasta). Lo usan las incapacidades para
     * contar por la fecha de TERMINO (COALESCE(FECHA_TERMINO, FECHA)) en vez de la de inicio. Llamar ANTES de
     * {@link #filtros}. Los demas tableros no lo usan y siguen cortando por e.FECHA.
     */
    VistaFiltro fechaConteo(String columna) {
        this.fechaCol = columna;
        return this;
    }

    VistaFiltro filtros(LocalDate desde, LocalDate hasta, String predio, String cuenta) {
        if (desde != null) {
            and(fechaCol + " >= ?", java.sql.Date.valueOf(desde));
        }
        if (hasta != null) {
            and(fechaCol + " <= ?", java.sql.Date.valueOf(hasta));
        }
        if (predio != null && !predio.isBlank()) {
            // "Sin asignar" es seleccionable a proposito: muestra lo que falta por mapear
            if (SIN_ASIGNAR.equalsIgnoreCase(predio.trim())) {
                and("e.PREDIO IS NULL");
            } else {
                and("UPPER(e.PREDIO) = UPPER(?)", predio.trim());
            }
        }
        if (cuenta != null && !cuenta.isBlank()) {
            and("UPPER(e.CUENTA) = UPPER(?)", cuenta.trim());
        }
        return this;
    }

    /**
     * 25-nov-2026: tipo de examen de SERV_MED_V_EXAMEN. Los del Excel traen TIPO (NUEVO_INGRESO, PERIODICO,
     * POS_INCAPACIDAD); lo capturado en el portal viene con TIPO vacio y se pide como PORTAL. Valores fuera de la
     * lista se ignoran (sin corte), para que un parametro raro no deje la pantalla en ceros.
     */
    VistaFiltro tipoExamen(String tipo) {
        String t = tipo == null ? "" : tipo.trim().toUpperCase(java.util.Locale.ROOT);
        if ("PORTAL".equals(t)) {
            and("e.FUENTE = 'PORTAL'");
        } else if (TIPOS_EXAMEN_EXCEL.contains(t)) {
            and("e.FUENTE = 'EXCEL' AND e.TIPO = ?", t);
        }
        return this;
    }

    static final List<String> TIPOS_EXAMEN_EXCEL = List.of("NUEVO_INGRESO", "PERIODICO", "POS_INCAPACIDAD");

    VistaFiltro and(String condicion, Object... valores) {
        sql.append(conWhere ? " AND " : " WHERE ").append(condicion);
        conWhere = true;
        params.addAll(List.of(valores));
        return this;
    }

    String sql() {
        return sql.toString();
    }

    Object[] params() {
        return params.toArray();
    }
}
