package com.onest.app.catalog.exameninicial.web;

import com.onest.app.integration.ocr.SolicitudExamen;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

/**
 * Excel de la bandeja de examenes iniciales (8-dic-2026, SM: «cuántos no se hicieron»).
 * Hoja «Exámenes»: un renglon por examen, con los filtros arriba. Hoja «Resumen»: cuantos hay por estatus.
 * Fechas como texto dd/MM/yyyy (asi se ven igual que en la pantalla, sin depender del formato regional de Excel).
 */
final class BandejaExcel {

    private static final DateTimeFormatter DIA = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter DIA_HORA = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    private static final String[] COLUMNAS = {
        "NSS", "Nombre", "Origen", "Referencia OCR", "Puesto", "Cuenta", "Cita", "Recibido", "Estatus",
        "Caduca", "Atiende", "Atiende desde", "Dictamen", "Fecha del examen", "Motivo de cancelación", "Cancelado el",
        // 8-dic-2026: hora en que el candidato se presento (boton «Llegó») y minutos hasta que lo atendieron
        "Llegó", "Minutos de espera (llegada → atención)",
        // 9-dic-2026: aviso «No acudió» vigente (si despues llego y se abrio el examen, ya no sale: queda en Auditoria)
        "No acudió (avisado)", "Motivo no acudió", "Observaciones no acudió"
    };

    private BandejaExcel() {
    }

    static byte[] generar(List<SolicitudExamen> lista, String filtros, Map<Long, com.onest.app.integration.ocr.Llegada> llegadas,
                          Map<Long, com.onest.app.integration.ocr.NoAcudio> noAcudio) {
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            CellStyle titulo = wb.createCellStyle();
            Font ft = wb.createFont();
            ft.setBold(true);
            ft.setFontHeightInPoints((short) 13);
            titulo.setFont(ft);

            CellStyle encabezado = wb.createCellStyle();
            Font fe = wb.createFont();
            fe.setBold(true);
            fe.setColor(IndexedColors.WHITE.getIndex());
            encabezado.setFont(fe);
            encabezado.setFillForegroundColor(IndexedColors.DARK_BLUE.getIndex());
            encabezado.setFillPattern(FillPatternType.SOLID_FOREGROUND);

            CellStyle negrita = wb.createCellStyle();
            Font fn = wb.createFont();
            fn.setBold(true);
            negrita.setFont(fn);

            String generado = LocalDateTime.now(ZoneId.of("America/Mexico_City")).format(DIA_HORA);

            // ---- Hoja 1: detalle
            Sheet s = wb.createSheet("Exámenes");
            texto(s.createRow(0), 0, "Bandeja de exámenes iniciales").setCellStyle(titulo);
            texto(s.createRow(1), 0, "Filtros: " + filtros);
            texto(s.createRow(2), 0, "Generado: " + generado + " · " + lista.size() + " examen(es)");
            Row h = s.createRow(4);
            for (int i = 0; i < COLUMNAS.length; i++) {
                texto(h, i, COLUMNAS[i]).setCellStyle(encabezado);
            }
            int r = 5;
            int conEspera = 0;
            long sumaEspera = 0;
            Map<String, Long> porMotivo = new java.util.TreeMap<>();
            for (SolicitudExamen x : lista) {
                Row row = s.createRow(r++);
                boolean directo = "DIRECTO".equals(x.origen());
                texto(row, 0, x.nss());
                texto(row, 1, x.nombreCompleto());
                texto(row, 2, directo ? "Directo" : "OCR");
                texto(row, 3, directo ? "" : x.referencia());
                texto(row, 4, x.puestoSolicitado());
                texto(row, 5, x.cuenta());
                texto(row, 6, f(x.fechaCita()));
                texto(row, 7, f(x.createdAt()));
                texto(row, 8, estatus(x.estatus()));
                texto(row, 9, SolicitudExamen.PENDIENTE.equals(x.estatus()) ? f(x.caduca()) : "");
                texto(row, 10, x.atendidoPor());
                texto(row, 11, f(x.atendidoAt()));
                // igual que la pantalla: el dictamen solo cuenta ya finalizado
                texto(row, 12, SolicitudExamen.FINALIZADO.equals(x.estatus()) ? dictamen(x.dictamen()) : "");
                texto(row, 13, f(x.fechaExamen()));
                texto(row, 14, SolicitudExamen.CANCELADO.equals(x.estatus()) ? x.motivoCancel() : "");
                texto(row, 15, f(x.canceladoAt()));
                com.onest.app.integration.ocr.Llegada ll = llegadas.get(x.id());
                if (ll != null && ll.marcada()) {
                    texto(row, 16, f(ll.llegadaAt()) + (ll.corregida() ? " (corregida)" : ""));
                    Long min = ll.minutosHasta(x.atendidoAt());
                    if (min != null) {
                        row.createCell(17).setCellValue(min);
                        conEspera++;
                        sumaEspera += min;
                    }
                }
                com.onest.app.integration.ocr.NoAcudio na = noAcudio.get(x.id());
                if (na != null) {
                    texto(row, 18, f(na.avisadoAt()));
                    texto(row, 19, na.motivo());
                    texto(row, 20, na.observaciones());
                    porMotivo.merge(na.motivo() == null ? "Sin motivo" : na.motivo(), 1L, Long::sum);
                }
            }
            int[] anchos = {13, 34, 9, 34, 26, 22, 11, 17, 13, 11, 14, 17, 22, 17, 30, 17, 22, 16, 17, 20, 36};
            for (int i = 0; i < anchos.length; i++) {
                s.setColumnWidth(i, anchos[i] * 256);
            }
            s.createFreezePane(0, 5);
            if (!lista.isEmpty()) {
                s.setAutoFilter(new CellRangeAddress(4, r - 1, 0, COLUMNAS.length - 1));
            }

            // ---- Hoja 2: cuantos por estatus (lo que pregunto SM)
            Sheet res = wb.createSheet("Resumen");
            texto(res.createRow(0), 0, "Resumen por estatus").setCellStyle(titulo);
            texto(res.createRow(1), 0, "Filtros: " + filtros);
            Row he = res.createRow(3);
            texto(he, 0, "Estatus").setCellStyle(encabezado);
            texto(he, 1, "Exámenes").setCellStyle(encabezado);
            Map<String, Long> cuenta = new LinkedHashMap<>();
            for (String e : List.of(SolicitudExamen.PENDIENTE, SolicitudExamen.EN_CAPTURA, SolicitudExamen.FINALIZADO,
                    SolicitudExamen.CANCELADO)) {
                cuenta.put(e, 0L);
            }
            for (SolicitudExamen x : lista) {
                cuenta.merge(x.estatus() == null ? "SIN ESTATUS" : x.estatus(), 1L, Long::sum);
            }
            int rr = 4;
            for (Map.Entry<String, Long> e : cuenta.entrySet()) {
                Row row = res.createRow(rr++);
                texto(row, 0, estatus(e.getKey()));
                row.createCell(1).setCellValue(e.getValue());
            }
            Row tot = res.createRow(rr);
            texto(tot, 0, "Total").setCellStyle(negrita);
            tot.createCell(1).setCellValue(lista.size());
            tot.getCell(1).setCellStyle(negrita);
            // 8-dic-2026: espera desde que el candidato llego (solo los que tienen «Llegó» y ya se atendieron)
            Row esp = res.createRow(rr + 2);
            texto(esp, 0, "Espera promedio (llegada → atención)").setCellStyle(negrita);
            texto(esp, 1, conEspera == 0 ? "sin datos"
                    : Math.round((double) sumaEspera / conEspera) + " min (" + conEspera + " examen" + (conEspera == 1 ? "" : "es") + ")");
            // 9-dic-2026: no acudieron, por motivo (tema de RH, no medico)
            Row hm = res.createRow(rr + 4);
            texto(hm, 0, "No acudió, por motivo").setCellStyle(encabezado);
            texto(hm, 1, "Exámenes").setCellStyle(encabezado);
            int rm = rr + 5;
            if (porMotivo.isEmpty()) {
                texto(res.createRow(rm++), 0, "Ninguno");
            }
            long totMotivo = 0;
            for (Map.Entry<String, Long> e : porMotivo.entrySet()) {
                Row row = res.createRow(rm++);
                texto(row, 0, e.getKey());
                row.createCell(1).setCellValue(e.getValue());
                totMotivo += e.getValue();
            }
            if (!porMotivo.isEmpty()) {
                Row tm = res.createRow(rm++);
                texto(tm, 0, "Total no acudió").setCellStyle(negrita);
                tm.createCell(1).setCellValue(totMotivo);
                tm.getCell(1).setCellStyle(negrita);
            }
            texto(res.createRow(rm + 1), 0,
                    "Pendiente: la solicitud llegó y nadie la ha abierto (o se avisó «No acudió») · En captura: abierto sin finalizar · Cancelado: OCR lo cerró o caducó.");
            texto(res.createRow(rm + 2), 0,
                    "La espera se cuenta desde que Servicio Médico marcó «Llegó» hasta la hora de «Atiende» (si alguien usó «Tomar», es la hora en que lo tomó).");
            res.setColumnWidth(0, 36 * 256);
            res.setColumnWidth(1, 22 * 256);

            wb.write(out);
            return out.toByteArray();
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    private static org.apache.poi.ss.usermodel.Cell texto(Row row, int col, String v) {
        org.apache.poi.ss.usermodel.Cell c = row.createCell(col);
        c.setCellValue(v == null ? "" : v);
        return c;
    }

    private static String f(LocalDate d) {
        return d == null ? "" : d.format(DIA);
    }

    private static String f(LocalDateTime d) {
        return d == null ? "" : d.format(DIA_HORA);
    }

    private static String estatus(String e) {
        if (e == null) {
            return "";
        }
        return switch (e) {
            case SolicitudExamen.PENDIENTE -> "Pendiente";
            case SolicitudExamen.EN_CAPTURA -> "En captura";
            case SolicitudExamen.FINALIZADO -> "Finalizado";
            case SolicitudExamen.CANCELADO -> "Cancelado";
            default -> e;
        };
    }

    private static String dictamen(String d) {
        if (d == null || d.isBlank()) {
            return "";
        }
        String t = d.replace('_', ' ').toLowerCase(java.util.Locale.ROOT);
        return Character.toUpperCase(t.charAt(0)) + t.substring(1);
    }
}
