package com.onest.app.integration.ocr;

import java.sql.Date;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

/**
 * SERV_MED_EXAMEN_NO_ACUDIO y su catalogo de motivos (docs/script-prod/examen-no-acudio-9dic.sql).
 * Tablas aparte a proposito: si el WAR llega antes que el .sql solo fallan estas consultas (la bandeja sigue,
 * sin el boton) y no se toca nada de lo que el examen usa todos los dias.
 */
@Repository
public class NoAcudioRepository {

    private static final String COLS = "ID, ORIGEN, SOLICITUD_ID, BORRADOR_ID, NSS, MOTIVO, OBSERVACIONES, CADUCA,"
            + " AVISADO_AT, AVISADO_POR";

    private static final RowMapper<NoAcudio> MAPPER = (rs, i) -> {
        long sol = rs.getLong("SOLICITUD_ID");
        boolean ocr = !rs.wasNull();
        long bandejaId = ocr ? sol : -rs.getLong("BORRADOR_ID");
        Date cad = rs.getDate("CADUCA");
        Timestamp av = rs.getTimestamp("AVISADO_AT");
        return new NoAcudio(rs.getLong("ID"), bandejaId, rs.getString("ORIGEN"), rs.getString("NSS"),
                rs.getString("MOTIVO"), rs.getString("OBSERVACIONES"), cad == null ? null : cad.toLocalDate(),
                av == null ? null : av.toLocalDateTime(), rs.getString("AVISADO_POR"));
    };

    private final JdbcTemplate jdbc;

    public NoAcudioRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Motivos activos del catalogo, en su orden. Lanza DataAccessException si falta la tabla. */
    public List<String> motivosActivos() {
        return jdbc.queryForList("SELECT NOMBRE FROM SERV_MED_CAT_MOTIVO_NO_ACUDE WHERE ACTIVO = 'Y' ORDER BY ORDEN, NOMBRE",
                String.class);
    }

    /**
     * Avisos VIGENTES de esos renglones de la bandeja, por id de bandeja (positivo = solicitud, negativo = borrador).
     * Si hay mas de uno vigente para el mismo renglon gana el mas reciente.
     */
    public Map<Long, NoAcudio> vigentes(Collection<Long> bandejaIds) {
        Map<Long, NoAcudio> res = new HashMap<>();
        List<Long> sol = bandejaIds.stream().filter(x -> x != null && x > 0).distinct().toList();
        List<Long> bor = bandejaIds.stream().filter(x -> x != null && x < 0).map(x -> -x).distinct().toList();
        buscar("SOLICITUD_ID", sol, res);
        buscar("BORRADOR_ID", bor, res);
        return res;
    }

    private void buscar(String col, List<Long> ids, Map<Long, NoAcudio> res) {
        // Oracle acepta hasta 1000 valores en un IN
        for (int i = 0; i < ids.size(); i += 900) {
            List<Long> parte = ids.subList(i, Math.min(i + 900, ids.size()));
            String huecos = String.join(",", java.util.Collections.nCopies(parte.size(), "?"));
            jdbc.query("SELECT " + COLS + " FROM SERV_MED_EXAMEN_NO_ACUDIO WHERE ESTADO = 'VIGENTE' AND " + col
                    + " IN (" + huecos + ") ORDER BY AVISADO_AT", MAPPER, parte.toArray())
                    .forEach(a -> res.put(a.bandejaId(), a));   // ORDER BY: el ultimo que entra es el mas reciente
        }
    }

    public void registrar(String origen, Long solicitudId, Long borradorId, String nss, String motivo, String observaciones,
                         String estatusAntes, String atendiaAntes, LocalDate caduca, String usuario) {
        jdbc.update("INSERT INTO SERV_MED_EXAMEN_NO_ACUDIO (ORIGEN, SOLICITUD_ID, BORRADOR_ID, NSS, MOTIVO, OBSERVACIONES,"
                + " ESTATUS_ANTES, ATENDIA_ANTES, CADUCA, AVISADO_POR) VALUES (?,?,?,?,?,?,?,?,?,?)",
                origen, solicitudId, borradorId, nss, motivo, observaciones, estatusAntes, atendiaAntes,
                Date.valueOf(caduca), usuario);
    }

    /**
     * El candidato si llego y le abrieron el examen: el aviso deja de estar vigente (decision del usuario 9-dic:
     * la fila ya no muestra «No acudió»; el aviso queda en Auditoria y en esta tabla como ATENDIDO).
     */
    public int atender(String nss, String usuario) {
        // OCR: solo si su solicitud sigue viva; una ya cancelada (por OCR o caducidad) conserva su «No acudió» para
        // el Excel aunque despues le abran un examen nuevo al mismo NSS. Directo: el borrador es el mismo renglon,
        // reabrirlo siempre lo revive.
        return jdbc.update("UPDATE SERV_MED_EXAMEN_NO_ACUDIO SET ESTADO = 'ATENDIDO', ATENDIDO_AT = SYSTIMESTAMP,"
                + " ATENDIDO_POR = ? WHERE NSS = ? AND ESTADO = 'VIGENTE' AND (ORIGEN = 'DIRECTO' OR SOLICITUD_ID IN"
                + " (SELECT ID FROM SERV_MED_EXAMEN_SOLICITUD WHERE ESTATUS IN ('PENDIENTE','EN_CAPTURA')))", usuario, nss);
    }
}
