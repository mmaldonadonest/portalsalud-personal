package com.onest.app.catalog.file.web;

import com.onest.app.audit.web.Auditado;
import com.onest.app.catalog.dashboard.repository.VistaExamenRepository;
import com.onest.app.catalog.examen.repository.ExamenHistoricoRepository;
import com.onest.app.catalog.file.service.FileStoreService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

/**
 * Upload/download de adjuntos del expediente.
 * Reemplaza uploadFile.php (subida) y downloadPDFCons (descarga base64) del legacy.
 * Modelo acordado: metadatos en BD (SERV_MED_FS_FILE) + binario en filesystem
 * (portal.files.root); el binario NO se guarda en base de datos.
 */
@Controller
public class FileStoreController {

    private static final Logger log = LoggerFactory.getLogger(FileStoreController.class);

    private final FileStoreService fileStoreService;
    // Solo existe con portal.historico.fuente=VISTA: Historico E.M. muestra tambien los examenes del Excel
    private final ObjectProvider<VistaExamenRepository> vistaExamenes;
    // 4-nov-2026: los examenes guardados en el portal tambien van en Historico E.M. (antes no se veian)
    private final ExamenHistoricoRepository examenesPortal;
    // C-007 (18-nov-2026): el Pretest tambien va en Historico E.M.
    private final com.onest.app.catalog.pretest.service.PretestService pretests;
    private final com.onest.app.catalog.file.service.NomenclaturaService nomenclatura;
    private final com.onest.app.catalog.examen.service.ExamenPdfService examenPdf;

    public FileStoreController(FileStoreService fileStoreService,
                               ObjectProvider<VistaExamenRepository> vistaExamenes,
                               ExamenHistoricoRepository examenesPortal,
                               com.onest.app.catalog.pretest.service.PretestService pretests,
                               com.onest.app.catalog.file.service.NomenclaturaService nomenclatura,
                               com.onest.app.catalog.examen.service.ExamenPdfService examenPdf) {
        this.fileStoreService = fileStoreService;
        this.vistaExamenes = vistaExamenes;
        this.examenesPortal = examenesPortal;
        this.pretests = pretests;
        this.nomenclatura = nomenclatura;
        this.examenPdf = examenPdf;
    }

    /**
     * Prefijo de la nomenclatura de SM por tipo de archivo del expediente: C-058 estudios de laboratorio (EST),
     * C-059 documentos medicos externos del IMSS o particulares, que van en Notas medicas (DM, P-034).
     */
    static final java.util.Map<String, String> PREFIJOS = java.util.Map.of(
            "laboratorio", "EST",
            "nota_medica", "DM");
    private static final java.time.ZoneId ZONA = java.time.ZoneId.of("America/Mexico_City");

    /** Fecha del documento obligatoria con nomenclatura: no futura y desde el año 2000. */
    static java.time.LocalDate fechaDocumento(String iso) {
        if (iso == null || iso.isBlank()) {
            throw new IllegalArgumentException("Captura la fecha del documento: de ella sale el nombre del archivo.");
        }
        java.time.LocalDate f;
        try {
            f = java.time.LocalDate.parse(iso.trim());
        } catch (java.time.format.DateTimeParseException ex) {
            throw new IllegalArgumentException("La fecha del documento no es válida.");
        }
        if (f.isAfter(java.time.LocalDate.now(ZONA)) || f.getYear() < 2000) {
            throw new IllegalArgumentException("Revisa la fecha del documento: no puede ser futura ni anterior al 2000.");
        }
        return f;
    }

    /** Sube uno o mas PDF asociados a una consulta (relacion = idArchivoRel). */
    @PostMapping(path = "/api/nss/consulta/file", produces = "text/plain;charset=UTF-8")
    @ResponseBody
    // "Archivos del expediente" y no "Consultas" (16-oct-2026): este alta la usan tambien Laboratorio,
    // Historico E.M. y las notas; la relacion (tipo o id de consulta) va en el detalle
    @Auditado(modulo = "Archivos del expediente", accion = "create", entidad = "Archivo adjunto", registro = "nss", detalle = {"relacion"})
    public String upload(
            @RequestParam("file") MultipartFile[] file,
            @RequestParam("nss") String nss,
            @RequestParam("relacion") String relacion,
            @RequestParam(name = "fechaDocumento", required = false) String fechaDocumento) {
        try {
            String prefijo = relacion == null ? null : PREFIJOS.get(relacion.trim());
            if (prefijo == null) {
                // C-057: el registro dejo apartado su nombre al guardarse (incapacidad: INCAP-MES-AAAA-INICIALES-I)
                java.util.Optional<String> apartado = java.util.Optional.empty();
                try {
                    apartado = nomenclatura.nombreApartado(nss, relacion);
                } catch (org.springframework.dao.DataAccessException ex) {
                    log.warn("[archivos] sin nombre apartado para {}: {}", relacion, ex.getMessage());
                }
                if (apartado.isEmpty()) {
                    int n = fileStoreService.store(file, nss, relacion);
                    return n + " archivo(s) adjuntado(s).";
                }
                var existentesRel = fileStoreService.listByRelacion(relacion.trim()).stream()
                        .map(com.onest.app.catalog.file.dto.MedFileMeta::name).toList();
                var nombresRel = com.onest.app.catalog.file.service.NomenclaturaService.nombres(
                        apartado.get(), FileStoreService.extensiones(file), existentesRel);
                int n = fileStoreService.store(file, nss == null ? "" : nss.trim(), relacion, nombresRel);
                return n + " archivo(s) adjuntado(s) como " + String.join(", ", nombresRel.subList(0, Math.min(n, nombresRel.size()))) + ".";
            }
            // C-058 / C-059: PREFIJO-MES-AAAA-INICIALES con la fecha del documento; todos PDF en estos tipos
            String n0 = nss == null ? "" : nss.trim();
            String base = nomenclatura.base(prefijo, fechaDocumento(fechaDocumento), n0);
            var existentes = fileStoreService.listByNssAndType(n0, relacion.trim()).stream()
                    .map(com.onest.app.catalog.file.dto.MedFileMeta::name).toList();
            var nombres = com.onest.app.catalog.file.service.NomenclaturaService.nombres(
                    base, "pdf", FileStoreService.cuantos(file), existentes);
            int n = fileStoreService.store(file, n0, relacion, nombres);
            return n + " archivo(s) adjuntado(s) como " + String.join(", ", nombres.subList(0, Math.min(n, nombres.size()))) + ".";
        } catch (IllegalArgumentException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, ex.getMessage(), ex);
        }
    }

    /**
     * Descarga/visualiza un adjunto por id. El NSS del expediente abierto es obligatorio y debe ser
     * el dueño del archivo; si no lo es se responde 404, igual que si no existiera (no revela ids).
     */
    @GetMapping("/api/nss/consulta/file/{id}")
    public ResponseEntity<byte[]> download(@PathVariable long id, @RequestParam("nss") String nss) {
        return fileStoreService.get(id, nss)
                .map(f -> ResponseEntity.ok()
                        .contentType(parseMime(f.mimeType()))
                        .header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=\"" + safe(f.name()) + "\"")
                        .body(f.content()))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    // Tipos de archivo de expediente por NSS (Laboratorio U03 + Historico/Notas U06).
    private static final java.util.Map<String, String> TIPOS = java.util.Map.of(
            "laboratorio", "Estudios de laboratorio",
            "examen_medico", "Histórico de examen médico",
            "nota_medica", "Notas médicas",
            "nota_incapacidad", "Notas de incapacidad");

    /**
     * Vista generica de archivos por NSS y tipo (subir + listar + borrar).
     * Cubre Laboratorio (id 2), Historico E.M (id 3), Nota medica (id 4), Nota incapacidad (id 5).
     */
    @PostMapping(
            path = "/api/nss/archivos",
            consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE,
            produces = MediaType.TEXT_HTML_VALUE)
    public String archivos(@RequestParam("data") String data, @RequestParam("tipo") String tipo, Model model) {
        if (!TIPOS.containsKey(tipo)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Tipo de archivo no permitido: " + tipo);
        }
        String nss = data == null ? "" : data.trim();
        model.addAttribute("nss", nss);
        model.addAttribute("tipo", tipo);
        model.addAttribute("titulo", TIPOS.get(tipo));
        java.util.List<com.onest.app.catalog.file.dto.MedFileMeta> files = fileStoreService.listByNssAndType(nss, tipo);
        model.addAttribute("files", files);
        if ("examen_medico".equals(tipo)) {
            model.addAttribute("historial", historialExamenes(nss, files, model));
        }
        return "fragments/archivos :: view";
    }

    // Origen de cada renglon del historial de Historico E.M. (data-origen en la tabla)
    static final String ORIGEN_MANO = "MANO";
    static final String ORIGEN_PORTAL = "PORTAL";
    static final String ORIGEN_EXCEL = "EXCEL";
    static final String ORIGEN_PRETEST = "PRETEST";

    private static final java.util.Map<String, String> TIPO_PORTAL = java.util.Map.of(
            "1", "Admisión", "2", "Periódico", "3", "Cambio de puesto", "4", "Post incapacidad", "5", "Especial",
            "6", "Egreso", "7", "Inicial mantenimiento", "8", "Periódico mantenimiento");
    private static final java.util.Map<String, String> TIPO_EXCEL = java.util.Map.of(
            "NUEVO_INGRESO", "Nuevo ingreso", "PERIODICO", "Periódico", "POS_INCAPACIDAD", "Post incapacidad");
    private static final java.util.Map<String, String> DICTAMEN = java.util.Map.of(
            "APTO", "Apto", "APTO_CONDICIONADO", "Apto condicionado", "APTO_RESTRINGIDO", "Apto restringido",
            "NO_APTO", "No apto");

    /**
     * Un renglon del historial. archivoId solo en los subidos a mano (descargar/borrar); pdfPortal solo en
     * el examen del portal mas reciente. fecha puede ser null (Excel sin fecha): esos van al final.
     */
    public record HistorialItem(java.time.LocalDateTime fecha, boolean conHora, String origen, String examen,
                                String dictamen, String detalle, Long archivoId, String archivoNombre,
                                boolean pdfPortal, int versiones, boolean versionAnterior) {
        public HistorialItem(java.time.LocalDateTime fecha, boolean conHora, String origen, String examen,
                             String dictamen, String detalle, Long archivoId, String archivoNombre, boolean pdfPortal) {
            this(fecha, conHora, origen, examen, dictamen, detalle, archivoId, archivoNombre, pdfPortal, 0, false);
        }
    }

    /**
     * 4-nov-2026: Historico E.M. junta en UNA lista, por fecha, lo que antes eran tres tarjetas: PDF subidos a
     * mano, examenes guardados en el portal (SERV_MED_EXAMEN_HISTORICO) y examenes del Excel (vista, solo con
     * portal.historico.fuente=VISTA). Si una fuente falla, las otras se ven igual y se avisa cual falto.
     *
     * <p>Portal: uno por dia (el ultimo): cada guardado con dictamen deja una fila y el mismo examen se guarda
     * varias veces el mismo dia (mismo criterio que la vista SERV_MED_V_EXAMEN). Solo el mas reciente tiene PDF:
     * el impreso se arma con los datos vigentes, que son los del ultimo guardado. Cuando Servicio Medico pase la
     * nomenclatura, el PDF de cada examen se guardara como archivo.
     */
    private java.util.List<HistorialItem> historialExamenes(String nss, java.util.List<com.onest.app.catalog.file.dto.MedFileMeta> files,
                                                            Model model) {
        java.util.List<HistorialItem> items = new java.util.ArrayList<>();
        for (com.onest.app.catalog.file.dto.MedFileMeta f : files) {
            String tam = f.sizeBytes() == null ? null : String.format(java.util.Locale.US, "%,d KB", f.sizeBytes() / 1024);
            items.add(new HistorialItem(f.dateUpload(), true, ORIGEN_MANO, f.name(), null, tam, f.id(), f.name(), false));
        }
        if (nss.isEmpty()) {
            return items;
        }
        java.util.List<String> faltan = new java.util.ArrayList<>();
        java.util.List<HistorialItem> anterioresInicial = new java.util.ArrayList<>();
        try {
            // 15-dic-2026 (SM, opcion A): uno por dia POR TIPO de examen. Antes era uno por dia a secas y, si el mismo
            // dia habia varios tipos (periodico, post incapacidad... y el EMNI al final), solo se veia el ultimo.
            java.util.Map<String, ExamenHistoricoRepository.Registro> porDia = new java.util.LinkedHashMap<>();
            for (ExamenHistoricoRepository.Registro r : examenesPortal.listar(nss, 500)) {
                String clave = r.fechaExamen().toLocalDate() + "|" + r.origen() + "|"
                        + (r.tipoExamen() == null ? "" : r.tipoExamen().trim());
                porDia.putIfAbsent(clave, r); // viene ordenado: el primero de cada dia y tipo es el ultimo guardado
            }
            // C-008: PDF guardado de cada examen (desde el 19-nov-2026); si la consulta falla, el historial sigue sin el
            java.util.Map<Long, com.onest.app.catalog.file.repository.FsFileRepository.ConTipo> pdfs = java.util.Map.of();
            try {
                pdfs = examenPdf.pdfsPorExamen(nss);
            } catch (DataAccessException ex) {
                log.warn("[expediente] sin PDF guardados de examenes: {}", ex.getMessage());
            }
            // 10-dic-2026: el EMNI es uno por NSS; si se modifica otro dia, cada cierre deja su fila y en la lista
            // parecian examenes distintos. Solo se lista el vigente (el mas reciente); los anteriores se conservan
            // para auditoria y se ven, con su PDF, desde «Ver versiones anteriores» del vigente
            long inicialesTotal = porDia.values().stream()
                    .filter(r -> ExamenHistoricoRepository.ORIGEN_INICIAL.equals(r.origen())).count();
            boolean primero = true;
            boolean inicialVisto = false;
            for (ExamenHistoricoRepository.Registro r : porDia.values()) {
                boolean inicial = ExamenHistoricoRepository.ORIGEN_INICIAL.equals(r.origen());
                String tipoEx = r.tipoExamen() == null ? null : TIPO_PORTAL.getOrDefault(r.tipoExamen().trim(), r.tipoExamen());
                String examen = (tipoEx == null ? "Examen médico" : tipoEx) + (inicial ? " (examen inicial)" : "");
                String detalle = r.usuario() == null || r.usuario().isBlank() ? null : "Capturó " + r.usuario();
                var pdf = pdfs.get(r.id());
                Long pdfId = pdf == null ? null : pdf.meta().id();
                String pdfNombre = pdf == null ? null : pdf.meta().name();
                if (inicial && inicialVisto) {
                    anterioresInicial.add(new HistorialItem(r.fechaExamen(), true, ORIGEN_PORTAL, examen + " · versión anterior",
                            dictamen(r.dictamen()), detalle == null ? "Reemplazada por la versión vigente" : detalle + " · Reemplazada por la versión vigente",
                            pdfId, pdfNombre, false, 0, true));
                    continue;
                }
                int versiones = inicial ? (int) (inicialesTotal - 1) : 0;
                inicialVisto |= inicial;
                items.add(new HistorialItem(r.fechaExamen(), true, ORIGEN_PORTAL, examen, dictamen(r.dictamen()), detalle,
                        pdfId, pdfNombre, primero, versiones, false));
                primero = false;
            }
        } catch (DataAccessException ex) {
            log.warn("[expediente] examenes del portal no disponibles para el NSS: {}", ex.getMessage());
            faltan.add("los exámenes capturados en el portal");
        }
        // C-007: cada Pretest guardado desde el 18-nov deja su copia; de antes solo se conoce el ultimo. El impreso
        // sale con las respuestas vigentes, asi que solo el mas reciente lleva el boton
        try {
            // C-008: PDF guardado de cada Pretest (PRTS-...), ligado por el sello de su copia
            java.util.Map<String, com.onest.app.catalog.file.repository.FsFileRepository.ConTipo> pdfsPretest = java.util.Map.of();
            try {
                pdfsPretest = examenPdf.pdfsPorPretest(nss);
            } catch (DataAccessException ex) {
                log.warn("[expediente] sin PDF guardados de Pretest: {}", ex.getMessage());
            }
            boolean primero = true;
            for (com.onest.app.catalog.pretest.service.PretestService.Historial p : pretests.historial(nss)) {
                String detalle = p.resumen()
                        + (p.usuario() == null || p.usuario().isBlank() ? "" : " · Capturó " + p.usuario())
                        + (p.legado() ? " · Solo se conserva el último Pretest de antes del 18-nov-2026" : "");
                var pdf = p.legado() || p.fecha() == null ? null
                        : pdfsPretest.get(com.onest.app.catalog.pretest.service.PretestService.sello(p.fecha()));
                items.add(new HistorialItem(p.fecha(), true, ORIGEN_PRETEST, "Pretest", null, detalle,
                        pdf == null ? null : pdf.meta().id(), pdf == null ? null : pdf.meta().name(), primero));
                primero = false;
            }
        } catch (DataAccessException ex) {
            log.warn("[expediente] pretest no disponible para el NSS: {}", ex.getMessage());
            faltan.add("los Pretest");
        }
        VistaExamenRepository vista = vistaExamenes.getIfAvailable();
        if (vista != null) {
            try {
                for (VistaExamenRepository.Historico h : vista.historicoPorNss(nss)) {
                    String examen = h.tipo() == null ? "Examen" : TIPO_EXCEL.getOrDefault(h.tipo(), h.tipo());
                    if (h.tipoExamen() != null && !h.tipoExamen().isBlank()) {
                        examen += " (" + h.tipoExamen().trim() + ")";
                    }
                    String detalle = java.util.stream.Stream.of(h.diagnostico(), h.predio())
                            .filter(s -> s != null && !s.isBlank()).map(String::trim)
                            .collect(java.util.stream.Collectors.joining(" · "));
                    items.add(new HistorialItem(h.fecha() == null ? null : h.fecha().atStartOfDay(), false, ORIGEN_EXCEL,
                            examen, dictamen(h.dictamen()), detalle.isEmpty() ? null : detalle, null, null, false));
                }
            } catch (DataAccessException ex) {
                log.warn("[expediente] historico de examenes no disponible para el NSS: {}", ex.getMessage());
                faltan.add("el histórico de Excel");
            }
        }
        model.addAttribute("historialFaltan", faltan);
        model.addAttribute("conExcel", vista != null);
        items.sort(java.util.Comparator.comparing(HistorialItem::fecha,
                java.util.Comparator.nullsLast(java.util.Comparator.reverseOrder())));
        // Las versiones anteriores del EMNI van justo debajo del vigente (ocultas hasta que se pidan), no en su fecha
        if (!anterioresInicial.isEmpty()) {
            for (int i = 0; i < items.size(); i++) {
                if (items.get(i).versiones() > 0) {
                    items.addAll(i + 1, anterioresInicial);
                    break;
                }
            }
        }
        return items;
    }

    private static String dictamen(String d) {
        if (d == null || d.isBlank()) {
            return null;
        }
        return DICTAMEN.getOrDefault(d.trim().toUpperCase(java.util.Locale.ROOT), d.trim());
    }

    /** Borra un adjunto por id (erasedocksLAB del legacy). */
    @PostMapping(path = "/api/nss/consulta/file/{id}/delete", produces = "text/plain;charset=UTF-8")
    @ResponseBody
    @Auditado(modulo = "Archivos del expediente", accion = "delete", entidad = "Archivo adjunto", registro = "id")
    public String delete(@PathVariable long id, @RequestParam("nss") String nss) {
        if (!fileStoreService.delete(id, nss)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "no encontrado");
        }
        return "eliminado";
    }

    private static MediaType parseMime(String mime) {
        try {
            return mime == null || mime.isBlank() ? MediaType.APPLICATION_PDF : MediaType.parseMediaType(mime);
        } catch (RuntimeException ex) {
            return MediaType.APPLICATION_PDF;
        }
    }

    private static String safe(String name) {
        return name == null ? "archivo.pdf" : name.replace("\"", "");
    }
}
