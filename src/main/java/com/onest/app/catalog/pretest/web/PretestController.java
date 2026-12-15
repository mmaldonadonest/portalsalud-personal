package com.onest.app.catalog.pretest.web;

import com.onest.app.audit.web.Auditado;
import com.onest.app.catalog.expediente.service.DocumentoImpresoService;
import com.onest.app.catalog.nss.service.NssSearchService;
import com.onest.app.catalog.pretest.service.PretestService;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.server.ResponseStatusException;

/**
 * Pre-Test (U03, id 11). Replica pretest.php (form pre-cargado) y savePretest.php (guardado).
 */
@Controller
@RequestMapping("/api/nss")
public class PretestController {

    private final PretestService pretestService;
    private final NssSearchService nssSearchService;
    private final com.onest.app.catalog.formato.service.FormatosImpresosService formatos;

    private final com.onest.app.catalog.examen.service.ExamenPdfService examenPdf;
    private final com.onest.app.catalog.formato.service.HtmlPdfService htmlPdf;
    private final org.thymeleaf.spring6.SpringTemplateEngine templateEngine;

    public PretestController(PretestService pretestService, NssSearchService nssSearchService,
                             com.onest.app.catalog.formato.service.FormatosImpresosService formatos,
                             com.onest.app.catalog.examen.service.ExamenPdfService examenPdf,
                             com.onest.app.catalog.formato.service.HtmlPdfService htmlPdf,
                             org.thymeleaf.spring6.SpringTemplateEngine templateEngine) {
        this.examenPdf = examenPdf;
        this.htmlPdf = htmlPdf;
        this.templateEngine = templateEngine;
        this.formatos = formatos;
        this.pretestService = pretestService;
        this.nssSearchService = nssSearchService;
    }

    @PostMapping(
            path = "/pretest",
            consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE,
            produces = MediaType.TEXT_HTML_VALUE)
    public String form(@RequestParam("data") String data, Model model) {
        try {
            model.addAttribute("nss", data == null ? "" : data.trim());
            model.addAttribute("p", pretestService.load(data));
            // El boton Imprimir lee lo GUARDADO, no lo que esta en pantalla: se muestra la fecha
            // de la ultima version y se deshabilita si nunca se ha guardado.
            model.addAttribute("ultimoGuardado", fechaCorta(pretestService.ultimoGuardado(data)));
            return "fragments/pretest-form :: form";
        } catch (IllegalArgumentException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, ex.getMessage(), ex);
        }
    }

    /**
     * Documento imprimible del Pre-Test (declaracion firmada del trabajador). Datos de SERV_MED_TAG
     * + ficha del empleado; el PDF lo genera el navegador; {@code auto=1} abre el dialogo al
     * cargar. Ver docs/plan-impresion-pretest-incapacidad-consulta.md.
     */
    @GetMapping(path = "/pretest/imprimir", produces = MediaType.TEXT_HTML_VALUE)
    @Auditado(modulo = "Pretest", accion = "export", entidad = "Pre-Test impreso", registro = "nss")
    public String imprimir(@RequestParam("nss") String nss,
                           @RequestParam(name = "auto", required = false) String auto, Model model) {
        return armarImpreso(nss, auto, model);
    }

    /**
     * C-008 (P-006, SM 18-nov-2026): deja el PDF del Pretest recien guardado en Historico E.M. como
     * PRTS-MES-AAAA-INICIALES.pdf. Lo llama el navegador despues de un guardado correcto; si ya tiene PDF no hace
     * nada. Si el PDF falla el Pretest ya quedo guardado.
     */
    @PostMapping(path = "/pretest/archivar-pdf", produces = "text/plain;charset=UTF-8")
    @ResponseBody
    @Auditado(modulo = "Pretest", accion = "create", entidad = "PDF del Pretest en Historico E.M.", registro = "nss")
    public String archivarPdf(@RequestParam("nss") String nss,
                              jakarta.servlet.http.HttpServletRequest request, jakarta.servlet.http.HttpServletResponse response) {
        String n = nss == null ? "" : nss.trim();
        try {
            PretestService.Historial ultimo = pretestService.historial(n).stream()
                    .filter(h -> !h.legado() && h.fecha() != null)
                    .findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("No hay Pretest guardado."));
            return examenPdf.archivar(n, com.onest.app.catalog.examen.service.ExamenPdfService.TIPO_ARCHIVO_PRETEST,
                    // Historico E.M. muestra CADA Pretest guardado (no uno por dia como los examenes): ninguno se
                    // reemplaza, cada copia conserva su PDF
                    PretestService.sello(ultimo.fecha()), ultimo.fecha().toLocalDate(), sello -> null,
                    com.onest.app.catalog.examen.service.ExamenPdfService.PREFIJO_PRETEST, () -> {
                        org.springframework.ui.ExtendedModelMap model = new org.springframework.ui.ExtendedModelMap();
                        String plantilla = armarImpreso(n, null, model);
                        model.addAttribute("pdf", true);
                        var exchange = org.thymeleaf.web.servlet.JakartaServletWebApplication
                                .buildApplication(request.getServletContext()).buildExchange(request, response);
                        String html = templateEngine.process(plantilla,
                                new org.thymeleaf.context.WebContext(exchange, java.util.Locale.of("es", "MX"), model));
                        return htmlPdf.pdf(html, null);
                    });
        } catch (IllegalArgumentException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, ex.getMessage(), ex);
        }
    }

    private String armarImpreso(String nss, String auto, Model model) {
        String nssLimpio = nss == null ? "" : nss.trim();
        if (nssLimpio.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "nss es obligatorio");
        }
        Map<String, String> crudo = pretestService.load(nssLimpio);
        LocalDateTime guardado = pretestService.ultimoGuardado(nssLimpio);
        model.addAttribute("ultimoGuardado", fechaCorta(guardado));
        model.addAttribute("sinDatos", guardado == null);
        Map<String, String> p = new HashMap<>();
        crudo.forEach((k, v) -> p.put(k, DocumentoImpresoService.texto(v)));
        Map<String, String> respuestas = new HashMap<>();
        Map<String, String> observaciones = new HashMap<>();
        for (PretestService.Pregunta q : PretestService.SALUD) {
            respuestas.put(q.codigo(), DocumentoImpresoService.siNo(crudo.get(q.codigo())));
            observaciones.put(q.codigo(), DocumentoImpresoService.texto(crudo.get(q.codigo() + "OBS")));
        }
        for (PretestService.Pregunta q : PretestService.SINTOMAS) {
            respuestas.put(q.codigo(), DocumentoImpresoService.siNo(crudo.get(q.codigo())));
            observaciones.put(q.codigo(), DocumentoImpresoService.texto(crudo.get(q.codigo() + "OBS")));
        }
        String domicilio = String.join(" ", List.of(p.getOrDefault("calleIn", ""), p.getOrDefault("numeroCin", ""),
                p.getOrDefault("coloniaInp", ""), p.getOrDefault("delegOmUn", ""))).replaceAll("\\s+", " ").trim();
        var empleado = DocumentoImpresoService.empleado(nssSearchService, nssLimpio);

        model.addAttribute("nss", nssLimpio);
        model.addAttribute("p", p);
        model.addAttribute("domicilio", domicilio);
        model.addAttribute("salud", PretestService.SALUD);
        model.addAttribute("sintomas", PretestService.SINTOMAS);
        model.addAttribute("respuestas", respuestas);
        model.addAttribute("observaciones", observaciones);
        model.addAttribute("empleado", empleado);
        model.addAttribute("nombreTrabajador", DocumentoImpresoService.nombreCompleto(empleado, nssLimpio));
        model.addAttribute("firmaTrabajador", DocumentoImpresoService.firma(crudo.get("drawdataUrl")));
        model.addAttribute("capturo", DocumentoImpresoService.usuarioActual());
        // firmas (modulo de firmas, 20-oct-2026): el pretest es uno por NSS y se rehace; el documento es
        // NSS + momento del ultimo guardado, asi un pretest nuevo tiene su propio autor
        formatos.aplicarFirmas(model, "PRETEST", registroPretest(nssLimpio, guardado), nssLimpio);
        // 10-dic-2026 (usuario): un Pre-test que solo existe migrado del PHP no tiene fecha real (el sistema viejo
        // no la guardaba; la de la base es la de la migracion, 1-oct-2026): «sin fecha», no una fecha falsa
        LocalDateTime delPortal = guardado == null ? null : pretestService.ultimoGuardadoPortal(nssLimpio);
        model.addAttribute("elaborado", guardado != null && delPortal == null
                ? "sin fecha (migrado del sistema anterior)" : DocumentoImpresoService.elaborado(delPortal));
        model.addAttribute("auto", auto != null && !auto.isBlank() && !"0".equals(auto));
        return "pages/pretest-documento";
    }

    private static String fechaCorta(LocalDateTime t) {
        return t == null ? null : t.format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm"));
    }

    /** Documento del pretest para las firmas: NSS + momento del ultimo guardado (un pretest nuevo, autor nuevo). */
    private static String registroPretest(String nss, LocalDateTime guardado) {
        return "PRETEST:" + nss + ":" + (guardado == null ? "" : guardado.withNano(0));
    }

    @PostMapping(
            path = "/pretest/save",
            consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE,
            produces = "text/plain;charset=UTF-8")
    @ResponseBody
    @Auditado(modulo = "Pretest", accion = "create", entidad = "Pretest", registro = "nss")
    public String save(@RequestParam MultiValueMap<String, String> params) {
        try {
            String nss = params.getFirst("nss");
            Map<String, String> fields = new HashMap<>();
            params.forEach((key, values) -> {
                if (!"nss".equals(key) && !"_csrf".equals(key)) {
                    fields.put(key, (values == null || values.isEmpty()) ? null : values.get(0));
                }
            });
            pretestService.save(nss, fields);
            // quien guarda el pretest es quien lo elaboro (segunda firma del impreso, 21-oct-2026); misma
            // clave que el impreso: NSS + momento del ultimo guardado
            if (nss != null && !nss.isBlank()) {
                formatos.registrarAutor(registroPretest(nss.trim(), pretestService.ultimoGuardado(nss.trim())), nss.trim());
            }
            return "Pre-Test guardado.";
        } catch (IllegalArgumentException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, ex.getMessage(), ex);
        }
    }
}
