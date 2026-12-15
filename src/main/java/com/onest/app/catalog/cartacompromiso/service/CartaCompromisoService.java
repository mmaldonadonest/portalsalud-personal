package com.onest.app.catalog.cartacompromiso.service;

import com.onest.app.catalog.cartacompromiso.repository.CartaCompromisoRepository;
import com.onest.app.catalog.cartacompromiso.repository.CartaCompromisoRepository.FilaHistorico;
import com.onest.app.catalog.cartacompromiso.repository.CartaCompromisoRepository.Seguimiento;
import com.onest.app.catalog.examen.service.ExamenService;
import com.onest.app.importer.nss.BiometricoNss;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Seguimiento de la carta compromiso FT-SO-25 (15-dic-2026, respuestas de SM: 1 a / 2 No / 3 Si).
 *
 * <p>Decisiones del usuario: entran solo los examenes con la carta marcada «Si, lo requiere»; una carta = NSS + dia
 * del examen (si ese dia se cerro mas de una vez, manda el ultimo cierre); la Fecha de cumplimiento es un solo dato
 * (gana la escritura mas reciente: el cierre del examen o la correccion del modulo); las cartas anteriores al cambio
 * entran «Sin fecha» y se les pone desde aqui; «No cumplio» por ahora solo se registra (sin correo ni aviso).
 */
@Service
public class CartaCompromisoService {

    private static final Logger log = LoggerFactory.getLogger(CartaCompromisoService.class);
    /** Tomcat de produccion corre en UTC: «hoy» es el de Mexico. */
    private static final ZoneId ZONA = ZoneId.of("America/Mexico_City");
    public static final int MAX_NOTA = 500;

    public static final String CUMPLIO = "CUMPLIO";
    public static final String NO_CUMPLIO = "NO_CUMPLIO";
    public static final String SIN_FECHA = "SIN_FECHA";
    public static final String VENCIDA = "VENCIDA";
    public static final String EN_PLAZO = "EN_PLAZO";

    /** Una carta para la pantalla. fechaCumplimiento null = «Sin fecha». */
    public record Carta(String nss, String nombre, String cuenta, String puesto, LocalDate fechaExamen,
                        String tipoExamen, String origen, String dictamen, String medico, String condicion,
                        LocalDate fechaCumplimiento, String fechaFuente, String cumplio, String nota,
                        String verificoPor, LocalDateTime verificoAt, String estado, Long diasRestantes,
                        boolean ultimoExamen) {
    }

    private final CartaCompromisoRepository repo;
    private final BiometricoNss biometrico;
    private final ExamenService examenService;

    public CartaCompromisoService(CartaCompromisoRepository repo, BiometricoNss biometrico, ExamenService examenService) {
        this.repo = repo;
        this.biometrico = biometrico;
        this.examenService = examenService;
    }

    public static LocalDate hoy() {
        return LocalDate.now(ZONA);
    }

    /** Todas las cartas (Si), la mas reciente primero. */
    public List<Carta> listar() {
        return cartas(null, true);
    }

    private List<Carta> cartas(String nss, boolean conNombres) {
        List<FilaHistorico> filas = repo.historico(nss);
        // NSS + dia: manda el ultimo cierre de ese dia (la consulta ya viene ordenada del mas reciente al mas viejo)
        Map<String, FilaHistorico> porCarta = new LinkedHashMap<>();
        for (FilaHistorico f : filas) {
            porCarta.putIfAbsent(clave(f.nss(), f.fechaExamen().toLocalDate()), f);
        }
        Map<String, Seguimiento> segs = new HashMap<>();
        for (Seguimiento s : repo.seguimientos(nss)) {
            segs.put(clave(s.nss(), s.fechaExamen()), s);
        }
        List<FilaHistorico> conCarta = porCarta.values().stream()
                .filter(f -> f.flag() != null && f.flag().trim().toUpperCase().startsWith("SI"))
                .collect(Collectors.toList());
        Map<String, BiometricoNss.Empleado> emps = Map.of();
        if (conNombres && !conCarta.isEmpty()) {
            try {
                emps = biometrico.buscar(conCarta.stream().map(f -> f.nss().trim()).distinct().toList());
            } catch (RuntimeException ex) {
                // sin nombres la lista sigue sirviendo (el NSS esta)
                log.warn("[carta-compromiso] sin datos del biometrico: {}", ex.getMessage());
            }
        }
        LocalDate hoy = hoy();
        List<Carta> out = new ArrayList<>();
        for (FilaHistorico f : conCarta) {
            LocalDate dia = f.fechaExamen().toLocalDate();
            Seguimiento s = segs.get(clave(f.nss(), dia));
            LocalDate fechaTag = fechaIso(f.fechaTag());
            LocalDate fecha = fechaTag;
            String fuente = fechaTag == null ? null : "EXAMEN";
            // Un solo dato: si el modulo la corrigio DESPUES del ultimo cierre de ese dia, manda la del modulo
            if (s != null && s.fechaCumplimiento() != null && s.actualizadoAt() != null
                    && s.actualizadoAt().isAfter(f.fechaExamen())) {
                fecha = s.fechaCumplimiento();
                fuente = "MODULO";
            }
            String cumplio = s == null ? null : s.cumplio();
            String estado;
            Long dias = null;
            if ("S".equals(cumplio)) {
                estado = CUMPLIO;
            } else if ("N".equals(cumplio)) {
                estado = NO_CUMPLIO;
            } else if (fecha == null) {
                estado = SIN_FECHA;
            } else {
                dias = java.time.temporal.ChronoUnit.DAYS.between(hoy, fecha);
                estado = dias < 0 ? VENCIDA : EN_PLAZO;
            }
            BiometricoNss.Empleado e = emps.get(f.nss().trim());
            boolean ultimo = f.ultimoExamenNss() == null || !f.ultimoExamenNss().isAfter(f.fechaExamen());
            out.add(new Carta(f.nss().trim(), e == null ? null : e.nombre(), e == null ? null : e.cuenta(),
                    e == null ? null : e.puesto(), dia, f.tipoExamen(), f.origen(), f.dictamen(), f.usuario(),
                    f.observaciones(), fecha, fuente, cumplio, s == null ? null : s.nota(),
                    s == null ? null : s.verificoPor(), s == null ? null : s.verificoAt(), estado, dias, ultimo));
        }
        out.sort(Comparator.comparing(Carta::fechaExamen).reversed().thenComparing(Carta::nss));
        return out;
    }

    /** La carta del ultimo examen cerrado del NSS, si ese examen la trae en Si. Para el impreso. */
    public Optional<Carta> cartaDelUltimoExamen(String nss) {
        if (nss == null || nss.isBlank()) {
            return Optional.empty();
        }
        try {
            return cartas(nss.trim(), false).stream().filter(Carta::ultimoExamen).findFirst();
        } catch (RuntimeException ex) {
            // sin la tabla (SQL aun no corrido) o sin base: el impreso sale como antes
            log.warn("[carta-compromiso] sin seguimiento para {}: {}", nss, ex.getMessage());
            return Optional.empty();
        }
    }

    public Carta cambiarFecha(String nss, String fechaExamen, String fechaCumplimiento, String usuario) {
        Carta c = buscar(nss, fechaExamen);
        LocalDate nueva = fechaIso(fechaCumplimiento);
        if (nueva == null) {
            throw new IllegalArgumentException("Captura una Fecha de cumplimiento válida.");
        }
        if (nueva.getYear() > c.fechaExamen().getYear() + 5) {
            throw new IllegalArgumentException("Revisa el año de la Fecha de cumplimiento (" + nueva.getYear() + ").");
        }
        repo.guardarFecha(c.nss(), c.fechaExamen(), nueva, usuario);
        // Carta del ultimo examen: el tag tambien, para que el examen y el impreso digan lo mismo
        if (c.ultimoExamen()) {
            examenService.actualizarFechaCarta(c.nss(), nueva);
        }
        return buscar(nss, fechaExamen);
    }

    /** cumplio: "S", "N" o "" (quita la verificacion). */
    public Carta verificar(String nss, String fechaExamen, String cumplio, String nota, String usuario) {
        Carta c = buscar(nss, fechaExamen);
        String v = cumplio == null ? "" : cumplio.trim().toUpperCase();
        if (!v.isEmpty() && !"S".equals(v) && !"N".equals(v)) {
            throw new IllegalArgumentException("Elige Cumplió o No cumplió.");
        }
        String n = nota == null ? "" : nota.trim();
        if (n.length() > MAX_NOTA) {
            throw new IllegalArgumentException("La nota admite hasta " + MAX_NOTA + " caracteres.");
        }
        repo.guardarVerificacion(c.nss(), c.fechaExamen(), v.isEmpty() ? null : v, v.isEmpty() ? null : (n.isEmpty() ? null : n),
                v.isEmpty() ? null : usuario);
        return buscar(nss, fechaExamen);
    }

    private Carta buscar(String nss, String fechaExamen) {
        String limpio = nss == null ? "" : nss.trim();
        if (limpio.isEmpty()) {
            throw new IllegalArgumentException("El NSS es obligatorio");
        }
        LocalDate dia = fechaIso(fechaExamen);
        if (dia == null) {
            throw new IllegalArgumentException("Fecha del examen no válida");
        }
        return cartas(limpio, true).stream().filter(c -> c.fechaExamen().equals(dia)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException(
                        "No hay carta compromiso marcada «Sí» para ese NSS en el examen del " + dia + "."));
    }

    private static String clave(String nss, LocalDate dia) {
        return nss.trim() + "|" + dia;
    }

    /** yyyy-MM-dd al inicio del texto (el pedazo del JSON puede traer la comilla de cierre), o null. */
    static LocalDate fechaIso(String v) {
        if (v == null) {
            return null;
        }
        String t = v.trim();
        if (t.length() < 10) {
            return null;
        }
        try {
            return LocalDate.parse(t.substring(0, 10));
        } catch (DateTimeParseException ex) {
            return null;
        }
    }
}
