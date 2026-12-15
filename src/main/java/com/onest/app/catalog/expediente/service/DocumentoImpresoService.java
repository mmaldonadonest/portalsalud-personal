package com.onest.app.catalog.expediente.service;

import com.onest.app.catalog.nss.dto.EmpleadoDto;
import com.onest.app.catalog.nss.service.NssSearchService;
import com.onest.app.security.service.PortalUserPrincipal;
import java.lang.reflect.RecordComponent;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.regex.Pattern;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * Piezas comunes de los documentos imprimibles del expediente (Pre-Test, Consulta medica,
 * Incapacidad): ficha del trabajador, fecha de impresion y limpieza de los textos de relleno
 * que el PL/SQL devuelve en lugar de null.
 *
 * <p>El expediente del EXAMEN no usa esto: es un port 1:1 del PHP con su propio servicio
 * ({@link com.onest.app.catalog.examen.service.ExamenDocumentoService}), y se deja aparte para
 * poder regenerarlo desde el PHP sin arrastrar cambios.
 *
 * <p>El PDF lo genera el navegador (window.print), como en el legacy: sin libreria de PDF.
 */
public final class DocumentoImpresoService {

    private static final DateTimeFormatter IMPRESO =
            DateTimeFormatter.ofPattern("dd/MM/yy, HH:mm", new Locale("es", "MX"));

    private DocumentoImpresoService() {
    }

    /** Fecha y hora de impresion para el encabezado de cada hoja. */
    public static String ahora() {
        return LocalDateTime.now().format(IMPRESO);
    }

    private static final DateTimeFormatter ELABORADO = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
    private static final DateTimeFormatter ELABORADO_DIA = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    /**
     * 10-dic-2026 (usuario): el encabezado de los impresos lleva la fecha de ELABORACION del documento, no la
     * de impresion (un pretest reimpreso decia la fecha del dia en que se imprimio). Sin fecha: "—".
     */
    public static String elaborado(LocalDateTime t) {
        return t == null ? "—" : t.format(ELABORADO);
    }

    /** La fecha viene del WS como texto (yyyy-MM-dd[ HH:mm[:ss]], con o sin T, o dd/MM/yyyy...): se normaliza. */
    public static String elaborado(String crudo) {
        String s = crudo == null ? "" : crudo.trim();
        if (s.isEmpty() || s.equals("0")) {
            return "—";
        }
        // yyyy-MM-dd[ HH:mm[:ss[.fff]]] (con o sin T) o d/M/yyyy[ H:mm[:ss]]; lo demas sale tal cual
        java.util.regex.Matcher m = Pattern.compile(
                "^(\\d{4})-(\\d{1,2})-(\\d{1,2})(?:[ T](\\d{1,2}):(\\d{2}))?.*$").matcher(s);
        java.util.regex.Matcher d = Pattern.compile(
                "^(\\d{1,2})/(\\d{1,2})/(\\d{4})(?:\\s+(\\d{1,2}):(\\d{2}))?.*$").matcher(s);
        try {
            if (m.matches()) {
                return armar(Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)), Integer.parseInt(m.group(3)), m.group(4), m.group(5));
            }
            if (d.matches()) {
                return armar(Integer.parseInt(d.group(3)), Integer.parseInt(d.group(2)), Integer.parseInt(d.group(1)), d.group(4), d.group(5));
            }
        } catch (DateTimeException ex) {
            // fecha imposible: se muestra como viene
        }
        return s;
    }

    private static final List<String> MESES_EN = List.of("JAN", "FEB", "MAR", "APR", "MAY", "JUN", "JUL", "AUG", "SEP", "OCT", "NOV", "DEC");
    private static final List<String> MESES_ES = List.of("ENE", "FEB", "MAR", "ABR", "MAY", "JUN", "JUL", "AGO", "SEP", "OCT", "NOV", "DIC");

    /**
     * 10-dic-2026 (usuario): fecha de nacimiento de la ficha en dd/MM/yyyy. Biometrico la manda con el formato de
     * Oracle (23-SEP-83); tambien acepta yyyy-MM-dd y dd/MM/yyyy. Si no se puede convertir, se deja como llega.
     * Anio de 2 digitos como el RR de Oracle: mayor al anio actual = 1900, si no = 2000.
     */
    public static String fechaNacimiento(String crudo) {
        if (crudo == null || crudo.isBlank()) {
            return "";
        }
        String s = crudo.trim();
        java.util.regex.Matcher o = Pattern.compile("^(\\d{1,2})-([A-Za-z]{3})-(\\d{2}|\\d{4})(?:\\s.*)?$").matcher(s);
        try {
            if (o.matches()) {
                String mes = o.group(2).toUpperCase(Locale.ROOT);
                int m = MESES_EN.indexOf(mes) >= 0 ? MESES_EN.indexOf(mes) + 1 : MESES_ES.indexOf(mes) + 1;
                if (m > 0) {
                    int a = Integer.parseInt(o.group(3));
                    if (o.group(3).length() == 2) {
                        int hoy = LocalDate.now().getYear() % 100;
                        a += a > hoy ? 1900 : 2000;
                    }
                    return LocalDate.of(a, m, Integer.parseInt(o.group(1))).format(ELABORADO_DIA);
                }
                return s;
            }
            String r = elaborado(s);
            // elaborado() normaliza yyyy-MM-dd / dd/MM/yyyy; la hora no aplica a un nacimiento
            return r.length() > 10 && r.charAt(2) == '/' ? r.substring(0, 10) : ("—".equals(r) ? s : r);
        } catch (DateTimeException | NumberFormatException ex) {
            return s;
        }
    }

    private static String armar(int anio, int mes, int dia, String hora, String min) {
        LocalDate f = LocalDate.of(anio, mes, dia);
        // el WS manda 00:00:00 cuando solo guardo el dia: no se inventa una hora
        if (hora == null || (Integer.parseInt(hora) == 0 && Integer.parseInt(min) == 0)) {
            return f.format(ELABORADO_DIA);
        }
        return f.atTime(Integer.parseInt(hora), Integer.parseInt(min)).format(ELABORADO);
    }

    public static EmpleadoDto empleado(NssSearchService nssSearchService, String nss) {
        try {
            return nssSearchService.findByNss(nss).map(r -> r.empleado()).orElse(null);
        } catch (RuntimeException ex) {
            return null;
        }
    }

    public static String nombreCompleto(EmpleadoDto e, String nss) {
        if (e == null) {
            return nss;
        }
        if (e.completo() != null && !e.completo().isBlank()) {
            return e.completo().trim();
        }
        String armado = (texto(e.nombre()) + " " + texto(e.apellidoPaterno()) + " " + texto(e.apellidoMaterno())).trim();
        return armado.isBlank() ? nss : armado;
    }

    /**
     * Vacia los textos de relleno del PL/SQL ("sin datos", "sin observaciones", "sin firma",
     * "no existe en base de datos") para que no se impriman como si fueran captura. El "0" se
     * respeta: en costo, dias o peso es un dato (el examen, que si lo trata como relleno, tiene
     * su propio servicio).
     */
    public static String texto(String v) {
        if (v == null) {
            return "";
        }
        String t = v.trim();
        String u = t.toLowerCase(Locale.ROOT);
        if (u.isEmpty() || u.equals("null") || u.equals("sin datos") || u.equals("sin firma")
                || u.startsWith("sin obs") || u.contains("no existe en base de datos")) {
            return "";
        }
        return t;
    }

    /** Si/No para los campos que el WS guarda como 1/0 (o true/false). Aqui "0" es No, no relleno. */
    public static String siNo(String v) {
        if (v != null && v.trim().equals("0")) {
            return "No";
        }
        String t = texto(v).toLowerCase(Locale.ROOT);
        if (t.isEmpty()) {
            return "";
        }
        return t.equals("1") || t.equals("si") || t.equals("sí") || t.equals("true") ? "Sí" : "No";
    }

    /**
     * Copia de los componentes String de un record con {@link #texto} aplicado, para pasar el
     * detalle del WS a la vista sin los textos de relleno. SpEL resuelve {@code d.campo} sobre el
     * Map igual que sobre el record.
     */
    public static Map<String, String> limpio(Record r) {
        Map<String, String> m = new LinkedHashMap<>();
        if (r == null) {
            return m;
        }
        for (RecordComponent c : r.getClass().getRecordComponents()) {
            try {
                Object v = c.getAccessor().invoke(r);
                m.put(c.getName(), v == null ? "" : fecha(texto(String.valueOf(v))));
            } catch (ReflectiveOperationException ex) {
                m.put(c.getName(), "");
            }
        }
        return m;
    }

    /**
     * Las fechas ISO del WS (2026-08-27T21:36:32Z) se imprimen como dd/MM/yyyy HH:mm; lo demas se
     * deja igual. La hora se toma LITERAL (sin convertir la "Z"): ORDS marca Z sobre la hora local
     * de la BD, y el resto del portal (listas, dashboard) tambien la lee tal cual.
     */
    public static String fecha(String v) {
        if (v == null || !ISO.matcher(v).matches()) {
            return v;
        }
        try {
            if (v.length() == 10) {
                return LocalDate.parse(v).format(DIA);
            }
            String sinZona = v.replaceFirst("(Z|[+-]\\d{2}:\\d{2})$", "").replaceFirst("\\.\\d+$", "");
            return LocalDateTime.parse(sinZona).format(DIA_HORA);
        } catch (DateTimeException ex) {
            return v;
        }
    }

    private static final Pattern ISO = Pattern.compile("\\d{4}-\\d{2}-\\d{2}(T\\d{2}:\\d{2}(:\\d{2}(\\.\\d+)?)?(Z|[+-]\\d{2}:\\d{2})?)?");
    private static final DateTimeFormatter DIA = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter DIA_HORA = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    /** Usuario de la sesion (login, no el nombre visible): para buscar despues su firma registrada. "" sin sesion. */
    public static String usuarioLogin() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth == null || auth.getName() == null || "anonymousUser".equals(auth.getName()) ? "" : auth.getName();
    }

    /** Usuario logueado (nombre visible si lo trae el principal), para "capturo". */
    public static String usuarioActual() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || auth.getName() == null) {
            return "";
        }
        if (auth.getPrincipal() instanceof PortalUserPrincipal p && p.getDisplayName() != null
                && !p.getDisplayName().isBlank()) {
            return p.getDisplayName().trim();
        }
        return "anonymousUser".equals(auth.getName()) ? "" : auth.getName();
    }

    /**
     * Busca, entre los ids de un NSS (del mas reciente hacia atras, tope {@code MAX_BUSQUEDA}),
     * el primero cuyo detalle tenga la relacion de adjuntos {@code rel} (el idArchivoRel que
     * genera el formulario de alta). Sirve para abrir el documento justo despues de guardar,
     * cuando el WS todavia no nos dijo que ID_CONSULTA asigno.
     */
    public static <D> Optional<D> porRelacion(List<String> ids, String rel, Function<String, Optional<D>> detalle,
                                              Function<D, String> relacionDe) {
        if (rel == null || rel.isBlank()) {
            return Optional.empty();
        }
        List<String> orden = new ArrayList<>(ids);
        orden.sort(Comparator.comparingLong(DocumentoImpresoService::numero).reversed());
        int vistos = 0;
        for (String id : orden) {
            if (vistos++ >= MAX_BUSQUEDA) {
                break;
            }
            Optional<D> d = detalle.apply(id);
            if (d.isPresent() && rel.trim().equalsIgnoreCase(texto(relacionDe.apply(d.get())))) {
                return d;
            }
        }
        return Optional.empty();
    }

    private static final int MAX_BUSQUEDA = 10;

    private static long numero(String id) {
        try {
            return Long.parseLong(id.trim());
        } catch (RuntimeException ex) {
            return Long.MIN_VALUE;
        }
    }

    /** Data URL de la firma capturada, o null si el registro no trae firma. */
    public static String firma(String v) {
        String t = texto(v);
        return t.startsWith("data:image") ? t : null;
    }
}
