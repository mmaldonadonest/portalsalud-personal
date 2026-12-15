package com.onest.app.integration.ocr;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Aviso «No acudió» vigente de un examen de la bandeja (9-dic-2026, SERV_MED_EXAMEN_NO_ACUDIO).
 * {@code bandejaId}: el id con el que la bandeja pinta el renglon (solicitud de OCR = positivo, borrador
 * Directo = negativo).
 */
public record NoAcudio(long id, long bandejaId, String origen, String nss, String motivo, String observaciones,
                       LocalDate caduca, LocalDateTime avisadoAt, String avisadoPor) {

    /** Directo: ya paso su fecha de caducidad (la bandeja lo pinta como cancelado por caducidad). */
    public boolean caducado(LocalDate hoy) {
        return caduca != null && caduca.isBefore(hoy);
    }
}
