package com.onest.app.catalog.expediente.service;

import com.onest.app.catalog.expediente.web.ConsultaAltaForm;
import com.onest.app.catalog.pretest.repository.MedTagRepository;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

/**
 * Datos del pase de salida FT-SO-02 (20-oct-2026) que el WS de consulta no guarda: motivo (cita
 * programada o envio), fecha de cita, horas de salida y entrada, si regresa, incapacidad y
 * observaciones. Van a SERV_MED_TAG (base del portal) con TYPE "FTSO02.<idArchivoRel>.<CAMPO>":
 * el idArchivoRel lo genera el portal para cada alta y la consulta lo guarda, asi que liga sin
 * depender del ID_CONSULTA (que el WS no regresa).
 */
@Service
public class PaseSalidaService {

    static final String GRUPO = "PASE_SALIDA_FTSO02";
    public static final String TIPO = "pase_salida";

    private final MedTagRepository tags;

    public PaseSalidaService(MedTagRepository tags) {
        this.tags = tags;
    }

    /** true si la consulta es un pase de salida; los datos reales traen variantes ("PASE DE SALIDA"). */
    public static boolean esPase(String tipoConsulta) {
        if (tipoConsulta == null) {
            return false;
        }
        String t = tipoConsulta.toLowerCase().replace('_', ' ');
        return t.contains("pase de salida") || t.contains("pase salida");
    }

    /**
     * C-030 (18-nov-2026): la consulta lleva pase si es de tipo pase de salida o si en cualquier otra se
     * marco «Generar pase de salida», igual que el pase de medicamento.
     */
    public static boolean aplica(ConsultaAltaForm form) {
        return esPase(form.getTipoConsulta()) || "SI".equals(limpio(form.getPaseGenerar()));
    }

    /**
     * Motivo y hora de salida son obligatorios en un pase (decision del usuario 20-oct-2026: sin eso el
     * pase no sirve). Se revisa ANTES del WS para no dejar una consulta de pase sin sus datos.
     * null si esta bien o no es pase; si no, el mensaje para el usuario.
     */
    public static String errorObligatorios(ConsultaAltaForm form) {
        if (!aplica(form)) {
            return null;
        }
        if (limpio(form.getPaseMotivo()).isEmpty()) {
            return "En el pase de salida el Motivo es obligatorio.";
        }
        if (limpio(form.getPaseSalida()).isEmpty()) {
            return "En el pase de salida la Hora de salida es obligatoria.";
        }
        // 15-dic-2026 (SM): ¿Regresa? tambien es obligatorio en el pase
        if (limpio(form.getPaseRegresa()).isEmpty()) {
            return "En el pase de salida ¿Regresa? es obligatorio.";
        }
        return null;
    }

    /** Guarda el pase de la consulta recien dada de alta (solo tipo pase de salida y con idArchivoRel). */
    public void guardar(ConsultaAltaForm form) {
        String rel = limpio(form.getIdArchivoRel());
        if (!aplica(form) || !rel.matches("[A-Za-z0-9]{8,64}")) {
            return;
        }
        Map<String, String> campos = new LinkedHashMap<>();
        campos.put("MOTIVO", form.getPaseMotivo());
        campos.put("FECHA_CITA", form.getPaseFechaCita());
        campos.put("SALIDA", form.getPaseSalida());
        campos.put("ENTRADA", form.getPaseEntrada());
        campos.put("REGRESA", form.getPaseRegresa());
        campos.put("INCAP_DIAS", form.getPaseIncapDias());
        campos.put("INCAP_INICIA", form.getPaseIncapInicia());
        campos.put("INCAP_TERMINA", form.getPaseIncapTermina());
        campos.put("OBSERVACIONES", form.getPaseObservaciones());
        String nss = limpio(form.getNss());
        String usuario = usuarioActual();
        campos.forEach((campo, valor) -> {
            String v = limpio(valor);
            if (!v.isEmpty()) {
                tags.upsert(nss, "FTSO02." + rel + "." + campo, v, GRUPO, usuario);
            }
        });
    }

    public static final String CIERRE_REGRESO = "REGRESO";
    public static final String CIERRE_NO_REGRESO = "NO_REGRESO";
    private static final java.time.format.DateTimeFormatter FMT_CIERRE = java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    /**
     * 8-dic-2026 (lamina 5 de SM): cerrar el pase despues de la consulta. Con «Regresa: Si» el pase quedaba
     * abierto para siempre y RH podia descontar el tiempo al trabajador. Se registra la hora de entrada (regreso)
     * o «No regresó», mas una observacion obligatoria. Solo se cierra una vez: lo guardado no se reescribe
     * (ENTRADA solo si estaba vacia), y quien y cuando quedan en el tag y en Auditoria.
     * Devuelve null si se cerro; si no, el mensaje para el usuario.
     */
    public String cerrar(String nss, String rel, String accion, String entrada, String observacion) {
        String r = limpio(rel);
        if (!r.matches("[A-Za-z0-9]{8,64}")) {
            return "Esta consulta no tiene datos de pase de salida para cerrar.";
        }
        Map<String, String> actual = leer(nss, r);
        if (!limpio(actual.get("CIERRE")).isEmpty()) {
            return "Este pase ya se cerró el " + limpio(actual.get("CIERRE_AT")) + ".";
        }
        String acc = limpio(accion).toUpperCase();
        if (!CIERRE_REGRESO.equals(acc) && !CIERRE_NO_REGRESO.equals(acc)) {
            return "Indica si el trabajador regresó o no regresó.";
        }
        String hora = limpio(entrada);
        if (CIERRE_REGRESO.equals(acc) && !hora.matches("([01]\\d|2[0-3]):[0-5]\\d")) {
            return "Indica la hora de entrada (HH:mm).";
        }
        String obs = limpio(observacion);
        if (obs.isEmpty()) {
            return "La observación es obligatoria al cerrar el pase.";
        }
        if (obs.length() > 500) {
            obs = obs.substring(0, 500);
        }
        String usuario = usuarioActual();
        String prefijo = "FTSO02." + r + ".";
        // la hora del portal en prod puede venir en UTC; el cierre se anota en hora de Mexico
        String ahora = java.time.LocalDateTime.now(java.time.ZoneId.of("America/Mexico_City")).format(FMT_CIERRE);
        if (CIERRE_REGRESO.equals(acc) && limpio(actual.get("ENTRADA")).isEmpty()) {
            tags.upsert(nss, prefijo + "ENTRADA", hora, GRUPO, usuario);
        }
        if (CIERRE_REGRESO.equals(acc)) {
            tags.upsert(nss, prefijo + "CIERRE_ENTRADA", hora, GRUPO, usuario);
        }
        tags.upsert(nss, prefijo + "CIERRE_OBS", obs, GRUPO, usuario);
        tags.upsert(nss, prefijo + "CIERRE_POR", usuario, GRUPO, usuario);
        tags.upsert(nss, prefijo + "CIERRE_AT", ahora, GRUPO, usuario);
        // al final: CIERRE es la marca de «cerrado»; si algo de arriba falla, el pase sigue abierto
        tags.upsert(nss, prefijo + "CIERRE", acc, GRUPO, usuario);
        return null;
    }

    /** Campos del pase (sin el prefijo); vacio si la consulta no tiene pase capturado. */
    public Map<String, String> leer(String nss, String rel) {
        Map<String, String> r = new LinkedHashMap<>();
        if (rel == null || rel.isBlank()) {
            return r;
        }
        String prefijo = "FTSO02." + rel.trim() + ".";
        tags.latestByNssAndTypePrefix(nss, prefijo).forEach((k, v) -> r.put(k.substring(prefijo.length()), v == null ? "" : v));
        return r;
    }

    private static String limpio(String s) {
        return s == null ? "" : s.trim();
    }

    private static String usuarioActual() {
        Authentication a = SecurityContextHolder.getContext().getAuthentication();
        return a == null || a.getName() == null ? "SISTEMA" : a.getName();
    }
}
