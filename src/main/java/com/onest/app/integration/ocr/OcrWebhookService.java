package com.onest.app.integration.ocr;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.onest.app.catalog.restriccion.dto.RestriccionDto;
import com.onest.app.catalog.restriccion.service.RestriccionService;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

/**
 * Webhook Portal -> OCR al finalizar un examen inicial (docs/integracion-ocr-examen-inicial.md).
 * El cuerpo se arma UNA vez al programar (queda en SERV_MED_INTEGRACION_ENVIO) y se firma en cada
 * intento con HMAC-SHA256(secreto, tiempo + "." + cuerpo). Reintentos 1, 5, 15, 60 min y 6 h;
 * despues queda AGOTADO y se puede reenviar a mano desde /admin/integracion-ocr.
 */
@Service
public class OcrWebhookService {

    private static final Logger log = LoggerFactory.getLogger(OcrWebhookService.class);
    /** Traza completa del webhook (URL, firma, cuerpo, respuesta) en el mismo logger que OcrTrazaFilter. */
    private static final Logger traza = LoggerFactory.getLogger(OcrTrazaFilter.LOGGER);
    static final String EVENTO = "EXAMEN_INICIAL_FINALIZADO";
    /** Minutos de espera antes del intento n+1 (indice = intento fallido - 1). */
    private static final int[] ESPERA_MIN = {1, 5, 15, 60, 360};

    private final EnvioWebhookRepository envios;
    private final SolicitudExamenRepository solicitudes;
    private final RestriccionService restricciones;
    private final OcrProperties props;
    private final ObjectMapper json = new ObjectMapper();
    private final RestClient http;

    public OcrWebhookService(EnvioWebhookRepository envios, SolicitudExamenRepository solicitudes,
                             RestriccionService restricciones, OcrProperties props) {
        this.envios = envios;
        this.solicitudes = solicitudes;
        this.restricciones = restricciones;
        this.props = props;
        SimpleClientHttpRequestFactory f = new SimpleClientHttpRequestFactory();
        f.setConnectTimeout(Duration.ofSeconds(5));
        f.setReadTimeout(Duration.ofSeconds(10));
        this.http = RestClient.builder().requestFactory(f).build();
    }

    /** Arma el cuerpo y deja el primer intento programado para ahora. */
    public void programar(SolicitudExamen s) {
        String url = s.callbackUrl() != null && !s.callbackUrl().isBlank() ? s.callbackUrl() : props.callbackUrl();
        if (url == null || url.isBlank()) {
            log.warn("[ocr] solicitud {} finalizada sin URL de webhook (ni en la solicitud ni configurada): no se avisa", s.id());
            return;
        }
        String cuerpo = cuerpo(s);
        envios.programar(s.id(), EVENTO, url, cuerpo, 1, LocalDateTime.now(), "SISTEMA");
    }

    static final String EVENTO_NO_ACUDIO = "EXAMEN_INICIAL_NO_PRESENTADO";

    /**
     * 9-dic-2026: aviso «No acudió» a OCR (docs/ocr-no-se-presento-propuesta-9dic.md). Apagado por omision
     * (portal.ocr.aviso-no-acudio.activo=false): el contrato vigente con OCR no trae este evento y su receptor lo
     * rechazaria; se prende en application-prod.properties cuando OCR confirme que lo acepta. Devuelve si se programo.
     */
    // 10-dic-2026: OCR ya libero el endpoint -> por omision ENCENDIDO (solo se apaga poniendo false a proposito)
    @org.springframework.beans.factory.annotation.Value("${portal.ocr.aviso-no-acudio.activo:true}")
    private boolean avisoNoAcudio;

    /** Al arrancar deja en el log con que valor quedo el aviso, para no adivinar en produccion. */
    @jakarta.annotation.PostConstruct
    void anunciarAvisoNoAcudio() {
        traza.info("[ocr-no-acudio] arranque: aviso a OCR {} (portal.ocr.aviso-no-acudio.activo); segundo aviso {} (portal.ocr.segundo-aviso.activo); tareas programadas {}",
                avisoNoAcudio ? "ENCENDIDO" : "APAGADO", segundoAviso ? "ENCENDIDO" : "APAGADO", tareasActivas ? "ACTIVAS" : "APAGADAS");
    }

    public boolean avisoNoAcudioActivo() {
        return avisoNoAcudio;
    }

    public boolean programarNoAcudio(SolicitudExamen s, String motivo, String observaciones, LocalDateTime avisadoEn) {
        if (!avisoNoAcudio) {
            traza.info("[ocr-no-acudio] solicitud {}: interruptor portal.ocr.aviso-no-acudio.activo apagado, no se programa aviso", s.id());
            return false;
        }
        String url = s.callbackUrl() != null && !s.callbackUrl().isBlank() ? s.callbackUrl() : props.callbackUrl();
        if (url == null || url.isBlank()) {
            traza.warn("[ocr-no-acudio] solicitud {} sin URL de webhook (ni la de la solicitud ni portal.ocr.callback-url): no se avisa", s.id());
            return false;
        }
        traza.info("[ocr-no-acudio] solicitud {} ref {}: URL {} (origen {})", s.id(), s.referencia(), url,
                s.callbackUrl() != null && !s.callbackUrl().isBlank() ? "solicitud" : "configuracion");
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("evento", EVENTO_NO_ACUDIO);
        m.put("solicitudId", s.id());
        m.put("referenciaOcr", s.referencia());
        m.put("nss", s.nss());
        m.put("curp", s.curp());
        m.put("estatus", "NO_ACUDIO");
        m.put("dictamen", null);
        m.put("motivo", motivo);
        m.put("observaciones", observaciones == null || observaciones.isBlank() ? null : observaciones);
        m.put("avisadoEn", avisadoEn.atZone(ZoneId.of("America/Mexico_City")).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME));
        m.put("caduca", s.caduca() == null ? null : s.caduca().toString());
        try {
            String cuerpo = json.writeValueAsString(m);
            envios.programar(s.id(), EVENTO_NO_ACUDIO, url, cuerpo, 1, LocalDateTime.now(), "SISTEMA");
            // el envio real lo hace procesarPendientes (cada minuto) y queda en la traza [ocr-webhook]
            traza.info("[ocr-no-acudio] solicitud {}: aviso encolado en SERV_MED_INTEGRACION_ENVIO (tareas programadas {} en esta copia); cuerpo {}",
                    s.id(), tareasActivas ? "ACTIVAS" : "APAGADAS -> lo manda otro servidor", cuerpo);
            return true;
        } catch (com.fasterxml.jackson.core.JsonProcessingException ex) {
            throw new IllegalStateException(ex);
        }
    }

    /**
     * 14-dic-2026: segundo aviso automatico cuando el medico libera un «Pendiente estudios» (vuelve a finalizar con
     * otro dictamen). OCR (respuesta del 14-dic, opcion a) lo acepta con el MISMO cuerpo y evento; lo resuelve por
     * solicitudId y el ultimo aviso gana. Es lo mismo que «Reenviar» en /admin/integracion-ocr, pero sin intervencion.
     * Interruptor portal.ocr.segundo-aviso.activo: encendido por omision (OCR ya lo acepta); false = solo la bandeja.
     */
    @org.springframework.beans.factory.annotation.Value("${portal.ocr.segundo-aviso.activo:true}")
    private boolean segundoAviso;

    public boolean programarSegundoAviso(SolicitudExamen s, String dictamenAnterior) {
        if (!segundoAviso) {
            traza.info("[ocr-segundo-aviso] solicitud {}: interruptor portal.ocr.segundo-aviso.activo apagado, no se avisa a OCR ({} -> {})",
                    s.id(), dictamenAnterior, s.dictamen());
            return false;
        }
        String url = s.callbackUrl() != null && !s.callbackUrl().isBlank() ? s.callbackUrl() : props.callbackUrl();
        if (url == null || url.isBlank()) {
            traza.warn("[ocr-segundo-aviso] solicitud {} sin URL de webhook: no se avisa", s.id());
            return false;
        }
        int anulados = envios.anularPendientes(s.id(), EVENTO, "Reemplazado por el segundo aviso (dictamen " + codigo(s.dictamen()) + ")");
        int intento = envios.porSolicitud(s.id()).size() + 1;
        String cuerpo = cuerpo(s);
        envios.programar(s.id(), EVENTO, url, cuerpo, intento, LocalDateTime.now(), "SISTEMA");
        traza.info("[ocr-segundo-aviso] solicitud {} ref {}: {} -> {}; aviso encolado (intento {}, {} envios viejos sacados de la cola; tareas programadas {}); cuerpo {}",
                s.id(), s.referencia(), dictamenAnterior, s.dictamen(), intento, anulados,
                tareasActivas ? "ACTIVAS" : "APAGADAS -> lo manda otro servidor", cuerpo);
        return true;
    }

    /** Reenvio manual: nuevo intento inmediato con el cuerpo actual de la solicitud. */
    public void reenviar(long solicitudId, String usuario) {
        SolicitudExamen s = solicitudes.porId(solicitudId).orElseThrow(() -> new IllegalArgumentException("Solicitud no existe"));
        String url = s.callbackUrl() != null && !s.callbackUrl().isBlank() ? s.callbackUrl() : props.callbackUrl();
        if (url == null || url.isBlank()) {
            throw new IllegalArgumentException("La solicitud no tiene URL de webhook y no hay una configurada");
        }
        int intento = envios.porSolicitud(solicitudId).size() + 1;
        envios.programar(solicitudId, EVENTO, url, cuerpo(s), intento, LocalDateTime.now(), usuario);
    }

    /**
     * Apaga las tareas programadas en una copia que apunta a la base de produccion (prueba local):
     * si no, esa copia procesaria la misma cola que el servidor y OCR recibiria avisos duplicados.
     * Por omision va encendido, asi el servidor de produccion no necesita configurar nada.
     */
    @org.springframework.beans.factory.annotation.Value("${portal.tareas-programadas.activas:true}")
    private boolean tareasActivas;

    /** Cada minuto: manda los envios cuya hora llego. */
    @Scheduled(fixedDelay = 60_000, initialDelay = 30_000)
    public void procesarPendientes() {
        if (!tareasActivas) {
            return;
        }
        List<EnvioWebhookRepository.Envio> lote;
        try {
            lote = envios.pendientesVencidos(20);
        } catch (RuntimeException ex) {
            return; // sin tabla o sin base: se reintenta en el siguiente ciclo
        }
        for (EnvioWebhookRepository.Envio e : lote) {
            enviar(e);
        }
    }

    private void enviar(EnvioWebhookRepository.Envio e) {
        String cuerpo = envios.cuerpo(e.id());
        if (cuerpo == null) {
            envios.resultado(e.id(), "FALLO", null, "sin cuerpo");
            return;
        }
        // Firma segun el contrato de OCR (webhook-portal-a-ocr-dictamen.md, 5-oct-2026): X-Firma =
        // HMAC-SHA256 del cuerpo crudo, hex minusculas. Ademas X-Firma-Tiempo + X-Firma-V2
        // (HMAC de tiempo + "." + cuerpo) por si OCR quiere rechazar reenvios viejos; son opcionales.
        String tiempo = String.valueOf(Instant.now().getEpochSecond());
        String firma = hmac(cuerpo);
        String firmaV2 = "sha256=" + hmac(tiempo + "." + cuerpo);
        traza.info("[ocr-webhook] solicitud {} intento {} POST {}\n  cabeceras: X-Evento={} | X-Firma={} | X-Firma-Tiempo={} | X-Firma-V2={}\n  enviado:   {}",
                e.solicitudId(), e.intento(), e.url(), e.evento(), firma, tiempo, firmaV2, cuerpo);
        try {
            var resp = http.post().uri(URI.create(e.url()))
                    .contentType(MediaType.APPLICATION_JSON)
                    .header("X-Firma", firma)
                    .header("X-Firma-Tiempo", tiempo)
                    .header("X-Firma-V2", firmaV2)
                    .header("X-Evento", e.evento())
                    .body(cuerpo)
                    .retrieve()
                    .toEntity(String.class);
            envios.resultado(e.id(), "OK", resp.getStatusCode().value(), resp.getBody());
            solicitudes.marcarNotificada(e.solicitudId());
            log.info("[ocr] webhook solicitud {} intento {} -> {}", e.solicitudId(), e.intento(), resp.getStatusCode().value());
            traza.info("[ocr-webhook] solicitud {} intento {} -> HTTP {}\n  respondido: {}", e.solicitudId(), e.intento(),
                    resp.getStatusCode().value(), resp.getBody() == null || resp.getBody().isBlank() ? "(vacio)" : resp.getBody());
        } catch (RestClientResponseException ex) {
            traza.warn("[ocr-webhook] solicitud {} intento {} -> HTTP {}\n  respondido: {}", e.solicitudId(), e.intento(),
                    ex.getStatusCode().value(), ex.getResponseBodyAsString());
            fallo(e, cuerpo, ex.getStatusCode().value(), ex.getResponseBodyAsString());
        } catch (RuntimeException ex) {
            traza.warn("[ocr-webhook] solicitud {} intento {} -> sin respuesta: {}: {}", e.solicitudId(), e.intento(),
                    ex.getClass().getSimpleName(), ex.getMessage());
            fallo(e, cuerpo, null, ex.getClass().getSimpleName() + ": " + ex.getMessage());
        }
    }

    private void fallo(EnvioWebhookRepository.Envio e, String cuerpo, Integer code, String respuesta) {
        boolean agotado = e.intento() > ESPERA_MIN.length;
        envios.resultado(e.id(), agotado ? "AGOTADO" : "FALLO", code, respuesta);
        log.warn("[ocr] webhook solicitud {} intento {} fallo ({}): {}", e.solicitudId(), e.intento(), code, respuesta);
        // 14-dic-2026: si mientras tanto se programo otro envio (segundo aviso o «Reenviar»), no se reintenta el cuerpo
        // viejo: llegaria despues del nuevo y en OCR el ultimo aviso gana
        if (!agotado && envios.hayPosterior(e.solicitudId(), e.evento(), e.id())) {
            traza.info("[ocr-webhook] solicitud {} intento {}: no se reintenta, ya hay un envio mas nuevo", e.solicitudId(), e.intento());
            return;
        }
        if (!agotado) {
            int minutos = ESPERA_MIN[Math.min(e.intento(), ESPERA_MIN.length) - 1];
            envios.programar(e.solicitudId(), e.evento(), e.url(), cuerpo, e.intento() + 1, LocalDateTime.now().plusMinutes(minutos), "SISTEMA");
        }
    }

    /** Cuerpo del contrato: dictamen + restricciones (el diagnostico ICD espera a Juridico). */
    String cuerpo(SolicitudExamen s) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("evento", EVENTO);
        m.put("solicitudId", s.id());
        m.put("referenciaOcr", s.referencia());
        m.put("nss", s.nss());
        m.put("curp", s.curp());
        // estatus/fechaDictamen: nombres que pide el receptor de OCR; fechaExamen se conserva (con hora)
        m.put("estatus", "DICTAMINADO");
        m.put("dictamen", codigo(s.dictamen()));
        m.put("fechaDictamen", s.fechaExamen() == null ? null : s.fechaExamen().toLocalDate().toString());
        m.put("fechaExamen", s.fechaExamen() == null ? null
                : s.fechaExamen().atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME));
        m.put("restricciones", restriccionesDe(s));
        m.put("documentoUrl", props.publicBaseUrl() == null || props.publicBaseUrl().isBlank() ? null
                : props.publicBaseUrl().replaceAll("/$", "") + "/api/integracion/ocr/examen-inicial/solicitudes/" + s.id() + "/documento");
        try {
            return json.writeValueAsString(m);
        } catch (com.fasterxml.jackson.core.JsonProcessingException ex) {
            throw new IllegalStateException(ex);
        }
    }

    static String codigo(String dictamen) {
        return switch (dictamen == null ? "" : dictamen) {
            case "apto" -> "APTO";
            case "no_apto" -> "NO_APTO";
            case "apto_condicionado" -> "APTO_CONDICIONADO";
            case "apto_restringido" -> "APTO_RESTRINGIDO";
            default -> dictamen == null ? "" : dictamen.toUpperCase();
        };
    }

    private List<Map<String, String>> restriccionesDe(SolicitudExamen s) {
        List<Map<String, String>> out = new ArrayList<>();
        if (!"apto_restringido".equals(s.dictamen())) {
            return out;
        }
        try {
            for (RestriccionDto r : restricciones.byNss(s.nss())) {
                if (!"ACTIVA".equalsIgnoreCase(r.estatus())) {
                    continue;
                }
                Map<String, String> x = new LinkedHashMap<>();
                x.put("codigo", r.codigoRestriccion());
                x.put("descripcion", r.descripcion());
                pon(x, "valorLimite", r.valorLimite());
                pon(x, "unidad", r.unidad());
                pon(x, "temporalidad", r.temporalidad());
                pon(x, "fechaFin", r.fechaFin());
                out.add(x);
            }
        } catch (RuntimeException ex) {
            log.warn("[ocr] sin restricciones para {}: {}", s.nss(), ex.getMessage());
        }
        return out;
    }

    private static void pon(Map<String, String> m, String k, String v) {
        if (v != null && !v.isBlank()) {
            m.put(k, v);
        }
    }

    String hmac(String texto) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(props.hmacSecret().getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(texto.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.GeneralSecurityException ex) {
            throw new IllegalStateException("No se pudo firmar el webhook", ex);
        }
    }
}
