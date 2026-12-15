package com.onest.app.integration.ocr;

import com.onest.app.audit.service.AuditoriaService;
import com.onest.app.catalog.examen.repository.ExamenHistoricoRepository;
import com.onest.app.catalog.exameninicial.service.ExamenInicialService;
import com.onest.app.notification.NotificacionService;
import jakarta.servlet.http.HttpServletRequest;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Solicitudes de examen medico inicial que manda OCR (docs/integracion-ocr-examen-inicial.md).
 * Crea la solicitud (validacion, idempotencia, candado), la muestra como pendiente, la marca
 * en captura cuando el medico abre el examen y, al finalizar, la cierra y programa el webhook.
 *
 * <p>El cierre llega por {@link ExamenInicialService.ExamenInicialFinalizado} (evento) y no
 * por llamada directa, para no crear un ciclo: este servicio usa ExamenInicialService.candado().
 */
@Service
public class SolicitudExamenService {

    private static final Logger log = LoggerFactory.getLogger(SolicitudExamenService.class);
    /** «No acudió» (10-dic): a la traza OCR (logs/portal-salud-ocr.log) para revisar el escenario completo junto al envio. */
    private static final Logger traza = LoggerFactory.getLogger(OcrTrazaFilter.LOGGER);
    public static final String ORIGEN_OCR = "OCR";

    /** Cuerpo del POST de OCR. Campos opcionales pueden venir null. */
    public record SolicitudRequest(String referenciaOcr, String nss, String curp, String rfc,
                                   String nombre, String apellidoPaterno, String apellidoMaterno,
                                   String fechaNacimiento, String sexo, String estadoCivil, String escolaridad, String profesionOficio,
                                   String domicilio, String telefono, String empresa, String cuenta, String agencia,
                                   String puestoSolicitado, String fechaCita, String callbackUrl) {
    }

    /** Resultado de crear: la solicitud y si ya existia (200) o es nueva (201). */
    public record Creada(SolicitudExamen solicitud, boolean existia) {
    }

    public static class SolicitudInvalida extends RuntimeException {
        private final List<String> detalles;

        public SolicitudInvalida(List<String> detalles) {
            super("Solicitud inválida: " + String.join("; ", detalles));
            this.detalles = detalles;
        }

        public List<String> detalles() {
            return detalles;
        }
    }

    /** El NSS ya tiene examen vigente como empleado (candado del examen inicial). */
    public static class ExamenVigente extends RuntimeException {
        private final String dictamen;
        private final String fecha;

        public ExamenVigente(String mensaje, String dictamen, String fecha) {
            super(mensaje);
            this.dictamen = dictamen;
            this.fecha = fecha;
        }

        public String dictamen() {
            return dictamen;
        }

        public String fecha() {
            return fecha;
        }
    }

    private final SolicitudExamenRepository repo;
    private final ExamenInicialService examenInicialService;
    private final ExamenHistoricoRepository historico;
    private final NotificacionService notificaciones;
    private final OcrWebhookService webhook;
    private final AuditoriaService auditoria;
    private final OcrProperties props;
    private final NoAcudioRepository noAcudio;
    private final com.onest.app.catalog.exameninicial.repository.ExamenBorradorRepository borradores;
    private final EnvioWebhookRepository envios;

    public SolicitudExamenService(SolicitudExamenRepository repo, ExamenInicialService examenInicialService,
                                  ExamenHistoricoRepository historico, NotificacionService notificaciones,
                                  OcrWebhookService webhook, AuditoriaService auditoria, OcrProperties props,
                                  NoAcudioRepository noAcudio,
                                  com.onest.app.catalog.exameninicial.repository.ExamenBorradorRepository borradores,
                                  EnvioWebhookRepository envios) {
        this.repo = repo;
        this.examenInicialService = examenInicialService;
        this.historico = historico;
        this.notificaciones = notificaciones;
        this.webhook = webhook;
        this.auditoria = auditoria;
        this.props = props;
        this.noAcudio = noAcudio;
        this.borradores = borradores;
        this.envios = envios;
    }

    @Transactional
    public Creada crear(SolicitudRequest r, HttpServletRequest request) {
        List<String> errores = validar(r);
        if (!errores.isEmpty()) {
            throw new SolicitudInvalida(errores);
        }
        String nss = r.nss().trim();
        String referencia = limpio(r.referenciaOcr()).isEmpty() ? "NSS-" + nss : r.referenciaOcr().trim();

        Optional<SolicitudExamen> existente = repo.porReferencia(ORIGEN_OCR, referencia);
        if (existente.isPresent()) {
            return new Creada(existente.get(), true);
        }

        // Candado: el inicial es de nuevo ingreso. Si ya tiene examen vigente como empleado, 409.
        ExamenInicialService.Candado candado = examenInicialService.candado(nss, false);
        if (candado.bloqueado()) {
            String dictamen = examenInicialService.dictamenVigenteCodigo(nss);
            throw new ExamenVigente(candado.motivo(), dictamen, examenInicialService.fechaExamenVigente(nss));
        }

        LocalDate nacimiento = fecha(r.fechaNacimiento());
        String sexo = limpio(r.sexo()).toUpperCase();
        // La CURP trae fecha de nacimiento (pos 4-9, aammdd) y sexo (pos 10: H/M)
        String curp = r.curp().trim().toUpperCase();
        if (nacimiento == null && curp.length() >= 10) {
            nacimiento = nacimientoDesdeCurp(curp);
        }
        if (sexo.isEmpty() && curp.length() >= 11) {
            char c = curp.charAt(10);
            sexo = c == 'H' ? "M" : (c == 'M' ? "F" : "");
        }
        LocalDate cita = fecha(r.fechaCita());
        LocalDate caduca = (cita != null ? cita : LocalDate.now()).plusDays(props.caducidad());

        SolicitudExamen nueva = new SolicitudExamen(0, ORIGEN_OCR, referencia, nss, curp, vacioANull(r.rfc()),
                r.nombre().trim(), r.apellidoPaterno().trim(), r.apellidoMaterno().trim(), nacimiento, vacioANull(sexo),
                vacioANull(r.estadoCivil()), vacioANull(r.escolaridad()), vacioANull(r.profesionOficio()), vacioANull(r.domicilio()),
                vacioANull(r.telefono()), vacioANull(r.empresa()), r.cuenta().trim(), vacioANull(r.agencia()), r.puestoSolicitado().trim(),
                cita, vacioANull(r.callbackUrl()), SolicitudExamen.PENDIENTE, caduca, null, null, null, null, null, null, null, null,
                null, null);
        long id = repo.crear(nueva, request == null ? null : request.getRemoteAddr());
        SolicitudExamen creada = repo.porId(id).orElseThrow();

        String citaTxt = cita == null ? "" : " (cita " + cita.format(DateTimeFormatter.ofPattern("dd/MM/yyyy")) + ")";
        notificaciones.crear("EXAMEN_INICIAL_SOLICITUD", "Examen médico inicial pendiente",
                "OCR solicita examen inicial de " + creada.nombreCompleto() + citaTxt + " · " + creada.puestoSolicitado(),
                nss, "nss?nss=" + nss + "&abrir=examen-inicial", "EXAMEN_INICIAL", null, ORIGEN_OCR, referencia);
        auditar("create", "Solicitud examen inicial", String.valueOf(id), "referencia=" + referencia + " nss=" + nss, request);
        log.info("[ocr] solicitud {} creada para NSS {} (ref {})", id, nss, referencia);
        return new Creada(creada, false);
    }

    public Optional<SolicitudExamen> porId(long id) {
        return repo.porId(id);
    }

    public Optional<SolicitudExamen> porReferencia(String referencia) {
        return repo.porReferencia(ORIGEN_OCR, referencia);
    }

    /** Solicitud viva del NSS, para la ficha y el aviso "pendiente". Nunca lanza. */
    public Optional<SolicitudExamen> activaPorNss(String nss) {
        try {
            return repo.activaPorNss(nss.trim());
        } catch (RuntimeException ex) {
            return Optional.empty();
        }
    }

    public Optional<SolicitudExamen> ultimaPorNss(String nss) {
        try {
            return repo.ultimaPorNss(nss.trim());
        } catch (RuntimeException ex) {
            return Optional.empty();
        }
    }

    public List<SolicitudExamen> listar(String estatus) {
        return repo.listar(estatus, 200);
    }

    /** Cancelacion desde OCR. false si ya estaba FINALIZADO (409). */
    @Transactional
    public boolean cancelar(SolicitudExamen s, String motivo, HttpServletRequest request) {
        if (SolicitudExamen.FINALIZADO.equals(s.estatus())) {
            return false;
        }
        repo.cancelar(s.id(), limpio(motivo).isEmpty() ? "Cancelada por OCR" : motivo.trim());
        notificaciones.marcarLeidasPorReferencia(ORIGEN_OCR, s.referencia());
        auditar("update", "Solicitud examen inicial", String.valueOf(s.id()), "cancelar motivo=" + motivo, request);
        return true;
    }

    /**
     * El medico abrio el examen inicial de ese NSS: PENDIENTE -> EN_CAPTURA y, si nadie lo
     * atiende, queda asignado a el. Devuelve la solicitud ya actualizada (o vacio). Nunca lanza.
     */
    public Optional<SolicitudExamen> enCaptura(String nss, String usuario) {
        // 9-dic-2026: si tenia «No acudió» y le abren el examen, el candidato si llego: el aviso deja de mostrarse
        // (queda en Auditoria y en SERV_MED_EXAMEN_NO_ACUDIO como ATENDIDO). Aparte, para que sin la tabla no se
        // pierda lo de abajo.
        try {
            noAcudio.atender(nss, usuario);
        } catch (RuntimeException ex) {
            log.debug("[ocr] sin SERV_MED_EXAMEN_NO_ACUDIO (docs/script-prod/examen-no-acudio-9dic.sql): {}", ex.getMessage());
        }
        try {
            Optional<SolicitudExamen> activa = repo.activaPorNss(nss);
            if (activa.isEmpty()) {
                return Optional.empty();
            }
            repo.marcarEnCaptura(activa.get().id());
            repo.asignarSiLibre(activa.get().id(), usuario);
            return repo.porId(activa.get().id());
        } catch (RuntimeException ex) {
            log.debug("[ocr] sin solicitud en captura para {}: {}", nss, ex.getMessage());
            return Optional.empty();
        }
    }

    /** "Tomar examen": el usuario se lo asigna aunque lo tuviera otro. */
    public void tomar(long id, String usuario, HttpServletRequest request) {
        repo.reasignar(id, usuario);
        auditar("update", "Solicitud examen inicial", String.valueOf(id), "tomar examen", request);
    }

    // ---- Llegada del candidato (8-dic-2026) ------------------------------------------------------------------

    private static final java.time.format.DateTimeFormatter HORA_AUD = java.time.format.DateTimeFormatter.ofPattern("dd/MM HH:mm");

    /** Llegadas de las solicitudes de la bandeja. null si las columnas aun no existen (falta el .sql). */
    public java.util.Map<Long, Llegada> llegadas(java.util.Collection<Long> ids) {
        try {
            return repo.llegadas(ids);
        } catch (org.springframework.dao.DataAccessException ex) {
            log.debug("[ocr] sin columnas LLEGADA_* (docs/script-prod/solicitud-llegada-8dic.sql): {}", ex.getMessage());
            return null;
        }
    }

    /**
     * 11-dic-2026 (usuario, opcion a): marcador rojo en la bandeja cuando un NSS llego con personas DISTINTAS (caso
     * 20078800800: dos candidatos con el mismo NSS, los dos finalizados). Mismo NSS con el mismo nombre (reingreso,
     * solicitud cancelada y vuelta a mandar) NO se marca. Compara contra todas las solicitudes de OCR (no solo lo
     * filtrado) mas los nombres de la propia lista (Directos). Nombre normalizado: mayusculas, sin acentos ni espacios
     * dobles, para que «García» y «GARCIA» no cuenten como otra persona. NSS en ceros no se marca (es el comodin de la
     * carga para quien no tiene NSS). Devuelve NSS -> nombres distintos (como llegaron); vacio si la consulta falla.
     */
    public java.util.Map<String, List<String>> nssConNombresDistintos(List<SolicitudExamen> lista) {
        java.util.Map<String, java.util.Map<String, String>> porNss = new java.util.HashMap<>();
        java.util.function.BiConsumer<String, String> agregar = (nss, nombre) -> {
            String n = nss == null ? "" : nss.trim();
            String clave = normalizarNombre(nombre);
            if (n.isEmpty() || n.matches("0+") || clave.isEmpty()) {
                return;
            }
            porNss.computeIfAbsent(n, k -> new java.util.LinkedHashMap<>()).putIfAbsent(clave, nombre.trim());
        };
        lista.forEach(s -> agregar.accept(s.nss(), nombreDe(s)));
        try {
            repo.nombresPorNss(porNss.keySet()).forEach(p -> agregar.accept(p[0], p[1]));
        } catch (org.springframework.dao.DataAccessException ex) {
            log.debug("[ocr] no se pudieron revisar NSS repetidos: {}", ex.getMessage());
        }
        java.util.Map<String, List<String>> res = new java.util.HashMap<>();
        porNss.forEach((nss, nombres) -> {
            if (nombres.size() > 1) {
                res.put(nss, List.copyOf(nombres.values()));
            }
        });
        return res;
    }

    /**
     * 15-dic-2026 (usuario: «si, pintado de amarillo»): marcador amarillo cuando un NSS tiene DOS O MAS solicitudes
     * vivas (Pendiente / En captura) con la misma persona: OCR la mando mas de una vez (caso 94078608182, dos cuentas
     * con 31 min de diferencia). No es un NSS duplicado entre personas (eso es el rojo, que tiene prioridad: esos NSS no
     * se devuelven aqui). Cuenta todas las solicitudes, no solo lo filtrado. NSS en ceros no se marca. Devuelve
     * NSS -> descripcion de cada solicitud viva («dd/MM HH:mm · cuenta»); vacio si la consulta falla.
     */
    public java.util.Map<String, List<String>> nssConVariasActivas(List<SolicitudExamen> lista,
                                                                   java.util.Set<String> yaEnRojo) {
        java.util.Set<String> nss = new java.util.HashSet<>();
        lista.forEach(s -> {
            String n = s.nss() == null ? "" : s.nss().trim();
            if (!n.isEmpty() && !n.matches("0+") && !yaEnRojo.contains(n)) {
                nss.add(n);
            }
        });
        java.util.Map<String, List<String>> porNss = new java.util.HashMap<>();
        if (nss.isEmpty()) {
            return porNss;
        }
        try {
            repo.activasPorNss(nss).forEach(p -> porNss.computeIfAbsent(p[0].trim(), k -> new java.util.ArrayList<>())
                    .add(p[3] + " · " + (p[2] == null || p[2].isBlank() ? "sin cuenta" : p[2].trim())));
        } catch (org.springframework.dao.DataAccessException ex) {
            log.debug("[ocr] no se pudieron revisar solicitudes repetidas: {}", ex.getMessage());
            return new java.util.HashMap<>();
        }
        porNss.values().removeIf(l -> l.size() < 2);
        return porNss;
    }

    private static String nombreDe(SolicitudExamen s) {
        return java.util.stream.Stream.of(s.nombre(), s.apellidoPaterno(), s.apellidoMaterno())
                .filter(x -> x != null && !x.isBlank()).map(String::trim)
                .collect(java.util.stream.Collectors.joining(" "));
    }

    static String normalizarNombre(String nombre) {
        if (nombre == null) {
            return "";
        }
        String sinAcentos = java.text.Normalizer.normalize(nombre, java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return sinAcentos.toUpperCase(java.util.Locale.ROOT).replaceAll("\\s+", " ").trim();
    }

    /** Hora actual de la base (Mexico), para prellenar «otra hora» en la pantalla. */
    public LocalDateTime ahoraBase() {
        return repo.ahoraBase();
    }

    /**
     * Registra, corrige o quita la llegada. hora null = ahora (hora de la base). Corregir y quitar piden motivo.
     * Reglas: la hora no puede ser antes de que llegara la solicitud ni despues de ahora; quitar solo sin finalizar.
     * Devuelve el texto para la pantalla; IllegalArgumentException con el motivo si no se puede.
     */
    public String llegada(long id, String accion, LocalDateTime hora, String motivo, String usuario, HttpServletRequest request) {
        SolicitudExamen s = repo.porId(id).orElseThrow(() -> new IllegalArgumentException("La solicitud ya no existe."));
        Llegada actual = repo.llegada(id).orElse(null);
        String mot = limpio(motivo);
        if (mot.length() > 300) {
            mot = mot.substring(0, 300);
        }
        LocalDateTime ahora = repo.ahoraBase();
        String acc = limpio(accion);
        if (!"quitar".equals(acc)) {
            if (hora == null) {
                hora = ahora;
            }
            hora = hora.withSecond(0).withNano(0);
            LocalDateTime recibida = s.createdAt() == null ? null : s.createdAt().withSecond(0).withNano(0);
            if (recibida != null && hora.isBefore(recibida)) {
                throw new IllegalArgumentException("La hora no puede ser antes de que llegara la solicitud ("
                        + s.createdAt().format(HORA_AUD) + ").");
            }
            if (hora.isAfter(ahora.plusMinutes(1))) {
                throw new IllegalArgumentException("La hora no puede ser después de la hora actual (" + ahora.format(HORA_AUD) + ").");
            }
        }
        switch (acc) {
            case "registrar" -> {
                if (!s.activa()) {
                    throw new IllegalArgumentException("Solo se registra la llegada de exámenes pendientes o en captura.");
                }
                if (repo.registrarLlegada(id, hora, usuario) == 0) {
                    throw new IllegalArgumentException("Ya tenía la llegada registrada; recarga la bandeja.");
                }
                auditar("update", "Solicitud examen inicial", String.valueOf(id), "registrar llegada " + hora.format(HORA_AUD), request);
                return "Llegada registrada: " + hora.format(HORA_AUD) + ".";
            }
            case "corregir" -> {
                if (actual == null || !actual.marcada()) {
                    throw new IllegalArgumentException("No tiene llegada registrada que corregir.");
                }
                if (mot.isEmpty()) {
                    throw new IllegalArgumentException("Escribe el motivo de la corrección.");
                }
                if (hora.equals(actual.llegadaAt().withSecond(0).withNano(0))) {
                    throw new IllegalArgumentException("Es la misma hora que ya tiene.");
                }
                if (repo.corregirLlegada(id, hora, usuario) == 0) {
                    throw new IllegalArgumentException("No se pudo corregir (la solicitud cambió); recarga la bandeja.");
                }
                auditar("update", "Solicitud examen inicial", String.valueOf(id), "corregir llegada "
                        + actual.llegadaAt().format(HORA_AUD) + " -> " + hora.format(HORA_AUD) + " motivo=" + mot, request);
                return "Llegada corregida: " + hora.format(HORA_AUD) + ".";
            }
            case "quitar" -> {
                if (actual == null || !actual.marcada()) {
                    throw new IllegalArgumentException("No tiene llegada registrada que quitar.");
                }
                if (mot.isEmpty()) {
                    throw new IllegalArgumentException("Escribe el motivo para quitar la llegada.");
                }
                if (repo.quitarLlegada(id, usuario) == 0) {
                    throw new IllegalArgumentException("Solo se quita la llegada de exámenes sin finalizar.");
                }
                auditar("update", "Solicitud examen inicial", String.valueOf(id), "quitar llegada "
                        + actual.llegadaAt().format(HORA_AUD) + " motivo=" + mot, request);
                return "Llegada quitada.";
            }
            default -> throw new IllegalArgumentException("Acción no válida.");
        }
    }

    // ---- «No acudió» (9-dic-2026, docs/script-prod/examen-no-acudio-9dic.sql) -------------------------------

    /** Dias que vive un Directo con «No acudió» antes de caducar (usuario 9-dic: igual que las de OCR). */
    private static final int CADUCIDAD_NO_ACUDIO_DIRECTO = 30;

    /** Motivos activos para la ventana. null si las tablas aun no existen (la bandeja no muestra el boton). */
    public List<String> motivosNoAcudio() {
        try {
            return noAcudio.motivosActivos();
        } catch (org.springframework.dao.DataAccessException ex) {
            log.debug("[ocr] sin SERV_MED_CAT_MOTIVO_NO_ACUDE (docs/script-prod/examen-no-acudio-9dic.sql): {}", ex.getMessage());
            return null;
        }
    }

    /** Avisos vigentes de los renglones de la bandeja (id de bandeja). Vacio si falta la tabla. */
    public Map<Long, NoAcudio> noAcudioVigentes(java.util.Collection<Long> bandejaIds) {
        try {
            return noAcudio.vigentes(bandejaIds);
        } catch (org.springframework.dao.DataAccessException ex) {
            return Map.of();
        }
    }

    public boolean avisoNoAcudioAOcr() {
        return webhook.avisoNoAcudioActivo();
    }

    /**
     * El candidato no se presento. bandejaId positivo = solicitud de OCR, negativo = examen Directo (borrador).
     * La fila regresa a PENDIENTE, se libera del medico y lo capturado se conserva (usuario 9-dic: puede que se
     * presente despues). OCR: se le avisa (si el interruptor esta prendido) y decide si la cancela; si no, caduca
     * con su fecha de siempre. Directo: caduca a los 30 dias. Devuelve el texto para la pantalla.
     */
    @Transactional
    public String noAcudio(long bandejaId, String motivo, String observaciones, String usuario, HttpServletRequest request) {
        String mot = limpio(motivo);
        traza.info("[ocr-no-acudio] inicio bandejaId={} ({}) motivo='{}' usuario={} avisoOcr={}", bandejaId,
                bandejaId > 0 ? "OCR" : "DIRECTO", mot, usuario, webhook.avisoNoAcudioActivo());
        List<String> validos = noAcudio.motivosActivos();
        if (!validos.contains(mot)) {
            traza.warn("[ocr-no-acudio] bandejaId={} motivo '{}' no esta en el catalogo activo {}", bandejaId, mot, validos);
            throw new IllegalArgumentException("Elige el motivo.");
        }
        String obs = limpio(observaciones);
        if (obs.length() > 500) {
            obs = obs.substring(0, 500);
        }
        if (!noAcudio.vigentes(List.of(bandejaId)).isEmpty()) {
            throw new IllegalArgumentException("Ya tiene el aviso «No acudió»; recarga la bandeja.");
        }
        LocalDateTime ahora = repo.ahoraBase();
        // Mientras OCR no reciba el aviso, regresar su solicitud a Pendiente sin decirle nada la deja
        // viva de su lado: por eso en filas de OCR solo se permite con el aviso encendido.
        if (bandejaId > 0 && !webhook.avisoNoAcudioActivo()) {
            throw new IllegalArgumentException("«No acudió» en solicitudes de OCR se activa cuando OCR reciba el aviso.");
        }
        if (bandejaId > 0) {
            SolicitudExamen s = repo.porId(bandejaId).orElseThrow(() -> new IllegalArgumentException("La solicitud ya no existe."));
            traza.info("[ocr-no-acudio] solicitud {} ref {} nss {} estatus {} atendia {} caduca {} callbackUrl {}", s.id(), s.referencia(),
                    s.nss(), s.estatus(), s.atendidoPor(), s.caduca(),
                    s.callbackUrl() == null || s.callbackUrl().isBlank() ? "(vacia, usa la de configuracion)" : s.callbackUrl());
            if (!s.activa()) {
                throw new IllegalArgumentException("Solo se avisa de exámenes pendientes o en captura; recarga la bandeja.");
            }
            // con «Llegó» marcado se contradice: primero se quita la llegada (queda su propio motivo en Auditoria)
            Map<Long, Llegada> lls = llegadas(List.of(bandejaId));
            Llegada ll = lls == null ? null : lls.get(bandejaId);
            if (ll != null && ll.marcada()) {
                throw new IllegalArgumentException("Tiene «Llegó» marcado: quita primero la llegada.");
            }
            if (repo.regresarAPendiente(bandejaId) == 0) {
                throw new IllegalArgumentException("La solicitud cambió; recarga la bandeja.");
            }
            noAcudio.registrar("OCR", bandejaId, null, s.nss(), mot, obs.isEmpty() ? null : obs, s.estatus(), s.atendidoPor(),
                    s.caduca(), usuario);
            boolean avisado = webhook.programarNoAcudio(s, mot, obs, ahora);
            traza.info("[ocr-no-acudio] solicitud {} regresada a PENDIENTE y registrada; aviso a OCR {}", s.id(),
                    avisado ? "PROGRAMADO" : "NO programado (ver linea anterior)");
            auditar("update", "Solicitud examen inicial", String.valueOf(bandejaId), "no acudio motivo=" + mot
                    + (obs.isEmpty() ? "" : " obs=" + obs) + " estatus antes=" + s.estatus()
                    + (s.atendidoPor() == null ? "" : " atendia=" + s.atendidoPor()) + (avisado ? " (aviso a OCR programado)" : ""),
                    request);
            return "Listo: regresó a Pendiente" + (avisado ? " y se le avisa a OCR." : ".");
        }
        long borradorId = -bandejaId;
        var f = borradores.fila(borradorId).orElseThrow(() -> new IllegalArgumentException("El examen ya no existe."));
        if (!"BORRADOR".equals(f.estatus())) {
            throw new IllegalArgumentException("El examen ya está finalizado; recarga la bandeja.");
        }
        LocalDate caduca = ahora.toLocalDate().plusDays(CADUCIDAD_NO_ACUDIO_DIRECTO);
        noAcudio.registrar("DIRECTO", null, borradorId, f.nss(), mot, obs.isEmpty() ? null : obs, SolicitudExamen.EN_CAPTURA,
                f.updatedBy(), caduca, usuario);
        auditar("update", "Examen inicial directo", String.valueOf(borradorId), "no acudio nss=" + f.nss() + " motivo=" + mot
                + (obs.isEmpty() ? "" : " obs=" + obs) + (f.updatedBy() == null ? "" : " atendia=" + f.updatedBy()), request);
        return "Listo: regresó a Pendiente (caduca el " + caduca.format(DateTimeFormatter.ofPattern("dd/MM/yyyy")) + ").";
    }

    /** Bandeja de examenes iniciales con filtros. */
    public List<SolicitudExamen> bandeja(String estatus, String nss, String nombre, String desde, String hasta) {
        return repo.bandeja(estatus, nss, nombre, fecha(desde), fecha(hasta), 500);
    }

    /** Examen inicial finalizado: cierra la solicitud viva del NSS y programa el webhook. */
    @EventListener
    public void alFinalizar(ExamenInicialService.ExamenInicialFinalizado ev) {
        try {
            Optional<SolicitudExamen> activa = repo.activaPorNss(ev.nss());
            if (activa.isEmpty()) {
                actualizarFinalizada(ev);
                return;
            }
            Long historicoId = historico.ultimo(ev.nss()).map(ExamenHistoricoRepository.Registro::id).orElse(null);
            repo.finalizar(activa.get().id(), ev.dictamen(), historicoId);
            notificaciones.marcarLeidasPorReferencia(ORIGEN_OCR, activa.get().referencia());
            SolicitudExamen cerrada = repo.porId(activa.get().id()).orElseThrow();
            webhook.programar(cerrada);
        } catch (RuntimeException ex) {
            // el examen ya quedo guardado; esto solo afecta el aviso a OCR, que se puede reenviar a mano
            log.warn("[ocr] no se pudo cerrar/avisar la solicitud de {}: {}", ev.nss(), ex.getMessage());
        }
    }

    /**
     * 14-dic-2026 (usuario, opcion b): el medico VOLVIO a finalizar el examen inicial (p. ej. se libero un «Pendiente
     * estudios», o al reves). Antes la solicitud se quedaba con el primer dictamen y la bandeja no cuadraba con el PDF.
     * Ahora la ultima solicitud finalizada del NSS toma el ultimo dictamen. A OCR NO se le avisa todavia: la bandeja
     * marca «OCR tiene: ...» cuando difiere de lo que recibio (dictamenesOcr), para avisarles a mano.
     */
    private void actualizarFinalizada(ExamenInicialService.ExamenInicialFinalizado ev) {
        Optional<SolicitudExamen> fin = repo.ultimaFinalizadaPorNss(ev.nss());
        if (fin.isEmpty()) {
            return; // examen Directo, sin solicitud de OCR
        }
        SolicitudExamen s = fin.get();
        Long historicoId = historico.ultimo(ev.nss()).map(ExamenHistoricoRepository.Registro::id).orElse(null);
        repo.actualizarDictamenFinalizada(s.id(), ev.dictamen(), historicoId);
        // 14-dic-2026 (OCR acepta el segundo aviso): SOLO al liberar un «Pendiente estudios» se le avisa a OCR, igual
        // que «Reenviar». Otros cambios (que el servidor ya no permite hacia pendiente) siguen marcandose en la bandeja.
        boolean liberado = PENDIENTE_ESTUDIOS.equals(s.dictamen()) && !PENDIENTE_ESTUDIOS.equals(ev.dictamen());
        traza.info("[ocr-refinalizado] solicitud {} ref {}: examen inicial finalizado otra vez; dictamen {} -> {} (historico {}). {}",
                s.id(), s.referencia(), s.dictamen(), ev.dictamen(), historicoId,
                liberado ? "Se libero el pendiente: segundo aviso a OCR." : "No se avisa a OCR.");
        if (liberado) {
            SolicitudExamen actualizada = repo.porId(s.id()).orElseThrow();
            webhook.programarSegundoAviso(actualizada, s.dictamen());
        }
    }

    private static final String PENDIENTE_ESTUDIOS = com.onest.app.catalog.examen.service.ExamenService.PENDIENTE_ESTUDIOS;

    /**
     * 14-dic-2026 (usuario): para el aviso al FINALIZAR el examen inicial. Si el NSS ya tiene una solicitud de OCR
     * finalizada cuyo dictamen OCR recibio, devuelve «Apto condicionado el 08/12/2026 18:19» (dictamen + cuando le
     * llego). Vacio si no hay (examen Directo, o el aviso no ha llegado). Si falla la base, vacio: no estorba finalizar.
     */
    public String dictamenAvisadoAOcr(String nss) {
        try {
            String limpio = nss == null ? "" : nss.trim();
            // con una solicitud viva, este finalizar la cierra y la avisa como siempre: no hay nada que advertir
            if (repo.activaPorNss(limpio).isPresent()) {
                return "";
            }
            Optional<SolicitudExamen> fin = repo.ultimaFinalizadaPorNss(limpio);
            if (fin.isEmpty()) {
                return "";
            }
            String ocr = envios.dictamenRecibidoPorOcr(List.of(fin.get().id())).get(fin.get().id());
            if (ocr == null || ocr.isBlank()) {
                return "";
            }
            String t = ocr.replace('_', ' ').toLowerCase(java.util.Locale.ROOT);
            String cuando = fin.get().notificadoAt() == null ? ""
                    : " el " + fin.get().notificadoAt().format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm"));
            return Character.toUpperCase(t.charAt(0)) + t.substring(1) + cuando;
        } catch (org.springframework.dao.DataAccessException ex) {
            log.debug("[ocr] sin dictamen avisado para {}: {}", nss, ex.getMessage());
            return "";
        }
    }

    /**
     * Para la bandeja: solicitud -> dictamen que OCR recibio, SOLO donde no coincide con el actual (la fila se marca).
     * Si falla la consulta, sin marcas: la bandeja no se cae por esto.
     */
    public Map<Long, String> dictamenesOcrDistintos(List<SolicitudExamen> lista) {
        try {
            List<SolicitudExamen> fin = lista.stream().filter(s -> s.id() > 0 && SolicitudExamen.FINALIZADO.equals(s.estatus())).toList();
            if (fin.isEmpty()) {
                return Map.of();
            }
            Map<Long, String> recibido = envios.dictamenRecibidoPorOcr(fin.stream().map(SolicitudExamen::id).toList());
            Map<Long, String> out = new java.util.HashMap<>();
            for (SolicitudExamen s : fin) {
                String ocr = recibido.get(s.id());
                if (ocr != null && !ocr.equals(OcrWebhookService.codigo(s.dictamen()))) {
                    String t = ocr.replace('_', ' ').toLowerCase(java.util.Locale.ROOT);
                    out.put(s.id(), t.isEmpty() ? ocr : Character.toUpperCase(t.charAt(0)) + t.substring(1));
                }
            }
            return out;
        } catch (org.springframework.dao.DataAccessException ex) {
            log.debug("[ocr] sin dictamenes de OCR para la bandeja: {}", ex.getMessage());
            return Map.of();
        }
    }

    /** Tarea diaria: solicitudes vencidas -> CANCELADO (CADUCIDAD). */
    public int caducarVencidas() {
        int n = repo.caducarVencidas();
        if (n > 0) {
            log.info("[ocr] {} solicitudes caducadas", n);
        }
        return n;
    }

    // ---- validacion -----------------------------------------------------------------

    private static final Map<String, String> OBLIGATORIOS = Map.of(
            "nss", "nss", "curp", "curp", "nombre", "nombre", "apellidoPaterno", "apellidoPaterno",
            "apellidoMaterno", "apellidoMaterno", "puestoSolicitado", "puestoSolicitado", "cuenta", "cuenta");

    private static List<String> validar(SolicitudRequest r) {
        List<String> e = new ArrayList<>();
        if (r == null) {
            e.add("cuerpo: vacío");
            return e;
        }
        if (limpio(r.nss()).isEmpty()) {
            e.add("nss: obligatorio");
        } else if (!r.nss().trim().matches("\\d{10,11}")) {
            e.add("nss: deben ser 10 u 11 dígitos");
        }
        if (limpio(r.curp()).isEmpty()) {
            e.add("curp: obligatorio");
        } else if (!r.curp().trim().matches("(?i)[A-Z]{4}\\d{6}[HM][A-Z]{5}[A-Z0-9]\\d")) {
            e.add("curp: formato inválido (18 caracteres)");
        }
        for (String campo : List.of("nombre", "apellidoPaterno", "apellidoMaterno", "puestoSolicitado", "cuenta")) {
            String v = switch (campo) {
                case "nombre" -> r.nombre();
                case "apellidoPaterno" -> r.apellidoPaterno();
                case "apellidoMaterno" -> r.apellidoMaterno();
                case "puestoSolicitado" -> r.puestoSolicitado();
                default -> r.cuenta();
            };
            if (limpio(v).isEmpty()) {
                e.add(campo + ": obligatorio");
            }
        }
        if (!limpio(r.fechaNacimiento()).isEmpty() && fecha(r.fechaNacimiento()) == null) {
            e.add("fechaNacimiento: formato esperado yyyy-MM-dd");
        }
        if (!limpio(r.fechaCita()).isEmpty() && fecha(r.fechaCita()) == null) {
            e.add("fechaCita: formato esperado yyyy-MM-dd");
        }
        String sexo = limpio(r.sexo()).toUpperCase();
        if (!sexo.isEmpty() && !sexo.equals("M") && !sexo.equals("F")) {
            e.add("sexo: valores permitidos M o F");
        }
        if (!limpio(r.callbackUrl()).isEmpty() && !r.callbackUrl().trim().toLowerCase().startsWith("https://")
                && !r.callbackUrl().trim().toLowerCase().startsWith("http://")) {
            e.add("callbackUrl: debe ser una URL http(s)");
        }
        return e;
    }

    private static LocalDate fecha(String v) {
        if (v == null || v.isBlank()) {
            return null;
        }
        try {
            return LocalDate.parse(v.trim().substring(0, Math.min(10, v.trim().length())));
        } catch (DateTimeParseException | StringIndexOutOfBoundsException ex) {
            return null;
        }
    }

    static LocalDate nacimientoDesdeCurp(String curp) {
        try {
            int aa = Integer.parseInt(curp.substring(4, 6));
            int mm = Integer.parseInt(curp.substring(6, 8));
            int dd = Integer.parseInt(curp.substring(8, 10));
            // el caracter 17 es digito para nacidos antes de 2000 y letra a partir de 2000
            int siglo = Character.isDigit(curp.charAt(16)) ? 1900 : 2000;
            return LocalDate.of(siglo + aa, mm, dd);
        } catch (RuntimeException ex) {
            return null;
        }
    }

    private static String limpio(String v) {
        return v == null ? "" : v.trim();
    }

    private static String vacioANull(String v) {
        String t = limpio(v);
        return t.isEmpty() ? null : t;
    }

    private void auditar(String accion, String entidad, String registro, String detalle, HttpServletRequest request) {
        try {
            auditoria.registrar("Integracion OCR", accion, entidad, registro, detalle, request);
        } catch (RuntimeException ex) {
            log.debug("[ocr] auditoria no registrada: {}", ex.getMessage());
        }
    }
}
