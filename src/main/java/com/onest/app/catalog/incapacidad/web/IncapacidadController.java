package com.onest.app.catalog.incapacidad.web;

import com.onest.app.audit.web.Auditado;
import com.onest.app.catalog.dashboard.repository.VistaIncapacidadRepository;
import com.onest.app.catalog.expediente.service.DocumentoImpresoService;
import com.onest.app.catalog.file.service.FileStoreService;
import com.onest.app.catalog.incapacidad.service.IncapacidadService;
import com.onest.app.catalog.nss.service.NssSearchService;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.server.ResponseStatusException;

/**
 * Incapacidades (U05): lista (viewArchivoInc -> expedienteShowConsults?type=expedienteIncapacidad)
 * y detalle (showDetailsIncap -> viewIncapDetails.php). Respuesta HTML (fragmentos).
 */
@Controller
@RequestMapping("/api/nss")
public class IncapacidadController {

    private static final Logger log = LoggerFactory.getLogger(IncapacidadController.class);

    private final IncapacidadService incapacidadService;
    private final FileStoreService fileStoreService;
    private final NssSearchService nssSearchService;
    // Solo existe con portal.historico.fuente=VISTA: entonces el expediente muestra tambien lo del Excel
    private final ObjectProvider<VistaIncapacidadRepository> vistaIncapacidades;
    private final com.onest.app.catalog.formato.service.FormatosImpresosService formatos;

    public IncapacidadController(IncapacidadService incapacidadService, FileStoreService fileStoreService,
                                 NssSearchService nssSearchService,
                                 ObjectProvider<VistaIncapacidadRepository> vistaIncapacidades,
                                 com.onest.app.catalog.formato.service.FormatosImpresosService formatos) {
        this.formatos = formatos;
        this.incapacidadService = incapacidadService;
        this.fileStoreService = fileStoreService;
        this.nssSearchService = nssSearchService;
        this.vistaIncapacidades = vistaIncapacidades;
    }

    @PostMapping(
            path = "/incapacidades",
            consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE,
            produces = MediaType.TEXT_HTML_VALUE)
    public String incapacidades(@RequestParam("data") String data, Model model) {
        try {
            String nss = data == null ? "" : data.trim();
            model.addAttribute("incapacidades", incapacidadService.byNss(data));
            model.addAttribute("nss", nss);
            // C-050/C-054: resumen por padecimiento (inicial + subsecuentes)
            model.addAttribute("cadenas", incapacidadService.cadenas(nss));
            agregarHistorico(nss, model);
            return "fragments/incapacidades-list :: table";
        } catch (IllegalArgumentException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, ex.getMessage(), ex);
        }
    }

    /**
     * Histórico del Excel (layout 5 por NSS) para la tarjeta "Histórico Excel" del expediente.
     * Sin el interruptor VISTA no se agrega nada y la pantalla queda como siempre. Si la vista
     * falla, el modulo sigue con lo del portal y la tarjeta avisa: el historico es un complemento,
     * no debe tumbar el expediente.
     */
    private void agregarHistorico(String nss, Model model) {
        VistaIncapacidadRepository vista = vistaIncapacidades.getIfAvailable();
        if (vista == null || nss.isEmpty()) {
            return;
        }
        model.addAttribute("conHistorico", true);
        try {
            model.addAttribute("historico", vista.historicoPorNss(nss));
        } catch (DataAccessException ex) {
            log.warn("[expediente] historico de incapacidades no disponible para el NSS: {}", ex.getMessage());
            model.addAttribute("historico", List.of());
            model.addAttribute("historicoError", true);
        }
        // C-049: si el acumulado falla no se pierde el historico; la tarjeta simplemente no sale
        try {
            model.addAttribute("acumulado", vista.acumuladoPorNss(nss));
        } catch (DataAccessException ex) {
            log.warn("[expediente] acumulado de incapacidades no disponible para el NSS: {}", ex.getMessage());
        }
    }

    @PostMapping(
            path = "/incapacidades/detalle",
            consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE,
            produces = MediaType.TEXT_HTML_VALUE)
    public String detalle(
            @RequestParam("data") String data,
            @RequestParam("serieId") String serieId,
            Model model) {
        try {
            var detalle = incapacidadService.detalle(data, serieId).orElse(null);
            model.addAttribute("detalle", detalle);
            model.addAttribute("nss", data == null ? "" : data.trim());
            model.addAttribute("serieId", serieId);
            model.addAttribute("adjuntos",
                    detalle != null ? fileStoreService.listByRelacion(detalle.urlArchivos()) : List.of());
            return "fragments/incapacidad-detalle :: detalle";
        } catch (IllegalArgumentException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, ex.getMessage(), ex);
        }
    }

    /**
     * Constancia interna imprimible de una incapacidad (no es el documento oficial del IMSS).
     * El PDF lo genera el navegador; {@code auto=1} abre el dialogo al cargar.
     */
    @GetMapping(path = "/incapacidad/imprimir", produces = MediaType.TEXT_HTML_VALUE)
    @Auditado(modulo = "Incapacidades", accion = "export", entidad = "Constancia impresa", registro = "nss")
    public String imprimir(
            @RequestParam("nss") String nss,
            @RequestParam(name = "id", required = false) String id,
            @RequestParam(name = "rel", required = false) String rel,
            @RequestParam(name = "auto", required = false) String auto,
            Model model) {
        String nssLimpio = nss == null ? "" : nss.trim();
        boolean conId = id != null && !id.isBlank();
        if (nssLimpio.isEmpty() || (!conId && (rel == null || rel.isBlank()))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "nss y (id o rel) son obligatorios");
        }
        // id = incapacidad conocida (boton Imprimir del detalle); rel = idArchivoRel del alta
        // recien guardada (el WS no devuelve el ID_CONSULTA que asigno).
        var detalle = (conId ? incapacidadService.detalle(nssLimpio, id.trim())
                : DocumentoImpresoService.porRelacion(
                        incapacidadService.byNss(nssLimpio).stream().map(c -> c.idConsulta()).toList(), rel,
                        i -> incapacidadService.detalle(nssLimpio, i), d -> d.urlArchivos()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No existe la incapacidad " + (conId ? id : rel)));
        var empleado = DocumentoImpresoService.empleado(nssSearchService, nssLimpio);
        model.addAttribute("nss", nssLimpio);
        model.addAttribute("detalle", DocumentoImpresoService.limpio(detalle));
        model.addAttribute("goceSueldo", DocumentoImpresoService.siNo(detalle.goceSueldo()));
        model.addAttribute("adjuntos", detalle.urlArchivos() == null || detalle.urlArchivos().isBlank()
                ? List.of() : fileStoreService.listByRelacion(detalle.urlArchivos()));
        model.addAttribute("empleado", empleado);
        model.addAttribute("nombreTrabajador", DocumentoImpresoService.nombreCompleto(empleado, nssLimpio));
        model.addAttribute("firmaTrabajador", DocumentoImpresoService.firma(detalle.firmaDigital()));
        model.addAttribute("capturo", DocumentoImpresoService.usuarioActual());
        // firmas del medico y de quien elaboro (modulo de firmas, 20-oct-2026)
        formatos.aplicarFirmas(model, "INCAPACIDAD", "INCAPACIDAD:" + detalle.urlArchivos(), nssLimpio);
        model.addAttribute("elaborado", DocumentoImpresoService.elaborado(detalle.fechaConsulta()));
        model.addAttribute("auto", auto != null && !auto.isBlank() && !"0".equals(auto));
        return "pages/incapacidad-documento";
    }

    /** Formulario de alta de incapacidad (ViewIncap -> incapacidades.php). */
    @PostMapping(
            path = "/incapacidades/form",
            consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE,
            produces = MediaType.TEXT_HTML_VALUE)
    public String form(@RequestParam("data") String data, Model model) {
        String nss = data == null ? "" : data.trim();
        model.addAttribute("nss", nss);
        model.addAttribute("idArchivoRel", UUID.randomUUID().toString().replace("-", ""));
        // C-051/C-053: una subsecuente solo puede continuar una cadena sin Alta = Si
        model.addAttribute("abiertas", nss.isEmpty() ? List.of()
                : incapacidadService.cadenas(nss).stream().filter(c -> !c.cerrada()).toList());
        return "fragments/incapacidad-form :: form";
    }

    /** Guarda la incapacidad (incap.php -> addIncapacidad -> /Servcio/incapacidades). */
    @PostMapping(
            path = "/incapacidades/save",
            consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE,
            produces = "text/plain;charset=UTF-8")
    @ResponseBody
    @Auditado(modulo = "Incapacidades", accion = "create", entidad = "Incapacidad", registro = "nss", detalle = {"ramo", "diasAutorizados"})
    public String save(@ModelAttribute IncapacidadAltaForm form) {
        try {
            String proceso = incapacidadService.crearIncapacidad(form);
            // quien captura la incapacidad es quien elaboro su documento (segunda firma)
            if (form.getIdArchivoRel() != null && !form.getIdArchivoRel().isBlank()) {
                formatos.registrarAutor("INCAPACIDAD:" + form.getIdArchivoRel().trim(), form.getNss() == null ? null : form.getNss().trim());
            }
            return (proceso == null || proceso.isBlank()) ? "Incapacidad registrada." : proceso;
        } catch (IllegalArgumentException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, ex.getMessage(), ex);
        }
    }

    /**
     * Reporte administrativo de incapacidades por rango de fechas (todas las NSS, no solo la
     * actual). Equivale a generarExcelIncapa.php -> traerDatosGeneralIncap. No depende del NSS
     * en pantalla; vive bajo /api/nss por consistencia con el resto de los endpoints del modulo.
     */
    @PostMapping(
            path = "/incapacidades/reporte",
            consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE,
            produces = MediaType.TEXT_HTML_VALUE)
    public String reporte(
            @RequestParam("fechaInicial") String fechaInicial,
            @RequestParam("fechaFinal") String fechaFinal,
            Model model) {
        try {
            model.addAttribute("reporte", incapacidadService.reportePorFecha(fechaInicial, fechaFinal));
            model.addAttribute("fechaInicial", fechaInicial);
            model.addAttribute("fechaFinal", fechaFinal);
            return "fragments/incapacidades-reporte :: tabla";
        } catch (IllegalArgumentException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, ex.getMessage(), ex);
        }
    }
}
