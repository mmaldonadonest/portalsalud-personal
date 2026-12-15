package com.onest.app.importer.nss;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Convierte un renglon del Excel en un registro listo para insertar, o en la lista de motivos
 * por los que no puede entrar. Un renglon con cualquier error NO entra: se reporta al predio con
 * su numero de renglon para que lo corrija y vuelva a mandar el archivo.
 */
public final class ValidadorNss {

    /** Un renglon que paso: columna destino -> valor ya tipado (String, LocalDate, BigDecimal, Integer). */
    public record Registro(int fila, Map<String, Object> valores) {
        public String texto(String columna) {
            Object v = valores.get(columna);
            return v == null ? null : v.toString();
        }

        public LocalDate fecha(String columna) {
            return (LocalDate) valores.get(columna);
        }
    }

    /** Un motivo de rechazo, en terminos del Excel (renglon, encabezado, lo que traia). */
    public record Error(int fila, String encabezado, String valor, String motivo) {
    }

    /** Inicio del motivo cuando un valor entra traducido por una equivalencia aprobada (la pantalla lo pinta en verde). */
    public static final String ENTRO_COMO = "Entró como ";

    /**
     * Resultado de un renglon: o registro, o errores. Un renglon valido puede traer avisos: entra a
     * la base, pero el predio lo ve en su reporte para revisarlo (hoy: costo negativo de accidentes).
     */
    public record Resultado(Registro registro, List<Error> errores, List<Error> avisos) {
        public boolean valido() {
            return errores.isEmpty();
        }
    }

    /** Mismo orden que el catalogo MES de CatalogosNss: el indice + 1 es el numero de mes. */
    static final List<String> MESES = List.of("ENERO", "FEBRERO", "MARZO", "ABRIL", "MAYO", "JUNIO", "JULIO",
            "AGOSTO", "SEPTIEMBRE", "OCTUBRE", "NOVIEMBRE", "DICIEMBRE");

    static final String AVISO_NEGATIVO = "negativo: entra tal cual; revisar (en el Excel viejo suele ser "
            + "una formula sin fechas, -3 dias x pago 60%)";

    /**
     * Valor de error de Excel (formula que fallo). POI entrega la celda de error como «ERROR:#VALUE!»; si la pegaron
     * como valor llega como texto «#VALUE!»: se aceptan las dos formas.
     */
    static final java.util.regex.Pattern ERROR_EXCEL = java.util.regex.Pattern.compile(
            "(?i)(ERROR:)?\\s*#(VALUE!|N/A|REF!|DIV/0!|NAME\\?|NUM!|NULL!|SPILL!|CALC!|GETTING_DATA|FIELD!|BLOCKED!|UNKNOWN!)");

    /** Atencion sin persona (LayoutNss.aceptaNssCeros). */
    public static final String NSS_CEROS = "00000000000";

    /**
     * RAMO de incapacidades: obligatorio en IMSS, opcional en INTERNA (ver validar()). El 14-oct-2026 tambien AREA
     * era opcional en internas; desde el 30-nov-2026 (formato de SM 2026) el AREA es obligatoria en las dos.
     */
    private boolean opcionalSiInterna(CampoNss c) {
        return layout == LayoutNss.INCAPACIDADES && "RAMO".equals(c.columna());
    }

    /**
     * Atenciones sin persona (NSS en ceros): el formato 2026 de SM deja EDAD, GENERO y CUENTA en #N/A
     * (no hay a quien medirle edad/sexo ni a que cuenta cargarla). Para esos renglones esos tres campos no
     * son obligatorios; para una persona real (NSS valido) siguen siendolo.
     */
    private boolean opcionalSiSinPersona(CampoNss c, boolean nssCeros) {
        return layout == LayoutNss.ATENCIONES && nssCeros
                && ("RANGO_EDAD".equals(c.columna()) || "GENERO".equals(c.columna())
                        || "CUENTA".equals(c.columna()) || "NOMBRE".equals(c.columna()));
    }

    /**
     * Folio de incapacidad INTERNA (30-nov-2026, decision del usuario): PREFIJO-CONSECUTIVO-AÑO, ej. AIF-01-2026. El
     * prefijo (abreviatura del predio, puede llevar digitos: M1, TP3) NO se compara contra el predio; el anio si debe
     * ser el de inicio. El consecutivo sigue de un anio a otro: no se revisa.
     */
    static final java.util.regex.Pattern FOLIO_INTERNO = java.util.regex.Pattern.compile("([A-Z0-9]+)-(\\d+)-(\\d{4})");

    /** Costo por ramo: en que columna de COSTOS debe venir el costo de cada ramo (o de una interna). */
    private static final Map<String, String> COSTO_DEL_RAMO = Map.of("EG", "COSTO_ENF_GRAL", "MAT", "COSTO_MATERNIDAD",
            "RT1", "COSTO_LABORAL", "RT2", "COSTO_TRAYECTO", "INTERNA", "COSTO_INTERNA");
    private static final Map<String, String> NOMBRE_COSTO = Map.of("COSTO_ENF_GRAL", "ENF GRAL",
            "COSTO_MATERNIDAD", "MATERNIDAD", "COSTO_LABORAL", "LABORAL", "COSTO_TRAYECTO", "TRAYECTO",
            "COSTO_INTERNA", "INTERNA");

    /**
     * Clave para comparar folios (no se guarda asi): mayusculas y sin espacios; en las internas, el consecutivo sin
     * ceros a la izquierda, para que AIF-1-2026 y AIF-01-2026 cuenten como el mismo folio.
     */
    static String claveFolio(String folio) {
        if (folio == null) {
            return null;
        }
        String f = folio.replaceAll("\\s", "").toUpperCase(java.util.Locale.ROOT);
        java.util.regex.Matcher m = FOLIO_INTERNO.matcher(f);
        return m.matches() ? m.group(1) + "-" + Long.parseLong(m.group(2)) + "-" + m.group(3) : f;
    }

    /** Hoy en Mexico: el servidor de produccion esta en UTC (zona-horaria-prod-utc). */
    private static LocalDate hoy() {
        return LocalDate.now(java.time.ZoneId.of("America/Mexico_City"));
    }

    // STRICT: sin esto "31/02/2026" se "ajustaba" en silencio a 28/02 (visto en la prueba del 10-oct)
    private static final List<DateTimeFormatter> FORMATOS_FECHA = List.of(
            DateTimeFormatter.ISO_LOCAL_DATE,                 // lo que entrega LectorXlsx
            DateTimeFormatter.ofPattern("d/M/uuuu").withResolverStyle(java.time.format.ResolverStyle.STRICT),
            DateTimeFormatter.ofPattern("d-M-uuuu").withResolverStyle(java.time.format.ResolverStyle.STRICT),
            DateTimeFormatter.ofPattern("d/M/uu").withResolverStyle(java.time.format.ResolverStyle.STRICT));

    /**
     * MES DETECCION de maternidad (27-nov-2026): SM escribe el mes abreviado a su manera (MZO, MYO) o completo.
     * Clave = como viene (normalizado); valor = numero de mes.
     */
    private static final Map<String, Integer> MESES_ABREVIADOS = Map.ofEntries(
            Map.entry("ENE", 1), Map.entry("FEB", 2), Map.entry("MAR", 3), Map.entry("MZO", 3), Map.entry("ABR", 4),
            Map.entry("MAY", 5), Map.entry("MYO", 5), Map.entry("JUN", 6), Map.entry("JUL", 7), Map.entry("AGO", 8),
            Map.entry("SEP", 9), Map.entry("SEPT", 9), Map.entry("SET", 9), Map.entry("OCT", 10), Map.entry("NOV", 11),
            Map.entry("DIC", 12));

    private final LayoutNss layout;
    /** encabezado del layout -> indice de columna en el archivo */
    private final Map<CampoNss, Integer> indices;
    /**
     * Campo -> encabezado TAL COMO viene en el archivo (p.ej. «INICIA» cuando el layout lo llama «FECHA»). Se usa en
     * los mensajes de error para nombrar la columna como la ve el usuario en SU Excel (4-dic-2026).
     */
    private Map<CampoNss, String> encabezadoArchivo = Map.of();
    /** Anio del archivo (titulo «MATERNIDAD 2026» o nombre): completa el MES DETECCION, que viene sin anio. */
    private Integer anioDelArchivo;

    /** Nombre de la columna como la ve el usuario en SU archivo; si no se sabe, el del layout. */
    private String enc(CampoNss c) {
        String h = encabezadoArchivo.get(c);
        return h == null || h.isBlank() ? c.encabezado() : h;
    }

    /** Ver {@link #anioDelArchivo}; lo pone CargaNssService al reconocer el encabezado. */
    public void anioDelArchivo(Integer anio) {
        this.anioDelArchivo = anio;
    }

    private ValidadorNss(LayoutNss layout, Map<CampoNss, Integer> indices) {
        this.layout = layout;
        this.indices = indices;
    }

    /**
     * Reconoce el layout por el renglon de encabezados: gana el layout cuyos encabezados estan
     * TODOS en el archivo, y entre varios, el de mas columnas (el periodico es subconjunto del de
     * nuevo ingreso en casi todo, por eso hace falta el desempate).
     */
    public static Optional<ValidadorNss> paraEncabezados(List<String> encabezados) {
        return paraEncabezados(encabezados, List.of());
    }

    /**
     * Igual, con un encabezado de dos filas ya juntado ({@code encabezados}) y la fila de abajo sola
     * ({@code alternos}). El lector no ve las celdas combinadas: un titulo de grupo («INCAPACIDAD INTERNA», sobre sus
     * columnas de dias) se le pega tambien a las columnas siguientes sin grupo (DIAGNOSTICO, CAUSA) y quedaba
     * «INCAPACIDAD INTERNA DIAGNOSTICO». Una columna que no empata con el encabezado junto se busca con el de abajo
     * solo (30-nov-2026).
     */
    public static Optional<ValidadorNss> paraEncabezados(List<String> encabezados, List<String> alternos) {
        Map<String, Integer> posicion = new LinkedHashMap<>();
        Map<String, String> textoPorClave = new LinkedHashMap<>();   // clave -> encabezado original del archivo
        for (int i = 0; i < encabezados.size(); i++) {
            String h = encabezados.get(i);
            if (h != null && !h.isBlank()) {
                posicion.putIfAbsent(CatalogosNss.clave(h), i);
                textoPorClave.putIfAbsent(CatalogosNss.clave(h), h.trim());
            }
        }
        for (int i = 0; i < alternos.size(); i++) {
            String h = alternos.get(i);
            if (h != null && !h.isBlank()) {
                posicion.putIfAbsent(CatalogosNss.clave(h), i);
                textoPorClave.putIfAbsent(CatalogosNss.clave(h), h.trim());
            }
        }
        ValidadorNss mejor = null;
        for (LayoutNss l : LayoutNss.activos()) {
            Map<CampoNss, Integer> idx = new LinkedHashMap<>();
            Map<CampoNss, String> enc = new LinkedHashMap<>();
            boolean completo = true;
            for (CampoNss c : l.campos()) {
                String claveMatch = c.encabezadosAceptados().stream().map(CatalogosNss::clave)
                        .filter(posicion::containsKey).findFirst().orElse(null);
                Integer p = claveMatch == null ? null : posicion.get(claveMatch);
                if (p == null && c.puedeFaltar()) {
                    continue;   // columna nueva que una version anterior de la plantilla no trae: entra vacia
                }
                if (p == null) {
                    completo = false;
                    break;
                }
                idx.put(c, p);
                enc.put(c, textoPorClave.get(claveMatch));   // el nombre que de verdad trae el archivo
            }
            if (completo && (mejor == null || l.campos().size() > mejor.layout.campos().size())) {
                mejor = new ValidadorNss(l, idx);
                mejor.encabezadoArchivo = Map.copyOf(enc);
            }
        }
        return Optional.ofNullable(mejor);
    }

    /**
     * Encabezados del archivo que no son de este layout: se ignoran al leer. Se avisan para que
     * nadie crea que una columna agregada al Excel se guardo.
     */
    public List<String> ignoradas(List<String> encabezados) {
        List<String> res = new ArrayList<>();
        for (int i = 0; i < encabezados.size(); i++) {
            String h = encabezados.get(i);
            if (h != null && !h.isBlank() && !indices.containsValue(i)) {
                res.add(h.trim());
            }
        }
        return res;
    }

    /** Encabezados que faltan para cada layout: sirve para decirle al usuario por que no se reconocio. */
    public static String faltantes(List<String> encabezados) {
        List<String> claves = encabezados.stream().map(h -> h == null ? "" : CatalogosNss.clave(h)).toList();
        StringBuilder sb = new StringBuilder();
        for (LayoutNss l : LayoutNss.activos()) {
            List<String> faltan = l.campos().stream()
                    .filter(c -> !c.puedeFaltar())
                    .filter(c -> c.encabezadosAceptados().stream().noneMatch(e -> claves.contains(CatalogosNss.clave(e))))
                    .map(CampoNss::encabezado).toList();
            sb.append("\n    ").append(l.hoja()).append(": faltan ").append(faltan);
        }
        return sb.toString();
    }

    /** Columnas obligatorias de un layout que el archivo no trae (para el rechazo cuando se eligio ese tipo). */
    public static List<String> faltantes(List<String> encabezados, LayoutNss l) {
        List<String> claves = encabezados.stream().map(h -> h == null ? "" : CatalogosNss.clave(h)).toList();
        return l.campos().stream()
                .filter(c -> !c.puedeFaltar())
                .filter(c -> c.encabezadosAceptados().stream().noneMatch(e -> claves.contains(CatalogosNss.clave(e))))
                .map(CampoNss::encabezado).toList();
    }

    public LayoutNss layout() {
        return layout;
    }

    /** Columna del archivo donde viene la columna destino (NSS, PREDIO, FECHA...); -1 si no la trae. */
    public int indice(String columna) {
        return indices.entrySet().stream().filter(e -> columna.equals(e.getKey().columna()))
                .map(Map.Entry::getValue).findFirst().orElse(-1);
    }

    /**
     * ¿El valor seria valido en esa columna? Para detectar columnas cruzadas. TEXTO y MARCA no cuentan:
     * aceptan casi cualquier cosa y darian falsos cruces.
     */
    public boolean valeComo(String encabezado, String v) {
        return indices.keySet().stream().filter(c -> c.encabezado().equals(encabezado))
                .filter(c -> c.tipo() != CampoNss.Tipo.TEXTO && c.tipo() != CampoNss.Tipo.MARCA)
                .anyMatch(c -> {
                    try {
                        return convertir(c, v.trim()) != null;
                    } catch (IllegalArgumentException ex) {
                        return false;
                    }
                });
    }

    public Resultado validar(LectorXlsx.Fila fila) {
        Map<String, Object> valores = new LinkedHashMap<>();
        List<Error> errores = new ArrayList<>();
        List<Error> avisos = new ArrayList<>();
        List<String> marcadas = new ArrayList<>();   // campos MARCA en 1, en el orden del layout
        // Obligatorios vacios que dependen del RUBRO (se lee despues en el renglon): se deciden al final
        List<CampoNss> pendientesInterna = new ArrayList<>();
        // 3-dic-2026: atencion «sin persona» (NSS en ceros). El formato 2026 de SM deja EDAD, GENERO y CUENTA
        // en #N/A en esos renglones (no hay a quien medir): ahi esos tres campos no son obligatorios. Se lee el
        // NSS crudo antes del recorrido porque el orden de las columnas (y de indices) no esta garantizado.
        boolean nssCeros = false;
        for (Map.Entry<CampoNss, Integer> e : indices.entrySet()) {
            if (e.getKey().tipo() == CampoNss.Tipo.NSS) {
                String nv = fila.valor(e.getValue());
                nssCeros = nv != null && !nv.isBlank() && nv.trim().chars().allMatch(ch -> ch == '0');
                break;
            }
        }
        for (Map.Entry<CampoNss, Integer> e : indices.entrySet()) {
            CampoNss c = e.getKey();
            String crudo = fila.valor(e.getValue());
            String v = crudo == null ? "" : crudo.trim();
            // 19-nov-2026: una formula que fallo (#VALUE!, #N/A...) se cargaba como texto en los campos libres
            // (11 renglones de «2 EXAMEN NUEVO INGRESO 2026» con apellido «#VALUE!»). Se rechaza en todos los campos
            if (ERROR_EXCEL.matcher(v).matches()) {
                // 3-dic-2026: en ATENCIONES un #N/A (formula sin dato en las atenciones sin persona) se toma como
                // «sin dato»; el obligatorio lo decide despues (opcionalSiSinPersona). En los demas layouts un error
                // de Excel sigue rechazando el renglon (apellido #VALUE! de «2 EXAMEN NUEVO INGRESO», 19-nov).
                // 14-dic-2026: lo mismo en alcoholimetria/antidoping 2026: los externos (NSS en ceros) traen CUENTA y
                // PUESTO en #N/A; con NSS real el biometrico llena lo que quede vacio
                if (layout == LayoutNss.ATENCIONES || layout.tipoPruebaFijo() != null) {
                    v = "";
                } else {
                    errores.add(new Error(fila.numero(), enc(c), v.replaceFirst("^ERROR:", ""),
                            "la celda tiene un error de Excel: corregir la fórmula o escribir el valor"));
                    continue;
                }
            }
            if (c.tipo() == CampoNss.Tipo.MARCA) {
                // 1 = aplica; 0 o vacio = no aplica. Cualquier otra cosa (X, SI...) es error, para
                // que la captura sea uniforme (decision 13-oct-2026).
                if (v.matches("1(\\.0+)?")) {
                    marcadas.add(c.encabezado());
                } else if (!v.isEmpty() && !v.matches("0(\\.0+)?")) {
                    errores.add(new Error(fila.numero(), enc(c), v, "solo se acepta 1 (aplica), 0 o vacio"));
                }
                continue;
            }
            if (v.isEmpty()) {
                if (c.obligatorio() && opcionalSiInterna(c)) {
                    pendientesInterna.add(c);
                } else if (c.obligatorio() && opcionalSiSinPersona(c, nssCeros)) {
                    // atencion sin persona (NSS en ceros): edad/genero/cuenta pueden faltar
                } else if (c.obligatorio()) {
                    errores.add(new Error(fila.numero(), enc(c), "", "es obligatorio"));
                }
                continue;
            }
            // AÑO capturado como fecha con formato "yyyy" (se ve 2026, pero la celda es una fecha):
            // LectorXlsx la entrega como yyyy-MM-dd; se toma solo el ano
            if ("ANIO".equals(c.columna()) && v.matches("^\\d{4}-\\d{2}-\\d{2}.*")) {
                v = v.substring(0, 4);
            }
            try {
                Object valor = convertir(c, v);
                valores.put(c.columna(), valor);
                if (c.negativoConAviso() && valor instanceof BigDecimal n && n.signum() < 0) {
                    avisos.add(new Error(fila.numero(), enc(c), v, AVISO_NEGATIVO));
                }
                // Variante conocida del catalogo (OFTALMOLOGICA -> OFTALMICO): entra con el valor oficial
                if (c.tipo() == CampoNss.Tipo.CATALOGO && valor != null && CatalogosNss.avisaEquivalencia(c.catalogo())
                        && !CatalogosNss.clave(v).equals(CatalogosNss.clave(valor.toString()))) {
                    // Solo llega aqui por una EQUIVALENCIA (OFTALMOLOGICA): entra y el mensaje lo dice. Las P1-P7
                    // de SM ya no: se rechazan (CatalogosNss.NO_ELEGIDOS, 3-nov-2026)
                    avisos.add(new Error(fila.numero(), enc(c), v, ENTRO_COMO + valor
                            + " · equivalencia acordada con Servicio Médico: " + CatalogosNss.clave(v) + " = " + valor));
                }
            } catch (IllegalArgumentException ex) {
                errores.add(new Error(fila.numero(), enc(c), v, ex.getMessage()));
            }
        }
        // Incapacidad INTERNA sin AREA o RAMO (14-oct-2026): en los Excel de servicio medico las internas
        // van en hoja aparte, sin ramo (EG/MAT/RT es del IMSS) y con "departamento" en lugar de area. Se
        // prevee desde el codigo: entran y queda AVISO en el .errores.csv para medirlo. IMSS: sigue error.
        // 30-nov-2026: en el formato 2026 el ramo de una interna es opcional y es lo normal; ya no se avisa.
        boolean interna = "INTERNA".equals(valores.get("RUBRO"));
        for (CampoNss c : pendientesInterna) {
            if (!interna) {
                errores.add(new Error(fila.numero(), enc(c), "", "es obligatorio"));
            }
        }
        if (layout == LayoutNss.INCAPACIDADES) {
            reglasIncapacidad(fila.numero(), valores, interna, errores, avisos);
        }
        // Maternidad: el embarazo se identifica por NSS + FUM, o NSS + fecha probable de parto si
        // falta la FUM (decision 12-oct). Sin ninguna de las dos el renglon no se puede ligar a su
        // embarazo y el historial quedaria suelto.
        if (layout == LayoutNss.MATERNIDAD && valores.get("MES_DETECCION") != null) {
            String mes = (String) valores.get("MES_DETECCION");
            try {
                valores.put("FECHA", mesDeteccion(mes, anioDelArchivo));
                valores.put("MES_DETECCION", CatalogosNss.clave(mes));
            } catch (IllegalArgumentException ex) {
                errores.add(new Error(fila.numero(), "MES DETECCION", mes, ex.getMessage()));
            }
        }
        if (layout == LayoutNss.MATERNIDAD && valores.get("NSS") != null) {
            LocalDate fum = (LocalDate) valores.get("FUM");
            LocalDate fpp = (LocalDate) valores.get("FECHA_PROB_PARTO");
            // NSS en ceros (13-nov-2026): sin persona, NSS + FUM juntaria a mujeres distintas con la misma
            // FUM; con el predio se separan y el mismo caso se sigue ligando mes a mes
            Object persona = NSS_CEROS.equals(valores.get("NSS"))
                    ? NSS_CEROS + "|" + valores.get("PREDIO") : valores.get("NSS");
            if (fum != null) {
                valores.put("CLAVE_EMBARAZO", persona + "|FUM:" + fum);
            } else if (fpp != null) {
                valores.put("CLAVE_EMBARAZO", persona + "|FPP:" + fpp);
            } else {
                errores.add(new Error(fila.numero(), "FUM", "",
                        "falta FUM o FECHA PROBABLE DE PARTO: sin una de las dos no se identifica el embarazo"));
            }
        }
        // Antidoping: las sustancias marcadas se guardan juntas ("AMF, MET, THC"). Que el veredicto y
        // las sustancias no cuadren no rechaza el renglon (asi viene capturado), pero se avisa.
        if (layout == LayoutNss.ANTIDOPING) {
            valores.put("SUSTANCIA", marcadas.isEmpty() ? null : String.join(", ", marcadas));
            Object resultado = valores.get("RESULTADO");
            if ("POSITIVO".equals(resultado) && marcadas.isEmpty() && "ANTIDOPING".equals(valores.get("TIPO_PRUEBA"))) {
                avisos.add(new Error(fila.numero(), "RESULTADO", "POSITIVO", "positivo sin ninguna sustancia marcada"));
            } else if ("NEGATIVO".equals(resultado) && !marcadas.isEmpty()) {
                avisos.add(new Error(fila.numero(), "RESULTADO", "NEGATIVO",
                        "negativo con sustancia marcada (" + String.join(", ", marcadas) + ")"));
            }
        }
        if (layout.tipoPruebaFijo() != null) {
            reglasPrueba2026(fila, valores, errores, avisos);
        }
        // Medicamentos: el mes viene como nombre y el ano aparte (en el Excel original el mes es un
        // encabezado de texto); la FECHA que usan el reemplazo y las graficas es el dia 1 de ese mes.
        if (layout == LayoutNss.MEDICAMENTOS && valores.get("MES") != null && valores.get("ANIO") != null) {
            int anio = (Integer) valores.get("ANIO");
            if (anio < 2000 || anio > 2100) {
                errores.add(new Error(fila.numero(), "AÑO", String.valueOf(anio), "anio fuera de rango"));
            } else {
                valores.put("FECHA", LocalDate.of(anio, MESES.indexOf((String) valores.get("MES")) + 1, 1));
            }
        }
        return new Resultado(errores.isEmpty() ? new Registro(fila.numero(), valores) : null, errores, avisos);
    }

    /** Sustancias que caben en un antidoping 2026: la de SUBSTANCIA y las 3 columnas sin encabezado de junto. */
    private static final int SUSTANCIAS_2026 = 4;

    /**
     * Formatos de SM 2026 de antidoping y alcoholimetria (11-dic-2026). Sin NSS en el archivo: entra en ceros (sin
     * persona) y el tipo de prueba es el del layout. Ademas:
     * <ul>
     *   <li>MES: si no cuadra con la FECHA, entra con la FECHA y se avisa (las graficas van por la FECHA).</li>
     *   <li>Antidoping: hasta 4 sustancias, la primera bajo SUBSTANCIA y las otras en las 3 columnas SIN encabezado de
     *       junto (asi viene el formato). Se juntan en SUSTANCIA («AMF, MET») como el layout anterior; una que no es
     *       del catalogo rechaza el renglon.</li>
     *   <li>Alcoholimetria: el motivo de la prueba viene en la columna SIN encabezado despues de STATUS; va a
     *       OBSERVACIONES, como en el antidoping 2026.</li>
     * </ul>
     */
    private void reglasPrueba2026(LectorXlsx.Fila fila, Map<String, Object> valores, List<Error> errores, List<Error> avisos) {
        // 14-dic-2026 (usuario): el formato de SM ya trae NSS. Con NSS, el renglon queda ligado a la persona (si no
        // esta en el biometrico entra con aviso, CargaNssService.completarDelBiometrico); vacio, en ceros o un archivo
        // del formato anterior sin la columna = sin persona, como antes.
        Object nss = valores.get("NSS");
        if (nss == null || nss.toString().isBlank()) {
            valores.put("NSS", NSS_CEROS);
        }
        valores.put("TIPO_PRUEBA", layout.tipoPruebaFijo());
        Object mes = valores.get("MES_ARCHIVO");
        LocalDate fecha = (LocalDate) valores.get("FECHA");
        if (mes != null && fecha != null) {
            Integer n = MESES_ABREVIADOS.get(CatalogosNss.clave(mes.toString()));
            if (n == null) {
                int i = MESES.indexOf(CatalogosNss.clave(mes.toString()));
                n = i < 0 ? null : i + 1;
            }
            if (n != null && n != fecha.getMonthValue()) {
                // la fecha va en el valor (no en el motivo): el resumen agrupa los avisos por motivo
                avisos.add(new Error(fila.numero(), "MES", mes + " (FECHA " + fecha.format(DateTimeFormatter.ofPattern("dd/MM/yyyy"))
                        + ")", "no cuadra con la FECHA; se usa la FECHA"));
            }
        }
        if (fecha != null && fecha.isAfter(hoy())) {
            // una prueba no puede ser del futuro (2029 en el antidoping de SM): no entra, o contaria en otro anio
            errores.add(new Error(fila.numero(), "FECHA", fecha.format(DateTimeFormatter.ofPattern("dd/MM/yyyy")),
                    "es posterior a hoy. Qué hacer: corrige la fecha (revisa el año)"));
        } else if (fecha != null && valores.get("FOLIO") != null) {
            // El folio de SM termina en el anio (MER-ATDPG-12-2026): si la fecha es de otro anio, una de las dos esta mal
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("-(\\d{4})$").matcher(valores.get("FOLIO").toString().trim());
            if (m.find() && Integer.parseInt(m.group(1)) != fecha.getYear()) {
                avisos.add(new Error(fila.numero(), "FECHA", fecha.format(DateTimeFormatter.ofPattern("dd/MM/yyyy"))
                        + " (FOLIO " + valores.get("FOLIO") + ")", "el año no cuadra con el del folio; entra con la FECHA"));
            }
        }
        if (layout == LayoutNss.ANTIDOPING_2026) {
            int i = indice("SUSTANCIA_ARCHIVO");
            List<String> sustancias = new ArrayList<>();
            for (int k = 0; i >= 0 && k < SUSTANCIAS_2026; k++) {
                String s = fila.valor(i + k) == null ? "" : fila.valor(i + k).trim();
                if (s.isEmpty()) {
                    continue;
                }
                Optional<String> oficial = CatalogosNss.buscar("SUSTANCIA", s);
                if (oficial.isEmpty()) {
                    errores.add(new Error(fila.numero(), "SUBSTANCIA", s, "«" + s + "» no es una sustancia válida. Qué hacer: "
                            + "escribe una de estas: " + CatalogosNss.validos("SUSTANCIA")));
                } else if (!sustancias.contains(oficial.get())) {
                    sustancias.add(oficial.get());
                }
            }
            valores.put("SUSTANCIA", sustancias.isEmpty() ? null : String.join(", ", sustancias));
            Object resultado = valores.get("RESULTADO");
            if ("POSITIVO".equals(resultado) && sustancias.isEmpty()) {
                avisos.add(new Error(fila.numero(), "RESULTADO", "POSITIVO", "positivo sin ninguna sustancia"));
            } else if ("NEGATIVO".equals(resultado) && !sustancias.isEmpty()) {
                avisos.add(new Error(fila.numero(), "RESULTADO", "NEGATIVO",
                        "negativo con sustancia (" + String.join(", ", sustancias) + ")"));
            }
        } else if (indice("OBSERVACIONES") < 0) {
            // formato anterior: el motivo en la columna SIN encabezado despues de STATUS. Desde el 14-dic-2026 el
            // formato trae «OBSERVACIONES» con encabezado y se lee por nombre (campo del layout).
            int i = indice("STATUS");
            String motivo = i < 0 || fila.valor(i + 1) == null ? "" : fila.valor(i + 1).trim();
            valores.put("OBSERVACIONES", motivo.isEmpty() ? null
                    : motivo.length() > 1000 ? motivo.substring(0, 1000) : motivo);
        }
    }

    /**
     * Reglas entre columnas de incapacidades (30-nov-2026, formato de SM 2026; decisiones del usuario):
     * <ul>
     *   <li>FOLIO obligatorio en IMSS y en internas; el de una interna con forma PREFIJO-NUMERO-AÑO y el anio de
     *       inicio O de termino (4-dic-2026, decision SM: una incapacidad que cruza el anio cuenta en el anio de
     *       termino, y su folio puede llevar cualquiera de los dos anios). Que no se repita lo revisa
     *       CargaNssService (necesita todo el archivo y lo ya cargado).</li>
     *   <li>Inicio en el futuro: error (3 casos en el primer archivo de SM, uno de 2027).</li>
     *   <li>COSTO TOTAL: si no viene, la suma de las columnas de COSTOS (el formato de SM no lo trae y sin esto las
     *       graficas sumarian $0). Si el costo viene en la columna de otro ramo, entra y se avisa: SM calcula el
     *       costo segun el bloque de dias donde se anotaron, y la grafica va por RAMO.</li>
     * </ul>
     */
    private static void reglasIncapacidad(int fila, Map<String, Object> valores, boolean interna, List<Error> errores,
                                          List<Error> avisos) {
        String folio = (String) valores.get("FOLIO");
        LocalDate inicio = (LocalDate) valores.get("FECHA");
        LocalDate termino = (LocalDate) valores.get("FECHA_TERMINO");
        if (folio == null) {
            if (valores.get("RUBRO") != null) {
                errores.add(new Error(fila, "FOLIO", "", "viene vacío y es obligatorio, también en las internas. "
                        + "Qué hacer: escribe el folio (en una interna, como AIF-01-2026)"));
            }
        } else if (interna) {
            String f = folio.toUpperCase(java.util.Locale.ROOT);
            java.util.regex.Matcher m = FOLIO_INTERNO.matcher(f);
            if (!m.matches()) {
                errores.add(new Error(fila, "FOLIO", folio, "el folio «" + folio + "» de una interna no tiene la forma "
                        + "PREFIJO-NÚMERO-AÑO" + (f.matches("[A-Z0-9]+-\\d+") && inicio != null
                                ? " (le falta el año). Qué hacer: escríbelo como " + f + "-" + inicio.getYear()
                                : ". Qué hacer: escríbelo como AIF-01-2026")));
            } else if (inicio != null && Integer.parseInt(m.group(3)) != inicio.getYear()
                    && (termino == null || Integer.parseInt(m.group(3)) != termino.getYear())) {
                // 4-dic-2026 (decision SM, incapacidad que cruza el anio = cuenta en el anio de TERMINO): el folio
                // puede llevar el anio de INICIO o el de TERMINO (no se amarra a uno). Solo se rechaza si no coincide
                // con ninguno de los dos.
                errores.add(new Error(fila, "FOLIO", folio, "el folio dice " + m.group(3) + " pero la incapacidad inicia en "
                        + inicio.getYear()
                        + (termino != null && termino.getYear() != inicio.getYear() ? " y termina en " + termino.getYear() : "")
                        + "; el año del folio debe ser el de inicio o el de término. Qué hacer: corrige el folio "
                        + "o la fecha, la que esté mal"));
            } else {
                valores.put("FOLIO", f);
            }
        }
        if (inicio != null && inicio.isAfter(hoy())) {
            errores.add(new Error(fila, "INICIO DE INCAPACIDAD", inicio.toString(), "la fecha de inicio ("
                    + inicio.format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy")) + ") es posterior a hoy y "
                    + "una incapacidad no puede empezar en el futuro. Qué hacer: corrige la fecha (revisa el año)"));
        }
        // COSTO_TOTAL = suma de todas las columnas de costo (si el Excel no lo trae ya calculado).
        if (valores.get("COSTO_TOTAL") == null) {
            BigDecimal total = NOMBRE_COSTO.keySet().stream().map(valores::get).filter(BigDecimal.class::isInstance)
                    .map(BigDecimal.class::cast).reduce(BigDecimal::add).orElse(null);
            valores.put("COSTO_TOTAL", total);
        }
        // 4-dic-2026 (pedido del usuario): se QUITO el aviso «el costo viene en otra columna que la del ramo».
        // Confundia al usuario y no afectaba ningun numero: la vista SERV_MED_V_INCAPACIDAD solo usa COSTO_TOTAL
        // (la suma) y nadie lee las columnas de costo por ramo. El renglon entra igual.
    }

    /**
     * Dia 1 del mes en que se detecto el embarazo: es la FECHA con la que maternidad cuenta los casos. Acepta el mes
     * abreviado (ENE, MZO, MYO), completo (MARZO), en numero (3) o una fecha (si la celda trae fecha, su mes y anio).
     * Solo el anio («2025», como vienen los 29 casos que antes decian «AÑO ANTERIOR») se rechaza: sin el mes no se
     * puede contar en la grafica mensual; como se cuentan lo decide Servicio Medico (preguntas-sm-26nov-maternidad).
     */
    static LocalDate mesDeteccion(String v, Integer anio) {
        String t = CatalogosNss.clave(v).replace(".", "");
        if (t.matches("\\d{4}-\\d{2}-\\d{2}.*")) {
            return fecha(t).withDayOfMonth(1);
        }
        if (t.matches("(19|20)\\d{2}") || "ANO ANTERIOR".equals(t)) {
            throw new IllegalArgumentException("trae solo el año, falta el mes de detección");
        }
        Integer mes = MESES_ABREVIADOS.get(t);
        if (mes == null && MESES.contains(t)) {
            mes = MESES.indexOf(t) + 1;
        }
        if (mes == null && t.matches("\\d{1,2}(\\.0+)?")) {
            int n = Integer.parseInt(t.replaceFirst("\\..*", ""));
            mes = n >= 1 && n <= 12 ? n : null;
        }
        if (mes == null) {
            throw new IllegalArgumentException("no es un mes (ENE, FEB, MZO... o el nombre completo)");
        }
        if (anio == null) {
            throw new IllegalArgumentException("no se sabe el año: el título o el nombre del archivo debe traerlo "
                    + "(por ejemplo «MATERNIDAD 2026»)");
        }
        return LocalDate.of(anio, mes, 1);
    }

    private static Object convertir(CampoNss c, String v) {
        return switch (c.tipo()) {
            case NSS -> nss(v);
            case TEXTO -> {
                if (v.length() > c.maximo()) {
                    throw new IllegalArgumentException("excede " + c.maximo() + " caracteres (" + v.length() + ")");
                }
                yield v;
            }
            case FECHA -> fecha(v);
            // Dias, edad, SDI, pagos y costos no son negativos. Sin este freno, la prueba del
            // 10-oct cargo costos de accidentes de -248 millones (formulas rotas del Excel viejo)
            // y la grafica los sumo tal cual. Excepcion (12-oct-2026, decision del usuario): el
            // COSTO de accidentes entra negativo y se avisa (CampoNss.negativoConAviso).
            case ENTERO -> {
                BigDecimal n = noNegativo(numero(v));
                int entero;
                try {
                    entero = n.intValueExact();
                } catch (ArithmeticException ex) {
                    throw new IllegalArgumentException("debe ser un numero entero");
                }
                // EDAD de atenciones (12-nov-2026): la columna es NUMBER(3); una edad imposible (una fecha o un
                // NSS pegado en la celda) tumbaria la carga entera en vez de rechazar solo el renglon
                if ("EDAD".equals(c.columna()) && entero > 120) {
                    throw new IllegalArgumentException("edad fuera de rango (mayor de 120)");
                }
                yield entero;
            }
            case DECIMAL -> c.negativoConAviso() ? numero(v) : noNegativo(numero(v));
            case MARCA -> v;   // no llega aqui: las marcas se resuelven en validar()
            case CATALOGO -> CatalogosNss.buscar(c.catalogo(), v).orElseThrow(() ->
                    new IllegalArgumentException(CatalogosNss.ambiguo(c.catalogo(), v).or(() ->
                            CatalogosNss.elegidoEnLugarDe(c.catalogo(), v)
                            .map(e -> "no se acepta: Servicio Médico eligió «" + e + "»; cámbialo así en tu archivo"))
                            // Sin el nombre interno del catalogo: quien lee el rechazo es Servicio Medico
                            .orElse("«" + v + "» no es un valor válido. Qué hacer: escribe uno de estos: "
                                    + CatalogosNss.validos(c.catalogo()))));
        };
    }

    /**
     * NSS de 11 digitos. Si Excel lo guardo como numero, pierde los ceros a la izquierda: se
     * recuperan rellenando a 11.
     */
    static String nss(String v) {
        String d = v.replaceAll("[\\s-]", "");
        if (!d.matches("\\d+")) {
            throw new IllegalArgumentException("el NSS solo lleva digitos");
        }
        if (d.length() < 11) {
            d = "0".repeat(11 - d.length()) + d;
        }
        if (d.length() != 11) {
            throw new IllegalArgumentException("el NSS debe tener 11 digitos (trae " + d.length() + ")");
        }
        return d;
    }

    static LocalDate fecha(String v) {
        // 24-nov-2026 (periodico 2026): la columna de fecha sin formato de fecha llega como el numero de serie de
        // Excel (46053). Se convierte con la base de Excel (30-dic-1899); el rango de anios de abajo sigue aplicando.
        if (v.matches("\\d{5}(\\.0+)?")) {
            LocalDate d = LocalDate.of(1899, 12, 30).plusDays(Long.parseLong(v.replaceFirst("\\..*", "")));
            if (d.getYear() < 2000 || d.getYear() > 2100) {
                throw new IllegalArgumentException("no es una fecha dd/mm/aaaa");
            }
            return d;
        }
        String t = v.length() >= 10 && v.charAt(4) == '-' ? v.substring(0, 10) : v;
        for (DateTimeFormatter f : FORMATOS_FECHA) {
            try {
                LocalDate d = LocalDate.parse(t, f);
                // Anios imposibles (2626 que en pantalla se ve "26", 1900 de una celda vacia con
                // formula): se rechazan en vez de guardarlos y deformar una grafica
                if (d.getYear() < 2000 || d.getYear() > 2100) {
                    throw new IllegalArgumentException("anio fuera de rango: " + d.getYear());
                }
                return d;
            } catch (DateTimeParseException ignorada) {
                // probar el siguiente formato
            }
        }
        throw new IllegalArgumentException("no es una fecha dd/mm/aaaa");
    }

    private static BigDecimal noNegativo(BigDecimal n) {
        if (n.signum() < 0) {
            throw new IllegalArgumentException("no puede ser negativo");
        }
        return n;
    }

    static BigDecimal numero(String v) {
        String t = v.replace("$", "").replace(",", "").replace(" ", "");
        try {
            return new BigDecimal(t);
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("no es un numero");
        }
    }
}
