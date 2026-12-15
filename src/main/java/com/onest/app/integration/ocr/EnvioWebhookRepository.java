package com.onest.app.integration.ocr;

import java.io.StringReader;
import java.sql.PreparedStatement;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

/** Acceso JDBC a SERV_MED_INTEGRACION_ENVIO: intentos del webhook hacia OCR. */
@Repository
public class EnvioWebhookRepository {

    public record Envio(long id, long solicitudId, String evento, String url, int intento, LocalDateTime programadoAt,
                        LocalDateTime enviadoAt, Integer httpCode, String respuesta, String estatus) {
    }

    private static final RowMapper<Envio> MAPPER = (rs, i) -> new Envio(rs.getLong("ID"), rs.getLong("SOLICITUD_ID"),
            rs.getString("EVENTO"), rs.getString("URL"), rs.getInt("INTENTO"), rs.getTimestamp("PROGRAMADO_AT").toLocalDateTime(),
            rs.getTimestamp("ENVIADO_AT") == null ? null : rs.getTimestamp("ENVIADO_AT").toLocalDateTime(),
            rs.getObject("HTTP_CODE") == null ? null : rs.getInt("HTTP_CODE"), rs.getString("RESPUESTA"), rs.getString("ESTATUS"));

    private final JdbcTemplate jdbc;

    public EnvioWebhookRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public long programar(long solicitudId, String evento, String url, String cuerpo, int intento, LocalDateTime cuando, String usuario) {
        KeyHolder keys = new GeneratedKeyHolder();
        jdbc.update(con -> {
            PreparedStatement ps = con.prepareStatement(
                    "INSERT INTO SERV_MED_INTEGRACION_ENVIO (SOLICITUD_ID, EVENTO, URL, CUERPO, INTENTO, PROGRAMADO_AT, CREATED_BY)"
                            + " VALUES (?,?,?,?,?,?,?)", new String[] {"ID"});
            ps.setLong(1, solicitudId);
            ps.setString(2, evento);
            ps.setString(3, url);
            ps.setCharacterStream(4, new StringReader(cuerpo));
            ps.setInt(5, intento);
            ps.setTimestamp(6, Timestamp.valueOf(cuando));
            ps.setString(7, usuario);
            return ps;
        }, keys);
        Number k = keys.getKey();
        return k == null ? -1 : k.longValue();
    }

    /**
     * Pendientes cuya hora programada ya llego. Se compara contra el reloj del PORTAL (el mismo
     * que escribio PROGRAMADO_AT), no contra SYSTIMESTAMP: si la base esta en otra zona horaria
     * los reintentos se adelantaban (visto en QA el 5-oct-2026: 4 intentos en 4 minutos).
     */
    public List<Envio> pendientesVencidos(int limite) {
        return jdbc.query("SELECT ID, SOLICITUD_ID, EVENTO, URL, INTENTO, PROGRAMADO_AT, ENVIADO_AT, HTTP_CODE, RESPUESTA, ESTATUS"
                + " FROM SERV_MED_INTEGRACION_ENVIO WHERE ESTATUS = 'PENDIENTE' AND PROGRAMADO_AT <= ?"
                + " ORDER BY PROGRAMADO_AT FETCH FIRST ? ROWS ONLY", MAPPER, Timestamp.valueOf(LocalDateTime.now()), limite);
    }

    public String cuerpo(long id) {
        return jdbc.query("SELECT CUERPO FROM SERV_MED_INTEGRACION_ENVIO WHERE ID = ?",
                rs -> rs.next() ? rs.getString(1) : null, id);
    }

    public List<Envio> porSolicitud(long solicitudId) {
        return jdbc.query("SELECT ID, SOLICITUD_ID, EVENTO, URL, INTENTO, PROGRAMADO_AT, ENVIADO_AT, HTTP_CODE, RESPUESTA, ESTATUS"
                + " FROM SERV_MED_INTEGRACION_ENVIO WHERE SOLICITUD_ID = ? ORDER BY ID", MAPPER, solicitudId);
    }

    /**
     * 14-dic-2026: dictamen que OCR SI recibio (ultimo envio OK del evento de dictamen) por solicitud, para marcar en la
     * bandeja las que el medico re-finalizo despues del aviso. Sale del cuerpo enviado; sin envio OK no hay entrada.
     */
    public java.util.Map<Long, String> dictamenRecibidoPorOcr(java.util.Collection<Long> solicitudIds) {
        java.util.Map<Long, String> out = new java.util.HashMap<>();
        List<Long> ids = solicitudIds.stream().filter(i -> i != null && i > 0).distinct().toList();
        com.fasterxml.jackson.databind.ObjectMapper json = new com.fasterxml.jackson.databind.ObjectMapper();
        for (int i = 0; i < ids.size(); i += 900) {
            List<Long> parte = ids.subList(i, Math.min(ids.size(), i + 900));
            String in = String.join(",", java.util.Collections.nCopies(parte.size(), "?"));
            jdbc.query("SELECT SOLICITUD_ID, CUERPO FROM SERV_MED_INTEGRACION_ENVIO e WHERE e.ESTATUS = 'OK' AND e.EVENTO = ?"
                    + " AND e.SOLICITUD_ID IN (" + in + ") AND e.ID = (SELECT MAX(x.ID) FROM SERV_MED_INTEGRACION_ENVIO x"
                    + " WHERE x.SOLICITUD_ID = e.SOLICITUD_ID AND x.ESTATUS = 'OK' AND x.EVENTO = e.EVENTO)", rs -> {
                        try {
                            var nodo = json.readTree(rs.getString("CUERPO")).get("dictamen");
                            if (nodo != null && !nodo.isNull()) {
                                out.put(rs.getLong("SOLICITUD_ID"), nodo.asText());
                            }
                        } catch (com.fasterxml.jackson.core.JsonProcessingException ex) {
                            // cuerpo ilegible: sin marca para esa fila
                        }
                    }, java.util.stream.Stream.concat(java.util.stream.Stream.of(OcrWebhookService.EVENTO), parte.stream()).toArray());
        }
        return out;
    }

    /**
     * 14-dic-2026 (segundo aviso): saca de la cola los envios todavia sin mandar de la solicitud. Si se quedaran, el
     * job mandaria el cuerpo viejo (PENDIENTE_ESTUDIOS) DESPUES del dictamen nuevo y en OCR «el ultimo gana».
     * Se marcan AGOTADO (el CHECK de la tabla no tiene otro estado terminal) con el motivo en RESPUESTA.
     */
    public int anularPendientes(long solicitudId, String evento, String motivo) {
        return jdbc.update("UPDATE SERV_MED_INTEGRACION_ENVIO SET ESTATUS = 'AGOTADO', RESPUESTA = ?, ENVIADO_AT = SYSTIMESTAMP"
                + " WHERE SOLICITUD_ID = ? AND EVENTO = ? AND ESTATUS = 'PENDIENTE'", motivo, solicitudId, evento);
    }

    /** Hay un envio mas nuevo del mismo evento para la solicitud: un reintento del viejo ya no debe programarse. */
    public boolean hayPosterior(long solicitudId, String evento, long id) {
        Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM SERV_MED_INTEGRACION_ENVIO WHERE SOLICITUD_ID = ? AND EVENTO = ? AND ID > ?",
                Integer.class, solicitudId, evento, id);
        return n != null && n > 0;
    }

    public void resultado(long id, String estatus, Integer httpCode, String respuesta) {
        String r = respuesta == null ? null : respuesta.substring(0, Math.min(2000, respuesta.length()));
        jdbc.update("UPDATE SERV_MED_INTEGRACION_ENVIO SET ESTATUS = ?, HTTP_CODE = ?, RESPUESTA = ?, ENVIADO_AT = SYSTIMESTAMP WHERE ID = ?",
                estatus, httpCode, r, id);
    }
}
