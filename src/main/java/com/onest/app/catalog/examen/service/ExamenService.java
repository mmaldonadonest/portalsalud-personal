package com.onest.app.catalog.examen.service;

import com.onest.app.catalog.examen.client.ExamenClient;
import com.onest.app.catalog.examen.repository.ExamenHistoricoRepository;
import com.onest.app.catalog.pretest.repository.MedTagRepository;
import com.onest.app.catalog.examen.dto.ExamItem;
import com.onest.app.catalog.examen.dto.ExamenReporteDto;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;

/**
 * Examen medico (U07) - Slices 1-2: heredofamiliares + APNP / Inmunizaciones / AGO.
 * Carga los datos del WS (consulta_examen, aplanados) y arma cada seccion para la vista.
 * El guardado completo se implementa en un slice posterior (evita clobber parcial).
 */
@Service
public class ExamenService {

    // type: SINO (Si/No + OBS opcional) | TEXT | DATE
    // tag: si no es null, el campo se lee/escribe en SERV_MED_TAG con ese TYPE (no en el WS) y
    // field es la columna del WS que se muestra como respaldo cuando el tag esta vacio.
    private record Campo(String field, String label, String type, boolean hasObs, String tag, String obsTag) {
        Campo(String field, String label, String type, boolean hasObs) {
            this(field, label, type, hasObs, null, null);
        }

        Campo(String field, String label, String type, boolean hasObs, String tag) {
            this(field, label, type, hasObs, tag, null);
        }
    }

    /**
     * Observaciones de APP personales patologicos (CORRECION EMNI, 6-nov-2026). La tabla
     * SERV_MED_ANT_PER_PATOLOGICOS no tiene columnas _OBS y el WS no las recibe: viven en SERV_MED_TAG.
     * Columna -> TYPE del tag.
     */
    public static final Map<String, String> OBS_TAG_APP = Map.of(
            "ENF_CONGENITAS", "APOBCONG", "GENITAL", "APOBGENI", "ENF_PROP_INF", "APOBINFA",
            "DERMATOPATIAS", "APOBDERM", "SIST_AUDITIVO", "APOBAUDI", "RESPIRATORIO", "APOBRESP",
            "SIS_OLFATIVO", "APOBOLFA", "TRAUMATICOS", "APOBTRAU");

    private record Seccion(String dataKey, List<Campo> campos) {
    }

    private static Campo sino(String f, String l) {
        return new Campo(f, l, "SINO", true);
    }

    private static Campo sino0(String f, String l) {
        return new Campo(f, l, "SINO", false);
    }

    /** Si/No en su columna; la observacion va en SERV_MED_TAG (ver OBS_TAG_APP). */
    private static Campo sinoObsTag(String f, String l) {
        return new Campo(f, l, "SINO", false, null, OBS_TAG_APP.get(f));
    }

    private static Campo text(String f, String l) {
        return new Campo(f, l, "TEXT", false);
    }

    private static Campo date(String f, String l) {
        return new Campo(f, l, "DATE", false);
    }

    /**
     * DOSIS (16-oct-2026): numero de dosis, botones Ninguna/1/2/3 como el FT-SO-17. COVID es
     * NUMBER y el PHP lo capturaba como numero; medido en prod: 3 dosis 1,417, 2 dosis 759,
     * 4-6 dosis 121. Como Si/No, guardar convertia esas dosis en 0.
     */
    private static Campo dosis(String f, String l) {
        return new Campo(f, l, "DOSIS", false);
    }

    /**
     * SINO_TEXTO (16-oct-2026): No / Si + detalle en UN campo de texto. Pension en el PHP era texto
     * libre; medido en prod (tag pension): ~2,470 variantes de "no" (NO, NEGADO, NINGUNO, N/A...),
     * 740 vacios y ~35 con el tramite escrito ("ST7 CERRADO 2019"). Se guarda "NO" o el detalle
     * (o "SI" sin detalle); lo ya capturado no se reescribe hasta que se toque.
     */
    private static Campo sinoTexto(String f, String l) {
        return new Campo(f, l, "SINO_TEXTO", false);
    }

    private static Campo area(String f, String l) {
        return new Campo(f, l, "AREA", false);
    }

    /**
     * OPCION (13-oct-2026): una sola opcion entre botones, como el select del PHP
     * (formsEFis/EFis.html) y los chips del examen inicial. El texto elegido se guarda en ESA
     * columna; las opciones viven en examen-seccion.html.
     */
    private static Campo opcion(String f, String l) {
        return new Campo(f, l, "OPCION", false);
    }

    /**
     * OCULTO: columnas que la tabla tiene pero el PHP nunca lleno (MESOMORFO, ENDOMORFICA,
     * INTERES...): la opcion elegida se guardaba solo en la primera columna del grupo. No se
     * muestran; viajan en un hidden con su valor para que guardar no borre lo que hubiera.
     */
    private static Campo oculto(String f, String l) {
        return new Campo(f, l, "OCULTO", false);
    }

    /**
     * Texto guardado en SERV_MED_TAG (13-oct-2026). Oidos: el PHP capturaba en los tags
     * ODCAEINPEXP... y mandaba vacias las columnas de SERV_MED_OIDOS (su JS buscaba controles
     * que no existen); el impreso lee los tags. Medido 13-oct: ~3,000 NSS con tag vs 11 filas
     * con dato en SERV_MED_OIDOS. respaldo = columna del WS que se muestra si el tag esta vacio.
     */
    private static Campo tagTexto(String tag, String l, String respaldo) {
        return new Campo(respaldo, l, "TEXT", false, tag);
    }

    /**
     * Texto que solo existe en SERV_MED_TAG, sin columna del WS (15-oct-2026, FT-SO-04 rev. 05).
     * La clave de respaldo no existe en el WS, asi que lee vacio si no hay tag.
     */
    private static Campo tagSolo(String tag, String l) {
        return new Campo(tag, l, "TEXT", false, tag);
    }

    /** Fecha que solo existe en SERV_MED_TAG (como tagSolo, pero con control de fecha). */
    private static Campo tagFecha(String tag, String l) {
        return new Campo(tag, l, "DATE", false, tag);
    }

    /** Campo que solo existe en SERV_MED_TAG con el control indicado (SINO, OPCION, AREA, DATE...). */
    private static Campo tagCampo(String tipo, String tag, String l) {
        return new Campo(tag, l, tipo, false, tag);
    }

    /** C-066: observaciones de Lenguaje (tags), en el orden voz clara, conversacion fluida, coherencia. */
    public static final List<String> LENGUAJE_OBS = List.of("EXM_LENGUAJE_OBS", "EXM_CONVER_FLUIDA_OBS", "EXM_COHERENCIA_OBS");

    /**
     * Campos que el EMNI (y el formato, que los imprime Si/No) captura con botones Si/No y que Examen medico tenia
     * como texto libre (12-nov-2026). En BD: 97 % 1/0 (PHP), algunos SI/NO (EMNI), relleno "SIN OBSERVACIONES".
     */
    public static final Set<String> SINO_BOTONES = Set.of(
            "SERV_MED_ANT_PATOLOGICOS.AGUA_POTABLE", "SERV_MED_ANT_PATOLOGICOS.LUZ", "SERV_MED_ANT_PATOLOGICOS.DRENAJE",
            "SERV_MED_ANT_PATOLOGICOS.AIRE_ACONDICIONADO", "SERV_MED_ANT_PATOLOGICOS.BALANCEADA",
            "SERV_MED_ANT_PATOLOGICOS.SUFICIENTE",
            "SERV_MED_EXPLORACION_FISICA.SATISFACCION", "SERV_MED_EXPLORACION_FISICA.COMP_TRABAJO",
            "SERV_MED_EXPLORACION_FISICA.COMP_ORGANIZACION", "SERV_MED_EXPLORACION_FISICA.LENGUAJE",
            "SERV_MED_EXPLORACION_FISICA.CONVER_FLUIDA", "SERV_MED_EXPLORACION_FISICA.COHERENCIA_PALABLAS");

    /**
     * Valor de un boton Si/No: "1" (1, SI, SÍ, S), "0" (0, NO, N), "" (vacio o relleno "SIN OBS..."); cualquier otro
     * texto se regresa tal cual para conservarlo como "(capturado antes)". Lo usan EMNI y Examen medico.
     */
    public static String sinoBoton(String valor) {
        String v = valor == null ? "" : valor.trim();
        String u = v.toUpperCase(java.util.Locale.ROOT).replace('Í', 'I');
        if (u.equals("1") || u.equals("SI") || u.equals("S")) {
            return "1";
        }
        if (u.equals("0") || u.equals("NO") || u.equals("N")) {
            return "0";
        }
        if (u.isEmpty() || u.startsWith("SIN OBS")) {
            return "";
        }
        return v;
    }

    /** C-003 / P-056: especificacion libre del diagnostico; tope decidido por el usuario (20-nov-2026). */
    public static final String TAG_ESPECIFICACION_DX = "EXM_DX_ESPECIFICACION";
    /** Frecuencia en texto del aseo bucal (25-nov-2026, SM): «DIARIO», «CADA TERCER DIA». */
    public static final String TAG_ASEO_BUCAL_FREC = "EXM_ASEO_BUCAL_FREC";
    public static final int MAX_ESPECIFICACION_DX = 250;
    /**
     * 7-dic-2026 (SM via usuario): en el post incapacidad (FT-SO-13) la exploracion solo trae signos vitales y no
     * habia donde anotar lo que el medico ve en la revision. Caja libre arriba de «Plan terapeutico», maximo 100
     * palabras. Vive en SERV_MED_TAG (CONTENT es CLOB): no requiere SQL ni cambio al WS. Solo tipo 4 (VisibilidadTipo).
     */
    public static final String TAG_NOTA_EXPLORACION = "EXM_NOTA_EXPLORACION";
    public static final int MAX_PALABRAS_NOTA_EXPLORACION = 100;
    /**
     * 5-dic-2026 (usuario): «Carta compromiso» (FT-SO-25) como marca compartida Si/No, un solo dato por NSS. Se ve en
     * «Pruebas adicionales» (chips, como Ishihara) y junto al dictamen (casilla). Con Si se puede imprimir la carta con
     * CUALQUIER dictamen (antes solo Apto condicionado o restringido): a veces es apto y aun asi se ocupa. El tag se da
     * de alta en el catalogo (abajo), asi tiposTag() lo guarda y leerTags lo lee solos.
     */
    public static final String TAG_CARTA_COMPROMISO = "EXM_CARTA_COMPROMISO";
    /**
     * 15-dic-2026 (respuesta de SM: 1 a, 3 Si): la «Fecha de cumplimiento» de la carta, obligatoria cuando la carta va
     * marcada Si. Un solo dato: la escribe el examen y la corrige el modulo «Cartas compromiso» (este tag manda y el
     * seguimiento guarda su propia copia; ver CartaCompromisoService). Va junto a la bandera (tipo CARTA_FECHA).
     */
    public static final String TAG_CARTA_FECHA = "EXM_CARTA_FECHA_CUMPLIMIENTO";

    /**
     * Mensaje de error si la carta va marcada Si sin una fecha de cumplimiento valida (yyyy-MM-dd), o null si esta bien.
     * flag/fecha son los valores tal como llegan del formulario (pueden ser null).
     */
    /**
     * 15-dic-2026 (SM, opcion c): un examen no se cierra (dictamen) con el Osteomuscular FT-SO-05 incompleto; va en
     * todos los tipos. jsonNuevo = el que viene del formulario; null si no vino (pane sin abrir) -> se revisa el guardado.
     * Devuelve el mensaje de error o null.
     */
    public String errorOsteoIncompleto(String nss, String jsonNuevo) {
        String json = jsonNuevo;
        if (json == null) {
            try {
                json = tags.latestByNssAndTypePrefix(normalizeNss(nss), Osteomuscular.TAG).get(Osteomuscular.TAG);
            } catch (RuntimeException ex) {
                json = null;
            }
        }
        int faltan = Osteomuscular.faltantes(json);
        if (faltan == 0) {
            return null;
        }
        return "El Osteomuscular (FT-SO-05) tiene " + faltan + " casilla" + (faltan == 1 ? "" : "s")
                + " sin capturar. Captúralas o usa «Todo normal» (pone 0 en lo vacío) antes de guardar el dictamen.";
    }

    public static String errorCartaFecha(String flag, String fecha) {
        if (flag == null || !"SI".equalsIgnoreCase(flag.trim())) {
            return null;
        }
        String f = fecha == null ? "" : fecha.trim();
        if (f.isEmpty()) {
            return "Captura la Fecha de cumplimiento de la carta compromiso (FT-SO-25).";
        }
        try {
            LocalDate.parse(f);
            return null;
        } catch (DateTimeParseException ex) {
            return "La Fecha de cumplimiento de la carta compromiso (FT-SO-25) no es válida.";
        }
    }
    /**
     * 11-dic-2026 (usuario): «¿Desea emitir dictamen de certificación (FT-SO-31)?» Sí / N/A en el Resultado del examen,
     * como el EMNI. Solo guarda la respuesta (SI / NA); la expedicion sigue siendo la de CertificacionAptitudService
     * (boton «Expedir e imprimir» de la captura que se despliega con Sí).
     */
    public static final String TAG_FTSO31_EMITIR = "EXM_FTSO31_EMITIR";

    /** Prefijo de las claves de formulario que van a SERV_MED_TAG y no al WS. */
    private static final String PREFIJO_TAG = "TAG.";
    /**
     * Quinto dictamen del examen inicial (25-nov-2026, pedido de SM): «Pendiente estudios», candado de no
     * contratacion hasta que lleguen los estudios. No tiene bandera en SERV_MED_RESULTADO_EXAMEN (son 4 y viven en
     * el procedimiento de ORDS): se guarda como tag "1" con las 4 banderas vacias. Las graficas que cuentan las
     * banderas lo ven como «sin dictamen».
     */
    public static final String PENDIENTE_ESTUDIOS = "pendiente_estudios";
    public static final String NO_APTO = "no_apto";
    public static final String TAG_DICTAMEN_PENDIENTE = "EXM_DICTAMEN_PENDIENTE";
    /** Tipo de examen «Periódico» (tipoExamenInputO). */
    public static final String TIPO_PERIODICO = "2";

    /**
     * 11-dic-2026 (SM): el periodico tambien puede quedar pendiente y alli se llama «Pendiente laboratorio».
     * Es la MISMA marca (TAG_DICTAMEN_PENDIENTE) que el «Pendiente estudios» del examen inicial: solo cambia
     * el nombre que se muestra, asi no hace falta SQL ni tocar ORDS y el tipo de examen ya los distingue.
     */
    public static String etiquetaPendiente(String tipoExamen) {
        return TIPO_PERIODICO.equals(tipoExamen == null ? "" : tipoExamen.trim()) ? "Pendiente laboratorio" : "Pendiente estudios";
    }
    private static final String GRUPO_TAG_FISICO = "EXAMEN_FISICO";

    /**
     * Trabajos previos del modulo Examen medico (20-oct-2026). El WS de lectura no devuelve
     * SERV_MED_DET_ANT_LABORALES, asi que al reabrir la lista salia vacia y el impreso no los veia.
     * Ahora, igual que el examen inicial, viven tambien en SERV_MED_TAG (grupo HISTORIA_LABORAL,
     * tipos nombre1..4 = empresa, giro1..4, ...): de ahi se precargan y de ahi imprime el formato.
     * ancho = columnas de 12 en la tarjeta. "nombre" es el No. de trabajo (asi lo pide el WS).
     */
    public record CampoTrabajo(String clave, String etiqueta, int ancho) {
    }

    public static final int MAX_TRABAJOS = 4;
    public static final List<CampoTrabajo> CAMPOS_TRABAJO = List.of(
            new CampoTrabajo("nombre", "No. trabajo", 2), new CampoTrabajo("empresa", "Nombre de la empresa", 5),
            new CampoTrabajo("giro", "Giro", 5), new CampoTrabajo("puesto", "Puesto", 4),
            new CampoTrabajo("turno", "Turno", 2), new CampoTrabajo("antiguedad", "Antigüedad", 3),
            new CampoTrabajo("salida", "Año de salida", 3), new CampoTrabajo("descripcion", "Descripción del puesto", 4),
            new CampoTrabajo("riesgos", "Riesgos", 4), new CampoTrabajo("epp", "EPP (equipo de protección)", 4),
            new CampoTrabajo("observaciones", "Observaciones", 12));
    /** Lo manda la pantalla solo si la lista se precargo bien: sin el, el guardado no toca los tags. */
    public static final String MARCA_TRABAJOS = "trabajosPrecargados";
    private static final String GRUPO_TRABAJOS = "HISTORIA_LABORAL";
    private static final java.util.regex.Pattern CLAVE_TRABAJO = java.util.regex.Pattern.compile("^trabajos\\[(\\d+)]\\.(\\w+)$");

    /** Tipo de SERV_MED_TAG de un campo de trabajo: la empresa va en nombre{i} (asi lo lee el impreso). */
    private static String tagTrabajo(String campo, int i) {
        return ("empresa".equals(campo) ? "nombre" : campo) + i;
    }

    /**
     * Trabajos previos guardados (SERV_MED_TAG), en orden y sin huecos; "nombre" = posicion.
     * Lanza si no se pueden leer: la pantalla entonces no manda la marca y el guardado no los pisa.
     */
    public List<Map<String, String>> trabajosPrevios(String nss) {
        Map<String, String> t = tags.latestByNssAndTypeSuffix(normalizeNss(nss), "");
        List<Map<String, String>> out = new ArrayList<>();
        for (int i = 1; i <= MAX_TRABAJOS; i++) {
            Map<String, String> fila = new LinkedHashMap<>();
            boolean vacio = true;
            for (CampoTrabajo c : CAMPOS_TRABAJO) {
                if ("nombre".equals(c.clave())) {
                    continue;
                }
                String v = mostrable(t.get(tagTrabajo(c.clave(), i))).trim();
                fila.put(c.clave(), v);
                vacio &= v.isEmpty();
            }
            if (!vacio) {
                fila.put("nombre", String.valueOf(out.size() + 1));
                out.add(fila);
            }
        }
        return out;
    }

    /**
     * Saca de los campos del guardado los trabajos previos y los escribe en SERV_MED_TAG (despues del
     * WS), solo si la pantalla mando la marca. La empresa no viaja al WS (no tiene columna, igual que en
     * el examen inicial). Los lugares que quedaron sin trabajo se vacian, para que un trabajo quitado
     * desaparezca. Solo escribe lo que cambio.
     */
    private Map<String, String> separarTrabajos(Map<String, String> c) {
        if (c.remove(MARCA_TRABAJOS) == null) {
            c.keySet().removeIf(k -> k.matches("^trabajos\\[\\d+]\\.empresa$"));
            return Map.of();
        }
        java.util.TreeMap<Integer, Map<String, String>> porIndice = new java.util.TreeMap<>();
        for (Map.Entry<String, String> e : c.entrySet()) {
            java.util.regex.Matcher m = CLAVE_TRABAJO.matcher(e.getKey());
            if (m.matches()) {
                porIndice.computeIfAbsent(Integer.parseInt(m.group(1)), k -> new LinkedHashMap<>())
                        .put(m.group(2), e.getValue() == null ? "" : e.getValue().trim());
            }
        }
        c.keySet().removeIf(k -> k.matches("^trabajos\\[\\d+]\\.empresa$"));
        Map<String, String> nuevos = new LinkedHashMap<>();
        int i = 0;
        for (Map<String, String> fila : porIndice.values()) {
            boolean vacia = fila.entrySet().stream().filter(x -> !"nombre".equals(x.getKey())).allMatch(x -> x.getValue().isEmpty());
            if (vacia || i >= MAX_TRABAJOS) {
                continue;
            }
            i++;
            for (CampoTrabajo campo : CAMPOS_TRABAJO) {
                if (!"nombre".equals(campo.clave())) {
                    nuevos.put(tagTrabajo(campo.clave(), i), fila.getOrDefault(campo.clave(), ""));
                }
            }
        }
        for (int j = i + 1; j <= MAX_TRABAJOS; j++) {
            for (CampoTrabajo campo : CAMPOS_TRABAJO) {
                if (!"nombre".equals(campo.clave())) {
                    nuevos.put(tagTrabajo(campo.clave(), j), "");
                }
            }
        }
        return nuevos;
    }

    private static final Map<String, Seccion> CATALOGO = new LinkedHashMap<>();

    static {
        // ---- Antecedentes laborales (resumen): ver docs/contextoWS.txt:4871-4889
        // (SERV_MED_ANT_LABORALES). A diferencia del resto del catalogo, este bloque del WS
        // lee/escribe las claves en MINUSCULA (SERV_ANTECEDENTESLAB.edad_inicio_laboral, no
        // .EDAD_INICIO_LABORAL) - no es un typo nuestro, es el WS real. VERIFICADO 2026-08-10
        // contra datos reales: 3208/3208 filas de SERV_MED_ANT_LABORALES tienen CANTIDAD_TRABAJOS
        // y PENSION, 3207/3208 tienen EDAD_INICIO_LABORAL - las claves en minuscula si funcionan.
        CATALOGO.put("Antecedentes laborales (resumen)", new Seccion("SERV_ANTECEDENTESLAB", List.of(
                text("edad_inicio_laboral", "Edad al iniciar a laborar"),
                text("cantidad_trabajos", "¿Cuántos trabajos ha tenido?"),
                sinoTexto("pension", "Pensión IMSS o trámite pendiente (ST2/ST3/ST4/ST7/ST9)"))));

        // ---- Bloques propios de los formatos EMLE (16-oct-2026). Sin tabla en el WS: todo en
        // SERV_MED_TAG (prefijo EXM_). Que tipo ve cada uno: VisibilidadTipo. ----
        // FT-SO-17 / 18 / 20: antecedentes laborales del periodico; turno, antiguedad y motivo de
        // salida solo los pide el FT-SO-18 (egreso)
        CATALOGO.put("Puesto inicial y actual", new Seccion("SERV_MED_EXM_LABORAL", List.of(
                tagSolo("EXM_PUESTO_INICIAL", "Puesto inicial"),
                tagSolo("EXM_PUESTO_ACTUAL", "Puesto actual"),
                tagSolo("EXM_TURNO_SALIDA", "Turno"),
                tagSolo("EXM_ANTIGUEDAD", "Antigüedad"),
                tagSolo("EXM_MOTIVO_SALIDA", "Motivo de salida"))));
        // FT-SO-19 / 20: trabajos de riesgo del personal de mantenimiento
        CATALOGO.put("Antecedentes laborales específicos", new Seccion("SERV_MED_EXM_ESPECIFICOS", List.of(
                tagCampo("SINO", "EXM_ESP_ALTURA", "Trabajo en altura"),
                tagCampo("SINO", "EXM_ESP_CALIENTE", "Trabajo en caliente"),
                tagCampo("SINO", "EXM_ESP_CONFINADOS", "Espacios confinados"),
                tagCampo("SINO", "EXM_ESP_CERTIFICADO", "¿Está certificado en trabajo de...?"),
                tagCampo("SINO", "EXM_ESP_EXAMEN_ANIO", "¿Aprobó el examen médico hace menos de un año?"),
                tagCampo("SINO", "EXM_ESP_MEDICAMENTOS", "¿Ha tomado medicamentos en las últimas 24 h?"),
                tagSolo("EXM_ESP_MEDICAMENTOS_CUALES", "¿Cuáles medicamentos?"),
                tagCampo("SINO", "EXM_ESP_EPILEPSIA", "¿Sufre de epilepsia, mareos o vértigo?"),
                tagCampo("SINO", "EXM_ESP_AEROFOBIA", "¿Miedo a las alturas (aerofobia)?"),
                tagCampo("SINO", "EXM_ESP_ASMA", "¿Sufre de asma, alergias o hiperactividad bronquial?"),
                tagCampo("SINO", "EXM_ESP_PULMONAR_CARDIACA", "¿Padece alguna enfermedad pulmonar o cardiaca?"),
                tagCampo("SINO", "EXM_ESP_CLAUSTROFOBIA", "¿Miedo a áreas cerradas (claustrofobia)?"))));
        // FT-SO-16: en lugar de antecedentes laborales
        CATALOGO.put("Cambio de puesto", new Seccion("SERV_MED_EXM_CAMBIO_PUESTO", List.of(
                tagSolo("EXM_PUESTO_ANTERIOR", "Puesto anterior"),
                tagCampo("DATE", "EXM_FECHA_ING_ANTERIOR", "Fecha de ingreso (puesto anterior)"),
                tagCampo("AREA", "EXM_MOTIVO_CAMBIO", "Motivo del cambio"),
                tagSolo("EXM_CAMBIO_PUESTO_ACTUAL", "Puesto actual"),
                tagCampo("DATE", "EXM_FECHA_ING_ACTUAL", "Fecha de ingreso (puesto actual)"))));
        // FT-SO-13: la incapacidad que origina el examen. Dias, ramo, tipo y fechas se precargan de
        // la ultima incapacidad del NSS (PrecargaFormato); diagnostico y tratamiento los escribe el medico
        CATALOGO.put("Antecedentes de la incapacidad", new Seccion("SERV_MED_EXM_INCAPACIDAD", List.of(
                tagCampo("AREA", "EXM_INC_DIAGNOSTICO", "Diagnóstico"),
                tagCampo("OPCION", "EXM_INC_RAMO", "Ramo del seguro"),
                tagCampo("OPCION", "EXM_INC_TIPO", "Tipo de incapacidad"),
                // en este orden y en un solo renglon: termino = inicio + dias - 1 (nss-search.html :: exIncTermino)
                tagCampo("DATE", "EXM_INC_INICIO", "Fecha de inicio"),
                tagSolo("EXM_INC_DIAS", "Días de incapacidad"),
                tagCampo("DATE", "EXM_INC_TERMINO", "Fecha de término"),
                tagCampo("AREA", "EXM_INC_TRATAMIENTO", "Tratamiento"))));

        // ---- Antecedentes heredofamiliares (Slice 1): Si/No + observaciones ----
        CATALOGO.put("Neurología", new Seccion("NEUROLOGIA", List.of(
                sino("AVC", "AVC (accidente vascular cerebral)"),
                sino("EPILEPSIA", "Epilepsia"),
                sino("PARALISIS_FACIAL", "Parálisis facial"),
                sino("PARKINSON", "Parkinson"),
                sino("ALZHEIMER", "Alzheimer"),
                sino("MIGRAÑA", "Migraña"))));
        CATALOGO.put("Cardiopatía", new Seccion("CARDIOPATIA", List.of(
                sino("CARDIOPATIA_ISQUEMICA", "Cardiopatía isquémica"),
                sino("HIPERTENSION", "Hipertensión"),
                sino("HIPOTENSION", "Hipotensión"),
                sino("INSUFICIENCIA_CARDIACA", "Insuficiencia cardíaca"),
                sino("INSUFICIENCIA_VASCULAR_PERIFERICA", "Insuf. vascular periférica"))));
        CATALOGO.put("Neumopatía", new Seccion("NEUMOPATICA", List.of(
                sino("BRONQUITIS", "Bronquitis"),
                sino("TUBERCULOSIS", "Tuberculosis"),
                sino("ASMA", "Asma"),
                sino("INSUFICIENCIA_RESPIRATORIA", "Insuf. respiratoria"))));
        CATALOGO.put("Toxicológico", new Seccion("TOXICOLOGIOCAS", List.of(
                sino("ALCOHOLISMO", "Alcoholismo"),
                sino("TABAQUISMO", "Tabaquismo"),
                sino("DROGAS", "Drogas"))));
        CATALOGO.put("Nefropatías", new Seccion("NEFROPATIA", List.of(
                sino("IRC", "IRC (insuficiencia renal crónica)"),
                sino("LITASIS", "Litiasis"))));
        CATALOGO.put("Endocrinas", new Seccion("ENDOCRINA", List.of(
                sino("DM", "Diabetes mellitus"),
                sino("HIPERTIROIDISMO", "Hipertiroidismo"),
                sino("HIPOTIROIDISMO", "Hipotiroidismo"))));
        CATALOGO.put("Obesidad", new Seccion("OBESIDAD", List.of(
                sino("TRANSTORNO_DE_CRECIMIENTO", "Trastorno de crecimiento"))));
        CATALOGO.put("Mentales", new Seccion("MENTALES", List.of(
                sino("NEUROSIS", "Neurosis"),
                sino("PSICOSIS", "Psicosis"),
                sino("INTENTO_DE_SUICIDIO", "Intento de suicidio"),
                sino("ESQUIZOFRENIA", "Esquizofrenia"))));
        CATALOGO.put("Generales", new Seccion("GENERALES", List.of(
                sino("CANCER", "Cáncer"),
                sino("ALERGIAS", "Alergias"),
                sino("MALFORMACIONES", "Malformaciones"))));
        CATALOGO.put("Otras", new Seccion("OTRAS", List.of(
                sino("OTRAS", "Otras"))));

        // ---- Heredofamiliares (resumen por categoria): bloque separado en el WS,
        // ver docs/contextoWS.txt:1143-1160 (tabla SERV_MED_HEREDOFAMILIAR, un *_ID por categoria).
        // Significado exacto del valor numerico no confirmado (severidad/tipo vs. flag) - se captura
        // como texto libre para no asumir un rango o catalogo de valores no documentado.
        CATALOGO.put("Heredofamiliares (resumen)", new Seccion("HEREDOFAMILIARES", List.of(
                text("NEUROLOGIA_ID", "Neurología"),
                text("CARDIOPATIA_ID", "Cardiopatía"),
                text("NEUMOPATICA_ID", "Neumopatía"),
                text("TOXICOLOGICO_ID", "Toxicológico"),
                text("NEFROPATIAS_ID", "Nefropatías"),
                text("ENDOCRINAS_ID", "Endocrinas"),
                text("OBESIDAD_ID", "Obesidad"),
                text("MENTALES_ID", "Mentales"),
                text("GENERALES_ID", "Generales"),
                text("OTRAS_ID", "Otras"))));

        // ---- Antecedentes personales no patologicos (APNP): texto ----
        CATALOGO.put("APNP (no patológicos)", new Seccion("SERV_MED_ANT_PATOLOGICOS", List.of(
                text("HABITACION", "Habitación"),
                text("NO_DORMITORIOS", "No. dormitorios"),
                text("NO_HABITANTES", "No. habitantes"),
                text("PISO", "Piso"),
                text("TECHO", "Techo"),
                text("AGUA_POTABLE", "Agua potable"),
                text("LUZ", "Luz"),
                text("DRENAJE", "Drenaje"),
                text("CONVIVENCIA_CON_ANIMALES", "Convivencia con animales"),
                text("AIRE_ACONDICIONADO", "Aire acondicionado"),
                text("RELIGION", "Religión"),
                text("HIGIENE_PERSONAL", "Higiene personal"),
                text("BAÑO", "Baño"),
                text("CAMBIO_DE_ROPA", "Cambio de ropa"),
                text("ASEO_BUCAL", "Aseo bucal"),
                // 25-nov-2026 (Word SM, punto 5): junto al numero, la frecuencia en texto («DIARIO», «CADA TERCER
                // DIA»). La tabla no tiene columna para eso: va a SERV_MED_TAG.
                tagSolo(TAG_ASEO_BUCAL_FREC, "Aseo bucal (frecuencia)"),
                text("ALIMENTACION", "Alimentación"),
                text("NO_COMIDAS_AL_DIA", "No. comidas al día"),
                text("BALANCEADA", "Balanceada"),
                text("SUFICIENTE", "Suficiente"),
                text("DEPORTE", "Deporte"),
                text("FC1", "Frecuencia (deporte)"),
                text("HOBBIES_PASATIEMPOS", "Hobbies / pasatiempos"),
                text("FC2", "Frecuencia (hobbies)"))));

        // ---- Inmunizaciones: vacunas Si/No + fecha de influenza + COVID por dosis (FT-SO-17) ----
        // FECHA de la tabla es la de COVID (asi la rotulaba el PHP y casi solo hay fecha donde hay
        // dosis); la de influenza el PHP la guardaba en el tag fechaINFLUEN (saveContactosEmergencia.php).
        CATALOGO.put("Inmunizaciones", new Seccion("SERV_MED_INMUNIZACIONES", List.of(
                sino0("BLG", "BCG"),
                sino0("SABIN", "Sabin"),
                sino0("DPT", "DPT"),
                sino0("HEPATITIS_B", "Hepatitis B"),
                sino0("SR", "SR"),
                sino0("INFLUENZA", "Influenza"),
                sino0("TD", "Td"),
                tagFecha("fechaINFLUEN", "Fecha influenza"),
                tagFecha("fechaTD", "Fecha Td"),
                dosis("COVID", "COVID-19 (dosis)"),
                date("FECHA", "Fecha COVID"))));

        // ---- Antecedentes gineco-obstetricos (AGO): texto ----
        CATALOGO.put("Gineco-obstétricos (AGO)", new Seccion("SERV_MED_ANT_GIN_OBSTETRICOS", List.of(
                text("MENARCA", "Menarca"),
                text("RITMO", "Ritmo"),
                text("IVSA", "IVSA"),
                text("FUM", "FUM"),
                // G, P, A, C: orden de los FT-SO (16-oct-2026)
                text("G", "Gesta (G)"),
                text("P", "Partos (P)"),
                text("A", "Abortos (A)"),
                text("C", "Cesáreas (C)"),
                text("MET_PLANIFICACION", "Método de planificación"),
                text("PAPANICOLAOU", "Papanicolaou"),
                text("INFECC_REP", "Infecciones (rep.)"),
                text("FUP", "FUP"))));

        // ---- Antecedentes personales patologicos (APP): Si/No (+ obs) ----
        CATALOGO.put("APP: personales patológicos", new Seccion("SERV_MED_ANT_PER_PATOLOGICOS", List.of(
                sinoObsTag("ENF_CONGENITAS", "Enf. congénitas"),
                // etiquetas como el FT-SO-04 rev. 05 (filas 66-69), con su aclaracion entre parentesis
                sinoObsTag("GENITAL", "Genital (prolapsos)"),
                sinoObsTag("ENF_PROP_INF", "Enf. propias de la infancia"),
                sinoObsTag("DERMATOPATIAS", "Dermatopatías"),
                sinoObsTag("SIST_AUDITIVO", "Sistema auditivo (sordera, perforación de tímpano)"),
                sinoObsTag("RESPIRATORIO", "Respiratorio"),
                sinoObsTag("SIS_OLFATIVO", "Sistema olfativo"),
                sinoObsTag("TRAUMATICOS", "Traumáticos"))));
        CATALOGO.put("APP: oftalmológico", new Seccion("SERV_MED_OFTALMOLOGICO", List.of(
                sino("USO_LENTES", "Uso de lentes"),
                sino("ASTIGMATISMO", "Astigmatismo"),
                sino("PRESBICIA", "Presbicia"),
                sino("ESTRABISMO", "Estrabismo"),
                sino("DALTONISMO", "Daltonismo"),
                sino("DESPENDIMIENTO_RET", "Desprendimiento de retina"),
                sino("MIOPIA", "Miopía"))));
        CATALOGO.put("APP: digestivo", new Seccion("SERV_MED_DIGESTIVO", List.of(
                sino("HERNIAS", "Hernias"),
                sino("CIRROSIS", "Cirrosis"),
                sino("COLITIS", "Colitis"),
                sino("GASTRITIS", "Gastritis y esofagitis"),
                sino("HEMORROIDES", "Hemorroides"),
                sino("CIRUGIAS", "Cirugías"))));
        CATALOGO.put("APP: renal", new Seccion("SERV_MED_RENAL", List.of(
                sino("INCONTINENSIA", "Incontinencia"),
                sino("INSUFICIENCIA", "Insuficiencia"),
                sino("LITIASIS", "Litiasis"))));
        CATALOGO.put("APP: sistema nervioso", new Seccion("SERV_MED_SIST_NERVIOSO", List.of(
                sino("ANEURISMA", "Aneurisma"),
                sino("ENF_DEG_MUS_NEU", "Enf. degenerativas musculares y neuronales"),
                sino("ACC_CER_VASCU", "Accidente cerebrovascular"),
                sino("EPILEPSIA", "Epilepsia"),
                sino("PAR_FACIAL", "Parálisis facial"))));
        CATALOGO.put("APP: músculo-esquelético", new Seccion("SERV_MED_MUS_ESQUELETICO", List.of(
                sino("ESCOLIOSIS", "Escoliosis"),
                sino("XIFOSIS", "Xifosis"),
                sino("LORDOSISI", "Lordosis"),
                sino("LUMBALGIA ", "Lumbalgia"),
                sino("BASCULAMIENTO", "Basculamiento"),
                sino("ALTERACION_DISCAL", "Alteración discal"))));
        CATALOGO.put("APP: cardiovascular", new Seccion("SERV_MED_CARDIO_NO_PATO", List.of(
                sino("ANEURISMA", "Aneurisma"),
                sino("HIPERTENSION", "Hipertensión"),
                sino("HIPOTENSION", "Hipotensión"),
                sino("INFARTOS ", "Infartos"),
                sino("INSUFIC_CAR", "Insuficiencia cardíaca"))));
        CATALOGO.put("APP: toxicológico", new Seccion("SERV_MED_TOXI_NO_PATO", List.of(
                sino("TABAQUISMO", "Tabaquismo"),
                sino("ALCOHOLISMO", "Alcoholismo"),
                sino("DROGAS", "Drogas"),
                // la pregunta del FT-SO-04: "¿Algun trastorno que repercuta en la manipulacion de cargas manuales?"
                sino("ALT_CARGA ", "Trastorno que afecte la manipulación de cargas"),
                sino("PERFORACIONES", "Perforaciones"),
                sino("TATUAJES", "Tatuajes"),
                sino("ALERGIAS", "Alergias"))));
        CATALOGO.put("APP: endocrino", new Seccion("SERV_MED_ENDOCRI_NO_PATO", List.of(
                sino("DIABETES", "Diabetes"),
                sino("HIPERTIROIDISMO", "Hipertiroidismo"),
                sino("HIPOTIROIDISMO", "Hipotiroidismo"))));
        // FT-SO-17 (periodico, 15-oct-2026): categorias del formato que no tienen tabla en el WS.
        // Texto en SERV_MED_TAG: "NEGADOS" o el antecedente. Sin columna de respaldo.
        CATALOGO.put("APP: otros", new Seccion("SERV_MED_APP_OTROS", List.of(
                tagSolo("APPHEMATOPATIAS", "Hematopatías"),
                tagSolo("APPTRANSFUSIONALES", "Transfusionales"),
                tagSolo("APPQUIRURGICOS", "Quirúrgicos"))));

        // ---- Padecimiento actual / Interrogatorio (textarea) ----
        CATALOGO.put("Padecimiento actual", new Seccion("SERV_MED_PADECI_ACTUAL", List.of(
                area("OBSERVACIONES", "Observaciones"))));
        CATALOGO.put("Interrogatorio por aparatos", new Seccion("SERV_MED_INT_APARATO_SIST", List.of(
                area("OBSERVACIONES", "Observaciones"))));

        // ---- Exploracion fisica (signos, somatotipo, actitud) ----
        CATALOGO.put("Exploración física", new Seccion("SERV_MED_EXPLORACION_FISICA", List.of(
                text("PESO", "Peso"), text("TALLA", "Talla"), text("IMC", "IMC"),
                text("FC", "FC"), text("FR", "FR"), text("TA", "TA"), text("TEMP", "Temperatura"),
                // 7-dic-2026 (SM): el perimetro de cintura y cadera (CINT/CAD del impreso) debe capturarse aqui, en
                // Exploracion fisica junto a los signos, en TODOS los tipos. Antes solo estaban en «Datos generales del
                // examen» (SpO2/agencia), colapsado, y el medico no los encontraba. tagSolo = mismo tag/grupo
                // (CINTURA/CADERA, EXAMEN_FISICO) que ya leia el impreso; el WS no tiene columna para ellos.
                tagSolo("CINTURA", "Cintura (cm)"), tagSolo("CADERA", "Cadera (cm)"),
                // Constitucion, estado emocional, facies y marcha: en el PHP eran UN select cada uno y
                // el texto elegido se guardaba en la primera columna del grupo (ECTOMORFICO,
                // SERENIDAD, HIPOCRITA, PARKINSON); las demas columnas nunca se llenaron (13-oct-2026)
                opcion("ECTOMORFICO", "Constitución"), oculto("MESOMORFO", "Mesomorfo"), oculto("ENDOMORFICA", "Endomórfica"),
                text("SATISFACCION", "Satisfacción"), text("COMP_TRABAJO", "Comp. trabajo"), text("COMP_ORGANIZACION", "Comp. organización"),
                text("TIEMPO", "Tiempo"), text("ESPACIO", "Espacio"), text("PERSONA", "Persona"),
                opcion("SERENIDAD", "Estado emocional"), oculto("INTERES", "Interés"), oculto("ANTAGONICO", "Antagónico"),
                oculto("ENTUSIASTA", "Entusiasta"), oculto("ENOJO", "Enojo"), opcion("HIPOCRITA", "Facies"),
                oculto("ICTERICA", "Ictérica"), oculto("ANEMICA", "Anémica"), oculto("TIROIDEA", "Tiroidea"),
                oculto("NOLMAL_FASCIES", "Facies normal"), opcion("PARKINSON", "Marcha"), oculto("HEMIPLEJICO", "Hemipléjico"),
                oculto("ATAXICA", "Atáxica"), oculto("HEMIPARESIA", "Hemiparesia"), oculto("NORMAL_MARCHA", "Marcha normal"),
                text("LENGUAJE", "Lenguaje"), text("CONVER_FLUIDA", "Conversación fluida"), text("COHERENCIA_PALABLAS", "Coherencia de palabras"),
                // C-066 (10-nov, Word SM punto 1): caja de texto en cada renglon de Lenguaje. El WS no tiene
                // columna para la observacion: va a SERV_MED_TAG, como Oidos. Opcional (no cuenta en el avance).
                tagSolo(LENGUAJE_OBS.get(0), "Voz clara y fuerte (observación)"),
                tagSolo(LENGUAJE_OBS.get(1), "Conversación fluida (observación)"),
                tagSolo(LENGUAJE_OBS.get(2), "Coherencia de palabras (observación)"))));
        CATALOGO.put("Cráneo", new Seccion("SERV_MED_CRANEO", List.of(
                text("OJOS", "Ojos"), text("PUPILAS", "Pupilas"), text("CONJUNTIVAS", "Conjuntivas"),
                text("REFLEJOS", "Reflejos"), text("FONDO_OJO", "Fondo de ojo"))));
        CATALOGO.put("Agudeza visual", new Seccion("SERV_MED_AGUDEZA_VISUAL", List.of(
                // SL/CL del FT-SO-04: OD/OIZ es la medida SIN lentes; la medida CON lentes ya la
                // capturaba el PHP en estos tags (medido 15-oct-2026: "20/10", "20/20", "SDPA", "N/A"...;
                // solo 43 de ~2,100 son 0/1). pdfGenerator.php los imprimia mal como Si/No.
                text("OD", "Ojo derecho sin lentes (SL)"), text("OIZ", "Ojo izquierdo sin lentes (SL)"),
                tagSolo("LENTEOJODERECHOEXP", "Ojo derecho con lentes (CL)"),
                tagSolo("LENTEOJOIZQUIERDOEXP", "Ojo izquierdo con lentes (CL)"),
                text("COLORES", "Colores"))));
        CATALOGO.put("Nariz", new Seccion("SERV_MED_NARIZ", List.of(
                text("CAVIDAD_NASAL", "Cavidad nasal"), text("MUCOSA", "Mucosa"),
                text("TABIQUE_NASA", "Tabique nasal"), text("OLFATO", "Olfato"))));
        CATALOGO.put("Columna vertebral", new Seccion("SERV_MED_COLUMNA_VERTEBRAL", List.of(
                text("CERVICA", "Cervical"), text("DORSAL", "Dorsal"), text("LUMBAR", "Lumbar"))));
        CATALOGO.put("Boca", new Seccion("SERV_MED_BOCA", List.of(
                text("LESIONES", "Lesiones"), text("ENCIAS", "Encías"), text("OROIFARINGE", "Orofaringe"))));
        // Los nombres de tag no corresponden a la etiqueta (OD = OIMEMTIMINPEXP): es el mapeo del
        // PHP (formsEFis/EFis.html) y del impreso (examen-documento.html), se respeta tal cual
        CATALOGO.put("Oídos", new Seccion("SERV_MED_OIDOS", List.of(
                oculto("CAE", "CAE"), oculto("MEM_TIM", "Membrana timpánica"), oculto("AGUD_AUDIT", "Agudeza auditiva"),
                oculto("OD", "Oído derecho"), oculto("OI", "Oído izquierdo"),
                tagTexto("ODCAEINPEXP", "CAE", "CAE"),
                tagTexto("ODMEMTIMINPEXP", "Membrana timpánica", "MEM_TIM"),
                tagTexto("ODAGAUDIINPEXP", "Agudeza auditiva", "AGUD_AUDIT"),
                tagTexto("OIMEMTIMINPEXP", "Oído derecho (OD)", "OD"),
                tagTexto("OIAGAUDIINPEXP", "Oído izquierdo (OI)", "OI"))));
        CATALOGO.put("Tórax", new Seccion("SERV_MED_TORAX", List.of(
                text("RUIDOS_CARDIACOS", "Ruidos cardíacos"), text("REG_PRECORDIAL", "Región precordial"),
                text("CAMPOS_PULM", "Campos pulmonares"))));
        CATALOGO.put("Columna (movilidad)", new Seccion("SERV_MED_COLUMNA_VERTEBRAL_AUX", List.of(
                text("DEFORMACIONES", "Deformaciones"), text("DOLOR", "Dolor"), text("MOVIMIENTOS", "Movimientos"),
                text("MARCHA", "Marcha"), text("LASSEGUE", "Lassegue"), text("PUNTA_TALON", "Punta-talón"))));
        CATALOGO.put("Abdomen", new Seccion("SERV_MED_ABDOMEN", List.of(
                text("FORMA", "Forma"), text("VISCEROMEGALIAS", "Visceromegalias"), text("HERNIAS", "Hernias"),
                text("DOLOR", "Dolor"), text("PERISTALSIS", "Peristalsis"))));
        CATALOGO.put("Genitales", new Seccion("SERV_MED_GENITALES", List.of(
                text("MASCULINO", "Masculino"), text("FEMENINO", "Femenino"))));
        CATALOGO.put("Urinario", new Seccion("SERV_MED_URINARIO", List.of(
                text("PUNTOS_URETRALES", "Puntos ureterales"), text("FOSAS_RENALES", "Fosas renales"))));
        CATALOGO.put("Extremidades", new Seccion("SERV_MED_EXTREMIDADES", List.of(
                text("SUPERIOR", "Superior"), text("INFERIOR", "Inferior"), text("IVP", "IVP"), text("EDEMA", "Edema"))));
        CATALOGO.put("Piel", new Seccion("SERV_MED_PIEL", List.of(
                text("LUNARES", "Lunares"), text("PIGMENTACION", "Pigmentación"), text("CICATRICES_QUIRUR", "Cicatrices quirúrgicas"))));
        // FT-SO-05 (9-nov-2026, en TODOS los examenes): el cuestionario completo en un solo tag JSON (ver Osteomuscular).
        // Tipo OSTEO = su propia captura (fragments/osteomuscular.html). No hay tabla: el nombre es solo de referencia.
        CATALOGO.put(Osteomuscular.SECCION, new Seccion("SERV_MED_OSTEOMUSCULAR", List.of(
                tagCampo("OSTEO", Osteomuscular.TAG, "Cuestionario de síntomas osteomusculares"))));
        CATALOGO.put("Cuello", new Seccion("SERV_MED_CUELLO", List.of(
                text("DEFORMACIONES_OBS", "Deformaciones"), text("TIROIDES_OBS", "Tiroides"), text("TRAQUEA_OBS", "Tráquea"))));
        CATALOGO.put("Dientes", new Seccion("SERV_MED_DIENTES", List.of(
                text("DIENTE_11", "11"), text("DIENTE_12", "12"), text("DIENTE_13", "13"), text("DIENTE_14", "14"),
                text("DIENTE_15", "15"), text("DIENTE_16", "16"), text("DIENTE_17", "17"), text("DIENTE_18", "18"),
                text("DIENTE_21", "21"), text("DIENTE_22", "22"), text("DIENTE_23", "23"), text("DIENTE_24", "24"),
                text("DIENTE_25", "25"), text("DIENTE_26", "26"), text("DIENTE_27", "27"), text("DIENTE_28", "28"),
                text("DIENTE_31", "31"), text("DIENTE_32", "32"), text("DIENTE_33", "33"), text("DIENTE_34", "34"),
                text("DIENTE_35", "35"), text("DIENTE_36", "36"), text("DIENTE_37", "37"), text("DIENTE_38", "38"),
                text("DIENTE_41", "41"), text("DIENTE_42", "42"), text("DIENTE_43", "43"), text("DIENTE_44", "44"),
                text("DIENTE_45", "45"), text("DIENTE_46", "46"), text("DIENTE_47", "47"), text("DIENTE_48", "48"))));

        // C-069 (10-nov-2026): prueba de Ishihara, todo en un tag JSON (ver Ishihara). Solo la pinta el examen
        // inicial (hoja de Exploracion); NO va en GRUPOS, asi que el modulo Examen medico no la muestra.
        // 26-nov-2026: la misma banda, en pantalla «Pruebas adicionales», trae ademas FT-SO-08/10/01/14 (un tag JSON
        // cada uno, ver PruebasAdicionales)
        List<Campo> adicionales = new java.util.ArrayList<>();
        adicionales.add(tagCampo("ISHIHARA", Ishihara.TAG, "Prueba de Ishihara"));
        PruebasAdicionales.PRUEBAS.forEach(p -> adicionales.add(
                tagCampo(PruebasAdicionales.TIPO_ITEM, p.tag(), p.codigo() + " " + p.titulo())));
        // 5-dic-2026 (usuario): «Carta compromiso» entre las pruebas adicionales (chips Si/No), como Ishihara
        adicionales.add(tagCampo("CARTA", TAG_CARTA_COMPROMISO, "Carta compromiso (FT-SO-25)"));
        adicionales.add(tagCampo("CARTA_FECHA", TAG_CARTA_FECHA, "Fecha de cumplimiento (FT-SO-25)"));
        CATALOGO.put(Ishihara.SECCION, new Seccion("SERV_MED_ISHIHARA", List.copyOf(adicionales)));
        // 27-nov-2026 (usuario): las 4 pruebas FT-SO (sin Ishihara) tambien en el examen periodico del modulo Examen
        // medico. Mismos tags que en el examen inicial (el tag es por NSS, como todos los del modulo); que tipos la
        // ven lo dice VisibilidadTipo. 5-dic-2026: tambien «Carta compromiso»
        // 7-dic-2026 (respuesta de SM): Ishihara va en el EMNI y en el periodico, en ningun otro examen. Mismo tag
        // EXM_ISHIHARA que el EMNI; primero, como en la banda del EMNI.
        List<Campo> adicionalesPeriodico = new java.util.ArrayList<>();
        adicionalesPeriodico.add(tagCampo("ISHIHARA", Ishihara.TAG, "Prueba de Ishihara"));
        PruebasAdicionales.PRUEBAS.forEach(p -> adicionalesPeriodico.add(
                tagCampo(PruebasAdicionales.TIPO_ITEM, p.tag(), p.codigo() + " " + p.titulo())));
        adicionalesPeriodico.add(tagCampo("CARTA", TAG_CARTA_COMPROMISO, "Carta compromiso (FT-SO-25)"));
        adicionalesPeriodico.add(tagCampo("CARTA_FECHA", TAG_CARTA_FECHA, "Fecha de cumplimiento (FT-SO-25)"));
        CATALOGO.put(PruebasAdicionales.SECCION, new Seccion("SERV_MED_PRUEBAS_ADIC", List.copyOf(adicionalesPeriodico)));

        // ---- Estudios / Diagnostico / Plan / Resultado ----
        CATALOGO.put("Estudios realizados", new Seccion("SERV_MED_ESTUDIOS_REALIZADOS", List.of(
                area("RESULTADOS", "Resultados"))));
        // C-003 / P-056 (20-nov-2026, respuesta de SM: b): «Especificación» opcional junto al diagnóstico, para el
        // detalle que el catalogo CIE-10 no trae. Vive en SERV_MED_TAG (el WS no tiene la columna); las graficas
        // siguen contando por la clave del diagnostico, nunca por este texto.
        CATALOGO.put("Diagnóstico", new Seccion("SERV_MED_DIAGNOSTICO", List.of(
                area("OBSERVACIONES", "Diagnóstico actual"),
                tagCampo("AREA", TAG_ESPECIFICACION_DX, "Especificación (opcional)"))));
        // 7-dic-2026: la nota de exploracion va ARRIBA del plan (pedido de SM); solo la ve el post incapacidad
        CATALOGO.put("Plan terapéutico", new Seccion("SERV_MED_PLAN_TERAPIA", List.of(
                tagCampo("AREA", TAG_NOTA_EXPLORACION, "Nota de exploración física"),
                area("OBSERVACIONES", "Plan terapéutico"))));
        // 5-dic-2026 (usuario): la casilla «Requiere carta compromiso» junto al dictamen. Mismo tag que los chips de
        // Pruebas adicionales (un solo dato); con Si se habilita imprimir la FT-SO-25 aunque sea apto.
        CATALOGO.put("Resultado del examen", new Seccion("SERV_MED_RESULTADO_EXAMEN", List.of(
                new Campo("DICTAMEN", "Dictamen", "RESULTADO", false),
                tagCampo("CARTA", TAG_CARTA_COMPROMISO, "Carta compromiso (FT-SO-25)"),
                tagCampo("CARTA_FECHA", TAG_CARTA_FECHA, "Fecha de cumplimiento (FT-SO-25)"),
                // 7-dic-2026 (SM): este texto es tambien la «Condicion a cumplir» de la carta; con «Observaciones» a
                // secas no lo encontraban (una carta salio con «NA»)
                area("OBSERVACIONES", "Observaciones / Condición a cumplir (carta compromiso)"),
                // 11-dic-2026: el EMNI la pregunta en su Plan terapeutico (ExamenInicialService); aqui va al final
                tagCampo("FTSO31", TAG_FTSO31_EMITIR, "¿Desea emitir dictamen de certificación de aptitud médica laboral (FT-SO-31)?"))));
    }

    /** Grupo de secciones para agrupar los botones de navegacion en la UI. */
    public record Grupo(String nombre, List<String> secciones) {
    }

    // Agrupacion puramente de UI (no afecta guardado/lectura) - un nombre de seccion que no
    // aparezca aqui simplemente no se agrupa (no rompe el catalogo si cambia).
    // Un grupo por seccion del FT-SO-04 / FT-SO-17, con su mismo titulo y orden (16-oct-2026);
    // los dos coinciden si la exploracion se lee por columnas, que es como estan maquetados.
    // Heredofamiliares y APNP solo los pide el FT-SO-04: examen-shell.html los oculta en el
    // periodico y ahi agrega «"Inmunizaciones"» al titulo de no patologicos, como el FT-SO-17.
    // Los nombres de grupo los compara examen-shell.html: si cambian, cambiarlos tambien alla.
    private static final List<Map.Entry<String, List<String>>> GRUPOS = List.of(
            Map.entry("Antecedentes laborales", List.of(
                    "Antecedentes laborales (resumen)", "Puesto inicial y actual")),
            Map.entry("Antecedentes laborales específicos", List.of(
                    "Antecedentes laborales específicos")),
            Map.entry("Cambio de puesto", List.of(
                    "Cambio de puesto")),
            Map.entry("Antecedentes de la incapacidad", List.of(
                    "Antecedentes de la incapacidad")),
            Map.entry("Antecedentes heredofamiliares", List.of(
                    "Neurología", "Cardiopatía", "Neumopatía", "Toxicológico", "Nefropatías",
                    "Endocrinas", "Obesidad", "Mentales", "Generales", "Otras",
                    "Heredofamiliares (resumen)")),
            Map.entry("Antecedentes personales no patológicos", List.of(
                    "APNP (no patológicos)", "Inmunizaciones")),
            Map.entry("Antecedentes gineco-obstétricos", List.of(
                    "Gineco-obstétricos (AGO)")),
            // La pestana "Patologicos (resumen)" la inserta examen-shell.html antes de las APP
            Map.entry("Antecedentes personales patológicos", List.of(
                    "APP: personales patológicos", "APP: oftalmológico", "APP: renal",
                    "APP: cardiovascular", "APP: sistema nervioso", "APP: digestivo",
                    "APP: músculo-esquelético", "APP: endocrino", "APP: toxicológico", "APP: otros")),
            Map.entry("Padecimiento actual", List.of(
                    "Padecimiento actual")),
            Map.entry("Interrogatorio por aparatos y sistemas", List.of(
                    "Interrogatorio por aparatos")),
            Map.entry("Exploración física", List.of(
                    "Exploración física", "Cráneo", "Agudeza visual", "Nariz", "Columna vertebral",
                    "Boca", "Oídos", "Cuello", "Tórax", "Columna (movilidad)", "Abdomen", "Genitales",
                    "Urinario", "Extremidades", "Piel", "Dientes")),
            // FT-SO-05 (9-nov-2026): grupo propio, en todos los tipos de examen (no va en VisibilidadTipo)
            Map.entry("Cuestionario osteomuscular (FT-SO-05)", List.of(Osteomuscular.SECCION)),
            // 27-nov-2026: FT-SO-08/10/01/14; solo en el periodico (VisibilidadTipo)
            Map.entry(PruebasAdicionales.SECCION, List.of(PruebasAdicionales.SECCION)),
            Map.entry("Estudios realizados y resultados", List.of(
                    "Estudios realizados")),
            Map.entry("Diagnóstico", List.of(
                    "Diagnóstico")),
            Map.entry("Plan o terapéutica empleada", List.of(
                    "Plan terapéutico")),
            Map.entry("Resultado del examen", List.of(
                    "Resultado del examen")));

    private final ExamenClient client;
    private final MedTagRepository tags;
    private final ExamenHistoricoRepository historico;
    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(ExamenService.class);

    /**
     * Cache corta de la lectura del WS por NSS. El acordeon carga cada seccion con una peticion
     * y cada una leia el examen COMPLETO del WS otra vez ("Abrir todo" = 46 llamadas a ORDS
     * para el mismo dato). Con 20 s basta para que una carga de pantalla sea una sola llamada;
     * guardar invalida la entrada del NSS.
     */
    private static final long CACHE_MS = 20_000;
    private final java.util.concurrent.ConcurrentHashMap<String, Object[]> cacheLectura = new java.util.concurrent.ConcurrentHashMap<>();

    @SuppressWarnings("unchecked")
    private Map<String, String> datosExamen(String nss) {
        long ahora = System.currentTimeMillis();
        Object[] hit = cacheLectura.get(nss);
        if (hit != null && ahora - (long) hit[0] < CACHE_MS) {
            return (Map<String, String>) hit[1];
        }
        Map<String, String> data = client.getExamenData(nss);
        cacheLectura.put(nss, new Object[]{ahora, data});
        return data;
    }

    private void invalidar(String nss) {
        cacheLectura.remove(nss);
    }

    public ExamenService(ExamenClient client, MedTagRepository tags, ExamenHistoricoRepository historico) {
        this.client = client;
        this.tags = tags;
        this.historico = historico;
    }

    /** Nombres de las secciones (orden de navegacion). */
    public List<String> secciones() {
        return new ArrayList<>(CATALOGO.keySet());
    }

    /** Secciones agrupadas por categoria, para no mostrar ~46 botones en una sola fila. */
    public List<Grupo> grupos() {
        List<Grupo> out = new ArrayList<>();
        for (Map.Entry<String, List<String>> entry : GRUPOS) {
            List<String> presentes = entry.getValue().stream().filter(CATALOGO::containsKey).toList();
            if (!presentes.isEmpty()) {
                out.add(new Grupo(entry.getKey(), presentes));
            }
        }
        return out;
    }

    /** Todas las claves de escritura "SECCION.CAMPO" (y sus _OBS) del catalogo, para reconciliar al guardar. */
    public static Set<String> clavesEscritura() {
        Set<String> out = new java.util.HashSet<>();
        for (Seccion sec : CATALOGO.values()) {
            for (Campo c : sec.campos()) {
                if (c.tag() != null) {
                    continue;   // va a SERV_MED_TAG; su columna de respaldo ya esta como OCULTO
                }
                out.add(sec.dataKey() + "." + c.field());
                if (c.hasObs()) {
                    out.add(sec.dataKey() + "." + c.field() + "_OBS");
                }
            }
        }
        return out;
    }

    public boolean existeSeccion(String seccion) {
        return CATALOGO.containsKey(seccion);
    }

    /** Items de una seccion, pre-cargados con los datos del examen del NSS. */
    public List<ExamItem> itemsDeSeccion(String seccion, String nss) {
        Seccion sec = CATALOGO.get(seccion);
        if (sec == null) {
            throw new IllegalArgumentException("Sección desconocida: " + seccion);
        }
        Map<String, String> data = new java.util.LinkedHashMap<>(datosExamen(normalizeNss(nss)));
        if ("SERV_ANTECEDENTESLAB".equals(sec.dataKey())) {
            completarDesdeTags(data, normalizeNss(nss));
        }
        if (sec.campos().stream().anyMatch(c -> c.tag() != null || c.obsTag() != null)) {
            cargarCamposTag(data, normalizeNss(nss));
        }
        return itemsDesde(sec, data);
    }

    /** TYPEs de SERV_MED_TAG que el catalogo permite leer/escribir (lista cerrada). */
    private static Set<String> tiposTag() {
        Set<String> out = new java.util.LinkedHashSet<>();
        for (Seccion sec : CATALOGO.values()) {
            for (Campo c : sec.campos()) {
                if (c.tag() != null) {
                    out.add(c.tag());
                }
                if (c.obsTag() != null) {
                    out.add(c.obsTag());
                }
            }
        }
        // no es campo del catalogo (lo escribe guardar() a partir del dictamen), pero se lee como los demas
        out.add(TAG_DICTAMEN_PENDIENTE);
        return out;
    }

    /** Ultimo valor de cada tag del catalogo, o mapa vacio si no se pudo leer. */
    private Map<String, String> leerTags(String nss) {
        Map<String, String> out = new LinkedHashMap<>();
        Set<String> tipos = tiposTag();
        try {
            // una lectura por prefijo de 2 letras (OD/OI de Oidos, LE de lentes) y se filtra a la lista
            Set<String> prefijos = new java.util.TreeSet<>();
            tipos.forEach(t -> prefijos.add(t.substring(0, Math.min(2, t.length()))));
            for (String prefijo : prefijos) {
                tags.latestByNssAndTypePrefix(nss, prefijo).forEach((k, v) -> {
                    if (tipos.contains(k)) {
                        out.put(k, v);
                    }
                });
            }
        } catch (RuntimeException ex) {
            log.warn("[examen] no se pudieron leer los tags de {}: {}", nss, ex.getMessage());
        }
        return out;
    }

    /** Pone en data las claves "TAG.<TYPE>" con el ultimo valor de SERV_MED_TAG. */
    private void cargarCamposTag(Map<String, String> data, String nss) {
        leerTags(nss).forEach((k, v) -> data.put(PREFIJO_TAG + k, v));
    }

    /**
     * Antecedentes laborales (resumen): la tabla del WS solo trae el stub que el PHP mandaba
     * hardcodeado (pension="true", edad 20, 3 trabajos; confirmado 12-sep-2026: 3,209 de
     * 3,212 filas) o nada. Lo capturado de verdad vive en SERV_MED_TAG (el PHP lo guardaba en
     * "tags"). Si el WS viene vacio o con el stub, se precarga desde SERV_MED_TAG; lo que el
     * usuario guarde desde aqui va al WS como siempre.
     */
    private void completarDesdeTags(Map<String, String> data, String nss) {
        Map<String, String> t;
        try {
            t = tags.latestByNssAndTypeSuffix(nss, "");
        } catch (RuntimeException ex) {
            return;
        }
        completar(data, "SERV_ANTECEDENTESLAB.edad_inicio_laborar", t.get("edad_inicio_laborar"), "20");
        completar(data, "SERV_ANTECEDENTESLAB.cantidad_trabajos", t.get("cantidad_trabajos"), "3");
        completar(data, "SERV_ANTECEDENTESLAB.pension", t.get("pension"), "true");
    }

    private static void completar(Map<String, String> data, String clave, String deTags, String valorStub) {
        String ws = data.get(clave);
        boolean vacioOStub = mostrable(ws).isBlank() || valorStub.equalsIgnoreCase(mostrable(ws).trim());
        if (vacioOStub && deTags != null && !deTags.isBlank()) {
            data.put(clave, deTags.trim());
        }
    }

    /** Una seccion ya resuelta, para la vista de impresion. */
    public record SeccionImpresa(String nombre, List<ExamItem> items) {
    }

    public record GrupoImpreso(String nombre, List<SeccionImpresa> secciones) {
    }

    /** {@code fecha}: FECHA del examen tal como la devuelve el WS (puede venir vacia). */
    public record ExpedienteImpreso(String fecha, List<GrupoImpreso> grupos) {
    }

    /**
     * Examen completo (todos los grupos y secciones) con UNA sola llamada al WS - lo que el
     * PHP hacia en pdf/pdfGenerator.php ("Imprimir expediente"). itemsDeSeccion() llama al WS
     * por seccion porque el acordeon carga una a la vez; aqui serian 22 llamadas por nada.
     */
    public ExpedienteImpreso expedienteCompleto(String nss) {
        Map<String, String> data = new LinkedHashMap<>(client.getExamenData(normalizeNss(nss)));
        cargarCamposTag(data, normalizeNss(nss));
        List<GrupoImpreso> grupos = new ArrayList<>();
        for (Grupo g : grupos()) {
            List<SeccionImpresa> secciones = new ArrayList<>();
            for (String nombre : g.secciones()) {
                List<ExamItem> items = new ArrayList<>();
                for (ExamItem it : itemsDesde(CATALOGO.get(nombre), data)) {
                    if ("OCULTO".equals(it.type())) {
                        continue;   // columnas que el PHP nunca lleno: en papel solo serian renglones vacios
                    }
                    items.add(new ExamItem(it.type(), it.label(), it.fieldName(), legible(it.value()),
                            it.obsName(), legible(it.obsValue())));
                }
                secciones.add(new SeccionImpresa(nombre, items));
            }
            grupos.add(new GrupoImpreso(g.nombre(), secciones));
        }
        String fecha = data.getOrDefault("FECHA", "");
        return new ExpedienteImpreso("0".equals(fecha) ? "" : fecha, grupos);
    }

    /**
     * Para impresion: el proc del WS usa COALESCE con textos de relleno ("sin observación",
     * "sin datos", "0") y booleanos como "true"/"false"; en papel eso se lee como dato.
     */
    private static String legible(String v) {
        if (v == null) {
            return null;
        }
        String t = v.trim();
        String u = t.toLowerCase();
        if (u.isEmpty() || u.startsWith("sin obs") || u.equals("sin datos") || u.equals("null")
                || u.contains("no existe en base de datos")) {
            return "";
        }
        if (u.equals("true")) {
            return "Sí";
        }
        if (u.equals("false")) {
            return "No";
        }
        return t;
    }

    /**
     * C-075 (11-nov-2026): items de una seccion armados desde un mapa ya aplanado (la foto del historico: datos
     * del WS + TAG.*), con las mismas reglas de lectura que la pantalla. Lista vacia si la seccion no existe.
     */
    public static List<ExamItem> itemsDesdeDatos(String seccion, Map<String, String> data) {
        Seccion sec = CATALOGO.get(seccion);
        return sec == null || data == null ? List.of() : itemsDesde(sec, data);
    }

    private static List<ExamItem> itemsDesde(Seccion sec, Map<String, String> data) {
        List<ExamItem> items = new ArrayList<>();
        for (Campo campo : sec.campos()) {
            if (campo.tag() != null) {
                // tag primero; si esta vacio, lo que hubiera en la columna del WS (asi no se pierde
                // y al guardar pasa al tag)
                String deTag = mostrable(data.get(PREFIJO_TAG + campo.tag()));
                String valor = deTag.isBlank()
                        ? mostrable(ExamenClaves.leer(data, sec.dataKey() + "." + campo.field())) : deTag;
                items.add(new ExamItem(campo.type(), campo.label(), PREFIJO_TAG + campo.tag(),
                        "DATE".equals(campo.type()) ? fechaParaControl(valor) : valor, null, null));
                continue;
            }
            String base = sec.dataKey() + "." + campo.field();
            String obsName = campo.hasObs() ? base + "_OBS" : null;
            // ExamenClaves.leer(): el WS de lectura devuelve varias claves con nombre distinto
            // al de escritura (espacios, typos) - ver esa clase.
            String obsValue = campo.hasObs() ? mostrable(ExamenClaves.leer(data, base + "_OBS")) : null;
            if (campo.obsTag() != null) {
                obsName = PREFIJO_TAG + campo.obsTag();
                obsValue = mostrable(data.get(obsName));
            }
            String value = "RESULTADO".equals(campo.type())
                    ? dictamenDesdeFlags(data, sec.dataKey())
                    : mostrable(ExamenClaves.leer(data, base));
            if ("DATE".equals(campo.type())) {
                value = fechaParaControl(value);
            }
            items.add(new ExamItem(campo.type(), campo.label(), base, value, obsName, obsValue));
        }
        return items;
    }

    /**
     * C-072 (10-nov-2026, Word SM punto 10): el control de fecha solo acepta aaaa-mm-dd; si el WS devuelve
     * dd/mm/aaaa (o con hora) la fecha se veia en blanco aunque estuviera guardada (Fecha COVID del periodico).
     * Lo que no se reconoce se deja igual.
     */
    static String fechaParaControl(String v) {
        String f = v == null ? "" : v.trim();
        java.util.regex.Matcher iso = java.util.regex.Pattern.compile("^(\\d{4})-(\\d{2})-(\\d{2})").matcher(f);
        if (iso.find()) {
            return iso.group(1) + "-" + iso.group(2) + "-" + iso.group(3);
        }
        java.util.regex.Matcher dmy = java.util.regex.Pattern.compile("^(\\d{1,2})[/-](\\d{1,2})[/-](\\d{4})").matcher(f);
        if (dmy.find()) {
            return dmy.group(3) + "-" + String.format("%02d", Integer.parseInt(dmy.group(2)))
                    + "-" + String.format("%02d", Integer.parseInt(dmy.group(1)));
        }
        return f;
    }

    /**
     * El WS no devuelve DICTAMEN: devuelve 4 banderas (APTO, NO_APTO, APTO_CONDICIONADO,
     * APTO_RESTRINGIDO) con "1" en la elegida - las mismas que BiowsExamenClient.guardar()
     * escribe a partir del select. Sin esto el select volvia a "Seleccionar" tras guardar.
     */
    private static String dictamenDesdeFlags(Map<String, String> data, String seccion) {
        if ("1".equals(data.get(seccion + ".APTO"))) {
            return "apto";
        }
        if ("1".equals(data.get(seccion + ".NO_APTO"))) {
            return "no_apto";
        }
        if ("1".equals(data.get(seccion + ".APTO_CONDICIONADO"))) {
            return "apto_condicionado";
        }
        if ("1".equals(data.get(seccion + ".APTO_RESTRINGIDO"))) {
            return "apto_restringido";
        }
        // sin bandera: el quinto dictamen vive en su tag (solo llega si data trae los tags, ver cargarCamposTag)
        if ("1".equals(mostrable(data.get(PREFIJO_TAG + TAG_DICTAMEN_PENDIENTE)).trim())) {
            return PENDIENTE_ESTUDIOS;
        }
        return "";
    }

    /**
     * El PL/SQL devuelve textos de relleno en lugar de null ("sin observaciones", "sin obs",
     * "sin datos", "sin firma"); en el formulario se muestran vacios para que el usuario no
     * los guarde como si fueran captura. "0" se conserva (en Si/No significa No).
     */
    private static String mostrable(String v) {
        if (v == null) {
            return "";
        }
        String t = v.trim().toLowerCase(Locale.ROOT);
        if (t.equals("sin datos") || t.equals("sin firma") || t.startsWith("sin obs")) {
            return "";
        }
        return v;
    }

    /**
     * Firma del paciente ya guardada (SERV_MED_RESULTADO_EXAMEN.FIRMA_DIGITAL) como data URL
     * PNG, o null si no hay o el WS trae su relleno ("sin firma"). Para mostrarla en el shell.
     */
    public String firmaGuardada(String nss) {
        try {
            String f = datosExamen(normalizeNss(nss)).get("SERV_MED_RESULTADO_EXAMEN.FIRMA_DIGITAL");
            return f != null && f.startsWith("data:image") ? f : null;
        } catch (RuntimeException ex) {
            return null;
        }
    }

    /** Guarda el examen (CAMBIO). campos = name->value de las secciones cargadas. */
    public String guardar(String nss, Map<String, String> campos, String firma) {
        return guardar(nss, campos, firma, ExamenHistoricoRepository.ORIGEN_GENERAL);
    }

    /**
     * Guarda y, si el guardado trae dictamen (el examen "cierra"), deja la foto completa en
     * SERV_MED_EXAMEN_HISTORICO con el origen indicado. Los guardados parciales por seccion
     * del modulo general no generan fila: solo los que incluyen Resultado del examen.
     */
    public String guardar(String nss, Map<String, String> campos, String firma, String origen) {
        String limpio = normalizeNss(nss);
        invalidar(limpio);
        // Las claves "TAG.<TYPE>" van a SERV_MED_TAG, no al WS: se separan antes de mandarlo
        Map<String, String> c = new LinkedHashMap<>();
        Map<String, String> nuevosTags = new LinkedHashMap<>();
        Set<String> tipos = tiposTag();
        if (campos != null) {
            campos.forEach((k, v) -> {
                if (k.startsWith(PREFIJO_TAG)) {
                    String tipo = k.substring(PREFIJO_TAG.length());
                    if (tipos.contains(tipo)) {
                        // el maxlength de la pantalla se puede saltar; el impreso tiene espacio fijo
                        if (TAG_ESPECIFICACION_DX.equals(tipo) && v != null && v.trim().length() > MAX_ESPECIFICACION_DX) {
                            v = v.trim().substring(0, MAX_ESPECIFICACION_DX);
                        }
                        // el contador de la pantalla se puede saltar: el tope de 100 palabras se respeta aqui tambien
                        if (TAG_NOTA_EXPLORACION.equals(tipo) && v != null) {
                            String[] palabras = v.trim().split("\\s+");
                            if (palabras.length > MAX_PALABRAS_NOTA_EXPLORACION) {
                                v = String.join(" ", java.util.Arrays.copyOf(palabras, MAX_PALABRAS_NOTA_EXPLORACION));
                            }
                        }
                        nuevosTags.put(tipo, v);
                    }
                } else {
                    c.put(k, v);
                }
            });
        }
        // 15-dic-2026 (SM): carta marcada Si = fecha de cumplimiento obligatoria (la pantalla tambien la exige, pero se
        // puede saltar). Con No o sin marcar la fecha se borra: una fecha suelta haria aparecer un seguimiento fantasma.
        if (nuevosTags.containsKey(TAG_CARTA_COMPROMISO)) {
            String flag = nuevosTags.get(TAG_CARTA_COMPROMISO);
            String error = errorCartaFecha(flag, nuevosTags.get(TAG_CARTA_FECHA));
            if (error != null) {
                throw new IllegalArgumentException(error);
            }
            if (flag == null || !"SI".equalsIgnoreCase(flag.trim())) {
                nuevosTags.put(TAG_CARTA_FECHA, "");
            } else {
                nuevosTags.put(TAG_CARTA_FECHA, nuevosTags.get(TAG_CARTA_FECHA).trim());
            }
        }
        // Quinto dictamen «Pendiente estudios» (25-nov-2026, SM, solo EMNI): el WS solo tiene las 4 banderas, que
        // viajan vacias (BiowsExamenClient); el dictamen queda en su tag. Cualquier otro dictamen lo apaga.
        String dictamenForm = c.get("SERV_MED_RESULTADO_EXAMEN.DICTAMEN");
        if (dictamenForm != null && !dictamenForm.isBlank()) {
            nuevosTags.put(TAG_DICTAMEN_PENDIENTE, PENDIENTE_ESTUDIOS.equals(dictamenForm.trim()) ? "1" : "");
            // 30-dic-2026: el modulo Examen medico exige todo, asi que su impreso va completo: apaga la marca del
            // No apto de una hoja que pudo dejar el EMNI (ExamenInicialService.TAG_NOAPTO_CORTO; el EMNI la pone aparte)
            if (!ExamenHistoricoRepository.ORIGEN_INICIAL.equals(origen)) {
                nuevosTags.put(com.onest.app.catalog.exameninicial.service.ExamenInicialService.TAG_NOAPTO_CORTO, "");
            }
        }
        // 15-dic-2026 (SM): con dictamen (cierre del examen) el Osteomuscular tiene que estar completo
        String dictamenCierre = c.get("SERV_MED_RESULTADO_EXAMEN.DICTAMEN");
        // 30-dic-2026 (SM, resp. 1 Si): el No apto del examen inicial (EMNI) omite las secciones de captura, Osteomuscular
        // incluido. Solo el inicial: el modulo general sigue exigiendolo.
        boolean noAptoInicial = ExamenHistoricoRepository.ORIGEN_INICIAL.equals(origen)
                && dictamenCierre != null && NO_APTO.equals(dictamenCierre.trim());
        if (dictamenCierre != null && !dictamenCierre.isBlank() && !noAptoInicial) {
            String errorOsteo = errorOsteoIncompleto(limpio, nuevosTags.get(Osteomuscular.TAG));
            if (errorOsteo != null) {
                throw new IllegalArgumentException(errorOsteo);
            }
        }
        Map<String, String> tagsTrabajos = separarTrabajos(c);
        // E-032 (11-nov): migraña con Ñ -> el WS la lee sin Ñ; la conversion vive en BiowsExamenClient.writeKey
        String r = client.guardar(limpio, c, firma);
        guardarTags(limpio, nuevosTags);
        guardarTags(limpio, tagsTrabajos, GRUPO_TRABAJOS);
        invalidar(limpio);
        String dictamen = c.getOrDefault("SERV_MED_RESULTADO_EXAMEN.DICTAMEN", "");
        if (dictamen != null && !dictamen.isBlank()) {
            registrarHistorico(limpio, origen, dictamen.trim());
        }
        return r;
    }

    /**
     * 15-dic-2026: el modulo «Cartas compromiso» corrige la Fecha de cumplimiento de la carta del ULTIMO examen: se
     * escribe tambien el tag para que el examen y el impreso muestren la misma fecha (un solo dato, decision del usuario).
     */
    public void actualizarFechaCarta(String nss, LocalDate fecha) {
        String limpio = normalizeNss(nss);
        Map<String, String> t = new LinkedHashMap<>();
        t.put(TAG_CARTA_FECHA, fecha.toString());
        guardarTags(limpio, t);
        invalidar(limpio);
    }

    /**
     * Escribe solo los tags cuyo valor cambio respecto al vigente: abrir y guardar sin tocar
     * Oidos no reescribe ~3,000 historicos ni crea filas vacias. Va despues del WS: si el WS
     * falla, no queda medio examen en tags.
     */
    private void guardarTags(String nss, Map<String, String> nuevos) {
        guardarTags(nss, nuevos, GRUPO_TAG_FISICO);
    }

    private void guardarTags(String nss, Map<String, String> nuevos, String grupo) {
        if (nuevos.isEmpty()) {
            return;
        }
        Map<String, String> vigentes = leerTags(nss);
        String usuario = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication() == null
                ? "SISTEMA" : org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication().getName();
        nuevos.forEach((tipo, valor) -> {
            String nuevo = valor == null ? "" : valor.trim();
            String actual = mostrable(vigentes.get(tipo)).trim();
            if (!nuevo.equals(actual)) {
                tags.upsert(nss, tipo, nuevo, grupo, usuario);
            }
        });
    }

    /**
     * Foto del examen tal como quedo en el WS (lectura fresca, aplanada) + tipo de examen del
     * tag del legacy. Nunca lanza: el guardado ya ocurrio y un fallo aqui no debe reportarse
     * como error del examen.
     */
    private void registrarHistorico(String nss, String origen, String dictamen) {
        try {
            Map<String, String> data = client.getExamenData(nss);
            String tipo = null;
            try {
                tipo = tags.latestByNssAndTypePrefix(nss, "tipoExamenInputO").get("tipoExamenInputO");
            } catch (RuntimeException ex) {
                // sin tag: queda NULL
            }
            if (tipo != null && (tipo.isBlank() || "0".equals(tipo.trim()))) {
                tipo = null;
            }
            // 16-oct-2026: la foto lleva tambien los tags del catalogo (lentes, pension, bloques de
            // los formatos EMLE...). El tag se reescribe al cambiar, asi que el historico es el unico
            // lugar donde queda el valor de cada examen cerrado.
            Map<String, String> foto = new LinkedHashMap<>(data);
            leerTags(nss).forEach((k, v) -> foto.put(PREFIJO_TAG + k, v));
            foto.put(PREFIJO_TAG + "tipoExamenInputO", tipo == null ? "" : tipo);
            String json = new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(foto);
            String usuario = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication() == null
                    ? "SISTEMA" : org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication().getName();
            historico.registrar(nss, origen, tipo, dictamen, usuario, json);
        } catch (Exception ex) {
            log.warn("[examen] no se pudo registrar el historico de {} ({}): {}", nss, origen, ex.getMessage());
        }
    }

    /** Tipo de examen guardado (tipoExamenInputO: "1".."8"), o vacio. Para nombrar el dictamen pendiente en pantalla. */
    public String tipoExamenGuardado(String nss) {
        try {
            String t = tags.latestByNssAndTypePrefix(normalizeNss(nss), "tipoExamenInputO").get("tipoExamenInputO");
            return t == null ? "" : t.trim();
        } catch (RuntimeException ex) {
            return "";
        }
    }

    /** Dictamen vigente en el WS (apto/no_apto/...), o vacio si no hay. Para el candado del examen inicial. */
    public String dictamenVigente(String nss) {
        try {
            return dictamenDesdeFlags(datosExamen(normalizeNss(nss)), "SERV_MED_RESULTADO_EXAMEN");
        } catch (RuntimeException ex) {
            return "";
        }
    }

    /** Todas las secciones de una vez (para "Abrir todo": 1 peticion HTTP y 1 lectura del WS). */
    public Map<String, List<ExamItem>> itemsDeTodas(String nss) {
        Map<String, String> data = new java.util.LinkedHashMap<>(datosExamen(normalizeNss(nss)));
        completarDesdeTags(data, normalizeNss(nss));
        cargarCamposTag(data, normalizeNss(nss));
        Map<String, List<ExamItem>> out = new LinkedHashMap<>();
        for (Map.Entry<String, Seccion> e : CATALOGO.entrySet()) {
            out.put(e.getKey(), itemsDesde(e.getValue(), data));
        }
        return out;
    }

    private static final DateTimeFormatter FECHA_REPORTE = DateTimeFormatter.ofPattern("dd/MM/yy");

    /**
     * Reporte administrativo de dictamenes por rango de fechas (todas las NSS), para
     * el dashboard. fechaInicial/fechaFinal llegan en formato ISO (yyyy-MM-dd) y se
     * reformatean a "dd/MM/yy". SIN datos retroactivos (ver ExamenClient.reportePorFecha).
     */
    public List<ExamenReporteDto> reportePorFecha(String fechaInicial, String fechaFinal) {
        LocalDate desde = parseFechaIso(fechaInicial, "inicial");
        LocalDate hasta = parseFechaIso(fechaFinal, "final");
        if (desde.isAfter(hasta)) {
            throw new IllegalArgumentException("La fecha inicial no puede ser posterior a la fecha final");
        }
        return client.reportePorFecha(desde.format(FECHA_REPORTE), hasta.format(FECHA_REPORTE));
    }

    private static LocalDate parseFechaIso(String valor, String etiqueta) {
        if (valor == null || valor.isBlank()) {
            throw new IllegalArgumentException("La fecha " + etiqueta + " es obligatoria");
        }
        try {
            return LocalDate.parse(valor.trim());
        } catch (DateTimeParseException ex) {
            throw new IllegalArgumentException("La fecha " + etiqueta + " no es valida", ex);
        }
    }

    private String normalizeNss(String nss) {
        if (nss == null || nss.isBlank()) {
            throw new IllegalArgumentException("El NSS es obligatorio");
        }
        return nss.trim();
    }
}
