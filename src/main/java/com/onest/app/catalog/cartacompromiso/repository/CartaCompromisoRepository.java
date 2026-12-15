package com.onest.app.catalog.cartacompromiso.repository;

import com.onest.app.catalog.examen.service.ExamenService;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Cartas compromiso FT-SO-25 (15-dic-2026). Base del portal (BIOMETRICO), JDBC.
 *
 * <p>Las cartas salen de SERV_MED_EXAMEN_HISTORICO: cada examen cerrado deja ahi su foto en JSON con los tags,
 * entre ellos "TAG.EXM_CARTA_COMPROMISO" y "TAG.EXM_CARTA_FECHA_CUMPLIMIENTO". Solo se leen los pedazos que hacen
 * falta con DBMS_LOB.INSTR/SUBSTR: el CLOB completo trae la firma en base64 y pesa decenas de KB por fila.
 * Lo que agrega el modulo (fecha corregida y verificacion) vive en SERV_MED_CARTA_SEGUIMIENTO
 * (db/sql/app_domain/carta-compromiso-seguimiento.sql).
 */
@Repository
public class CartaCompromisoRepository {

    /** La marca de la carta existe desde el 5-dic-2026: antes no hay nada que buscar (y se ahorra leer CLOBs). */
    public static final LocalDate DESDE = LocalDate.of(2026, 12, 5);

    // Claves tal como las escribe Jackson (sin espacios) en ExamenService.registrarHistorico
    private static final String K_FLAG = "\"TAG." + ExamenService.TAG_CARTA_COMPROMISO + "\":\"";
    private static final String K_FECHA = "\"TAG." + ExamenService.TAG_CARTA_FECHA + "\":\"";
    private static final String K_OBS = "\"SERV_MED_RESULTADO_EXAMEN.OBSERVACIONES\":\"";
    private static final int LARGO_OBS = 1000;

    /** Un examen cerrado que trae la marca de carta (cualquier valor). Valores crudos del JSON. */
    public record FilaHistorico(long id, String nss, String origen, String tipoExamen, String dictamen,
                                LocalDateTime fechaExamen, String usuario, String flag, String fechaTag,
                                String observaciones, LocalDateTime ultimoExamenNss) {
    }

    /** Lo que el modulo agrego a una carta (NSS + dia del examen). */
    public record Seguimiento(String nss, LocalDate fechaExamen, LocalDate fechaCumplimiento, String actualizadoPor,
                              LocalDateTime actualizadoAt, String cumplio, String nota, String verificoPor,
                              LocalDateTime verificoAt) {
    }

    private final JdbcTemplate jdbc;

    public CartaCompromisoRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Examenes cerrados desde DESDE con la marca de carta; nss null = todos. */
    public List<FilaHistorico> historico(String nss) {
        // Las claves son constantes de la clase (no vienen del usuario): van como literales para no repetir
        // ocho parametros. El NSS si va como parametro.
        String sql = """
                SELECT h.ID, h.NSS, h.ORIGEN, h.TIPO_EXAMEN, h.DICTAMEN, h.FECHA_EXAMEN, h.USUARIO,
                       DBMS_LOB.SUBSTR(h.DATOS, 3, DBMS_LOB.INSTR(h.DATOS, '%1$s') + %2$d) FLAG,
                       CASE WHEN DBMS_LOB.INSTR(h.DATOS, '%3$s') > 0
                            THEN DBMS_LOB.SUBSTR(h.DATOS, 12, DBMS_LOB.INSTR(h.DATOS, '%3$s') + %4$d) END FECHA_TAG,
                       CASE WHEN DBMS_LOB.INSTR(h.DATOS, '%5$s') > 0
                            THEN DBMS_LOB.SUBSTR(h.DATOS, %7$d, DBMS_LOB.INSTR(h.DATOS, '%5$s') + %6$d) END OBS,
                       (SELECT MAX(h2.FECHA_EXAMEN) FROM SERV_MED_EXAMEN_HISTORICO h2 WHERE h2.NSS = h.NSS) ULTIMO
                  FROM SERV_MED_EXAMEN_HISTORICO h
                 WHERE h.FECHA_EXAMEN >= ?
                   AND DBMS_LOB.INSTR(h.DATOS, '%1$s') > 0
                """.formatted(K_FLAG, K_FLAG.length(), K_FECHA, K_FECHA.length(), K_OBS, K_OBS.length(), LARGO_OBS);
        List<Object> params = new ArrayList<>();
        params.add(Timestamp.valueOf(DESDE.atStartOfDay()));
        if (nss != null) {
            sql += " AND h.NSS = ?";
            params.add(nss);
        }
        sql += " ORDER BY h.FECHA_EXAMEN DESC, h.ID DESC";
        return jdbc.query(sql, (rs, i) -> new FilaHistorico(
                rs.getLong("ID"), rs.getString("NSS"), rs.getString("ORIGEN"), rs.getString("TIPO_EXAMEN"),
                rs.getString("DICTAMEN"), rs.getTimestamp("FECHA_EXAMEN").toLocalDateTime(), rs.getString("USUARIO"),
                rs.getString("FLAG"), rs.getString("FECHA_TAG"), cadenaJson(rs.getString("OBS")),
                rs.getTimestamp("ULTIMO") == null ? null : rs.getTimestamp("ULTIMO").toLocalDateTime()),
                params.toArray());
    }

    public List<Seguimiento> seguimientos(String nss) {
        String sql = "SELECT NSS, FECHA_EXAMEN, FECHA_CUMPLIMIENTO, ACTUALIZADO_POR, ACTUALIZADO_AT, CUMPLIO, NOTA,"
                + " VERIFICO_POR, VERIFICO_AT FROM SERV_MED_CARTA_SEGUIMIENTO";
        Object[] params = nss == null ? new Object[0] : new Object[] {nss};
        if (nss != null) {
            sql += " WHERE NSS = ?";
        }
        return jdbc.query(sql, (rs, i) -> new Seguimiento(
                rs.getString("NSS"), rs.getDate("FECHA_EXAMEN").toLocalDate(),
                rs.getDate("FECHA_CUMPLIMIENTO") == null ? null : rs.getDate("FECHA_CUMPLIMIENTO").toLocalDate(),
                rs.getString("ACTUALIZADO_POR"),
                rs.getTimestamp("ACTUALIZADO_AT") == null ? null : rs.getTimestamp("ACTUALIZADO_AT").toLocalDateTime(),
                rs.getString("CUMPLIO"), rs.getString("NOTA"), rs.getString("VERIFICO_POR"),
                rs.getTimestamp("VERIFICO_AT") == null ? null : rs.getTimestamp("VERIFICO_AT").toLocalDateTime()),
                params);
    }

    public Optional<Seguimiento> seguimiento(String nss, LocalDate fechaExamen) {
        return seguimientos(nss).stream().filter(s -> s.fechaExamen().equals(fechaExamen)).findFirst();
    }

    public void guardarFecha(String nss, LocalDate fechaExamen, LocalDate fechaCumplimiento, String usuario) {
        jdbc.update("""
                MERGE INTO SERV_MED_CARTA_SEGUIMIENTO t
                USING (SELECT ? NSS, ? FECHA_EXAMEN FROM dual) s
                   ON (t.NSS = s.NSS AND t.FECHA_EXAMEN = s.FECHA_EXAMEN)
                 WHEN MATCHED THEN UPDATE SET t.FECHA_CUMPLIMIENTO = ?, t.ACTUALIZADO_POR = ?, t.ACTUALIZADO_AT = SYSTIMESTAMP
                 WHEN NOT MATCHED THEN INSERT (NSS, FECHA_EXAMEN, FECHA_CUMPLIMIENTO, ACTUALIZADO_POR, ACTUALIZADO_AT)
                      VALUES (s.NSS, s.FECHA_EXAMEN, ?, ?, SYSTIMESTAMP)""",
                nss, Date.valueOf(fechaExamen), Date.valueOf(fechaCumplimiento), usuario,
                Date.valueOf(fechaCumplimiento), usuario);
    }

    /** cumplio = "S", "N" o null (quita la verificacion). */
    public void guardarVerificacion(String nss, LocalDate fechaExamen, String cumplio, String nota, String usuario) {
        jdbc.update("""
                MERGE INTO SERV_MED_CARTA_SEGUIMIENTO t
                USING (SELECT ? NSS, ? FECHA_EXAMEN FROM dual) s
                   ON (t.NSS = s.NSS AND t.FECHA_EXAMEN = s.FECHA_EXAMEN)
                 WHEN MATCHED THEN UPDATE SET t.CUMPLIO = ?, t.NOTA = ?, t.VERIFICO_POR = ?, t.VERIFICO_AT = SYSTIMESTAMP
                 WHEN NOT MATCHED THEN INSERT (NSS, FECHA_EXAMEN, CUMPLIO, NOTA, VERIFICO_POR, VERIFICO_AT)
                      VALUES (s.NSS, s.FECHA_EXAMEN, ?, ?, ?, SYSTIMESTAMP)""",
                nss, Date.valueOf(fechaExamen), cumplio, nota, usuario, cumplio, nota, usuario);
    }

    /**
     * Texto de una cadena JSON a partir de lo que sigue a la comilla de apertura: hasta la comilla de cierre (no
     * escapada) o hasta donde alcanzo el pedazo leido. Deshace los escapes de Jackson (\" \\ \n \t \\uXXXX).
     */
    static String cadenaJson(String crudo) {
        if (crudo == null) {
            return null;
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < crudo.length(); i++) {
            char c = crudo.charAt(i);
            if (c == '"') {
                return sb.toString();
            }
            if (c == '\\' && i + 1 < crudo.length()) {
                char n = crudo.charAt(++i);
                switch (n) {
                    case 'n' -> sb.append('\n');
                    case 't' -> sb.append('\t');
                    case 'r' -> sb.append('\r');
                    case 'u' -> {
                        if (i + 4 < crudo.length()) {
                            try {
                                sb.append((char) Integer.parseInt(crudo.substring(i + 1, i + 5), 16));
                            } catch (NumberFormatException ex) {
                                // escape roto: se omite
                            }
                            i += 4;
                        } else {
                            i = crudo.length();   // pedazo cortado a media secuencia
                        }
                    }
                    default -> sb.append(n);
                }
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }
}
