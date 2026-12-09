package com.onest.app.integration.ocr;

import java.time.Duration;
import java.time.LocalDateTime;

/**
 * Llegada del candidato a Servicio Medico (8-dic-2026, usuario: «pareciera que no los atendemos»; OCR manda la
 * solicitud mucho antes de que la persona se presente). Columnas LLEGADA_* de SERV_MED_EXAMEN_SOLICITUD
 * (docs/script-prod/solicitud-llegada-8dic.sql). La hora la marca Servicio Medico con el boton «Llegó» de la
 * bandeja; se puede corregir o quitar con motivo, y todo queda en Auditoria.
 */
public record Llegada(long solicitudId, LocalDateTime llegadaAt, String por, LocalDateTime registradaAt,
                      LocalDateTime antes, LocalDateTime quitadaAt) {

    public boolean marcada() {
        return llegadaAt != null;
    }

    /** Se cambio la hora despues de registrarla («corregida (antes 11:20)»). */
    public boolean corregida() {
        return llegadaAt != null && antes != null;
    }

    /** Se quito por error y no se ha vuelto a marcar. */
    public boolean quitada() {
        return llegadaAt == null && quitadaAt != null;
    }

    /**
     * Minutos de la llegada a la atencion (hora de «Atiende»). null si falta alguna de las dos o si el examen se
     * abrio antes de la llegada marcada (no se inventa un tiempo negativo).
     */
    public Long minutosHasta(LocalDateTime atendido) {
        if (llegadaAt == null || atendido == null || atendido.isBefore(llegadaAt)) {
            return null;
        }
        return Duration.between(llegadaAt, atendido).toMinutes();
    }
}
