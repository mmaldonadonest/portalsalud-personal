package com.onest.app.importer.nss;

import java.util.List;

/**
 * Una columna de un layout: como se llama en el Excel, a que columna de la tabla va y como se
 * valida.
 *
 * @param encabezado        texto del encabezado en el layout (se compara normalizado: sin acentos,
 *                          mayusculas, espacios simples)
 * @param columna           columna destino en SERV_MED_XLS_*
 * @param tipo              como se interpreta la celda
 * @param maximo            largo maximo para TEXTO (en caracteres)
 * @param catalogo          nombre del catalogo cerrado para CATALOGO (ver CatalogosNss)
 * @param obligatorio       si la celda vacia es un error
 * @param negativoConAviso  solo DECIMAL: un negativo entra tal cual y se reporta como aviso, en
 *                          vez de rechazar el renglon (decision del 12-oct-2026 para el COSTO de
 *                          accidentes)
 * @param alias             otro encabezado que se acepta para la misma columna (null si no hay).
 *                          Para plantillas que traen un error de dedo que despues se puede corregir:
 *                          el archivo se reconoce con cualquiera de las dos formas.
 * @param puedeFaltar       columna agregada despues a la plantilla: si el archivo no la trae (una
 *                          version anterior), el layout se reconoce igual y la columna entra vacia
 */
public record CampoNss(String encabezado, String columna, Tipo tipo, int maximo, String catalogo,
                       boolean obligatorio, boolean negativoConAviso, String alias, boolean puedeFaltar) {

    CampoNss(String encabezado, String columna, Tipo tipo, int maximo, String catalogo,
             boolean obligatorio, boolean negativoConAviso, String alias) {
        this(encabezado, columna, tipo, maximo, catalogo, obligatorio, negativoConAviso, alias, false);
    }

    /**
     * Entero opcional que se agrego a la plantilla despues de que ya habia archivos capturados
     * (15-oct-2026: SEMANA y MES GESTACION en maternidad). Los archivos viejos se siguen reconociendo.
     */
    static CampoNss enteroNuevo(String encabezado, String columna) {
        return new CampoNss(encabezado, columna, Tipo.ENTERO, 0, null, false, false, null, true);
    }

    /**
     * MARCA (13-oct-2026): casilla 1 / 0 / vacia, como las sustancias de antidoping (una columna por
     * sustancia, varias pueden venir en 1). No tiene columna propia en la tabla: ValidadorNss junta
     * las marcadas en una columna derivada (SUSTANCIA = "AMF, MET, THC").
     */
    public enum Tipo { NSS, TEXTO, FECHA, ENTERO, DECIMAL, CATALOGO, MARCA }

    static CampoNss marca(String encabezado) {
        return new CampoNss(encabezado, null, Tipo.MARCA, 0, null, false, false, null);
    }

    /** El encabezado oficial y, si hay, los alternos ({@code alias} admite varios separados por "|"). */
    public List<String> encabezadosAceptados() {
        if (alias == null) {
            return List.of(encabezado);
        }
        List<String> todos = new java.util.ArrayList<>();
        todos.add(encabezado);
        todos.addAll(List.of(alias.split("\\|")));
        return List.copyOf(todos);
    }

    static CampoNss nss() {
        return new CampoNss("NSS", "NSS", Tipo.NSS, 13, null, true, false, null);
    }

    /**
     * NSS que el formato anterior no traia (antidoping/alcoholimetria 2026, 14-dic-2026): si la columna o la celda
     * vienen vacias, el renglon entra sin persona (ValidadorNss.reglasPrueba2026 lo pone en ceros).
     */
    static CampoNss nssQuePuedeFaltar() {
        return new CampoNss("NSS", "NSS", Tipo.NSS, 13, null, false, false, null, true);
    }

    static CampoNss texto(String encabezado, String columna, int maximo) {
        return new CampoNss(encabezado, columna, Tipo.TEXTO, maximo, null, false, false, null);
    }

    /**
     * Texto opcional que el formato 2026 de SM ya no trae (19-nov-2026: apellidos, estado civil y escolaridad de
     * nuevo ingreso): si la columna no viene, el archivo se reconoce igual y el dato queda vacio.
     */
    static CampoNss textoQuePuedeFaltar(String encabezado, String alias, String columna, int maximo) {
        return new CampoNss(encabezado, columna, Tipo.TEXTO, maximo, null, false, false, alias, true);
    }

    /** Catalogo opcional agregado despues (STATUS DE CONTRATACION, 19-nov-2026): si el archivo no la trae, vacio. */
    static CampoNss catalogoQuePuedeFaltar(String encabezado, String columna, String catalogo) {
        return new CampoNss(encabezado, columna, Tipo.CATALOGO, 0, catalogo, false, false, null, true);
    }

    /** Catalogo opcional con encabezado alterno, que puede no venir (EDAD de maternidad 2026, 27-nov-2026). */
    static CampoNss catalogoQuePuedeFaltar(String encabezado, String alias, String columna, String catalogo) {
        return new CampoNss(encabezado, columna, Tipo.CATALOGO, 0, catalogo, false, false, alias, true);
    }

    /**
     * Fecha opcional que el formato de SM dejo de traer (27-nov-2026: los 3 CORREO DE AVISO de maternidad): el
     * archivo se reconoce igual y la columna queda vacia.
     */
    static CampoNss fechaQuePuedeFaltar(String encabezado, String columna) {
        return new CampoNss(encabezado, columna, Tipo.FECHA, 0, null, false, false, null, true);
    }

    /** Texto cuyo encabezado tambien se acepta con otro nombre (PUESTO SOLICITADO o PUESTO, 19-nov-2026). */
    static CampoNss texto(String encabezado, String alias, String columna, int maximo) {
        return new CampoNss(encabezado, columna, Tipo.TEXTO, maximo, null, false, false, alias);
    }

    static CampoNss textoObligatorio(String encabezado, String columna, int maximo) {
        return new CampoNss(encabezado, columna, Tipo.TEXTO, maximo, null, true, false, null);
    }

    /** Texto obligatorio cuyo encabezado tambien se acepta con otro nombre (NOMBRE (S) o el concatenado NOMBRE). */
    static CampoNss textoObligatorio(String encabezado, String alias, String columna, int maximo) {
        return new CampoNss(encabezado, columna, Tipo.TEXTO, maximo, null, true, false, alias);
    }

    static CampoNss entero(String encabezado, String columna, boolean obligatorio) {
        return new CampoNss(encabezado, columna, Tipo.ENTERO, 0, null, obligatorio, false, null);
    }

    static CampoNss fecha(String encabezado, String columna, boolean obligatorio) {
        return new CampoNss(encabezado, columna, Tipo.FECHA, 0, null, obligatorio, false, null);
    }

    /** Fecha cuyo encabezado tambien se acepta escrito de otra forma (ver {@code alias}). */
    static CampoNss fecha(String encabezado, String alias, String columna, boolean obligatorio) {
        return new CampoNss(encabezado, columna, Tipo.FECHA, 0, null, obligatorio, false, alias);
    }

    static CampoNss entero(String encabezado, String columna) {
        return new CampoNss(encabezado, columna, Tipo.ENTERO, 0, null, false, false, null);
    }

    static CampoNss decimal(String encabezado, String columna) {
        return new CampoNss(encabezado, columna, Tipo.DECIMAL, 0, null, false, false, null);
    }

    /** Monto cuyo encabezado tambien se acepta con otro nombre («COSTOS ENF GRAL» del formato de SM, 30-nov-2026). */
    static CampoNss decimal(String encabezado, String alias, String columna) {
        return new CampoNss(encabezado, columna, Tipo.DECIMAL, 0, null, false, false, alias);
    }

    /** Monto opcional que el formato de SM no trae (COSTO TOTAL, 30-nov-2026): si no viene, se calcula o queda vacio. */
    static CampoNss decimalQuePuedeFaltar(String encabezado, String alias, String columna) {
        return new CampoNss(encabezado, columna, Tipo.DECIMAL, 0, null, false, false, alias, true);
    }

    /** Entero obligatorio con encabezado alterno («DIAS DE INCAPACIDAD (DIAS SUBSIDIADOS)», 30-nov-2026). */
    static CampoNss enteroObligatorio(String encabezado, String alias, String columna) {
        return new CampoNss(encabezado, columna, Tipo.ENTERO, 0, null, true, false, alias);
    }

    /** Monto que puede venir negativo en el Excel del servicio medico: entra y se avisa. */
    static CampoNss decimalConSigno(String encabezado, String columna) {
        return new CampoNss(encabezado, columna, Tipo.DECIMAL, 0, null, false, true, null);
    }

    static CampoNss catalogo(String encabezado, String columna, String catalogo, boolean obligatorio) {
        return new CampoNss(encabezado, columna, Tipo.CATALOGO, 0, catalogo, obligatorio, false, null);
    }

    /** Catalogo cuyo encabezado tambien se acepta con otro nombre (GENERO o SEXO, 12-nov-2026). */
    static CampoNss catalogo(String encabezado, String alias, String columna, String catalogo, boolean obligatorio) {
        return new CampoNss(encabezado, columna, Tipo.CATALOGO, 0, catalogo, obligatorio, false, alias);
    }
}
