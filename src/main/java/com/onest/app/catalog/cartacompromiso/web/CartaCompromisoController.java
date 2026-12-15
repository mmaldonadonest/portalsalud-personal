package com.onest.app.catalog.cartacompromiso.web;

import com.onest.app.audit.web.Auditado;
import com.onest.app.catalog.cartacompromiso.service.CartaCompromisoService;
import com.onest.app.catalog.cartacompromiso.service.CartaCompromisoService.Carta;
import java.security.Principal;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.server.ResponseStatusException;

/**
 * Modulo «Cartas compromiso» (15-dic-2026): lista de cartas FT-SO-25 marcadas «Si», su Fecha de cumplimiento y la
 * verificacion (Cumplio / No cumplio). Acceso por el menu CARTAS_COMPROMISO (ClinicalAccessFilter), que se asigna a
 * medico y enfermero en Administracion > Menus por rol.
 */
@Controller
public class CartaCompromisoController {

    private final CartaCompromisoService service;

    public CartaCompromisoController(CartaCompromisoService service) {
        this.service = service;
    }

    @GetMapping("/cartas-compromiso")
    public String pagina() {
        return "pages/cartas-compromiso";
    }

    @GetMapping(path = "/api/cartas-compromiso", produces = MediaType.APPLICATION_JSON_VALUE)
    @ResponseBody
    public List<Carta> listar() {
        return service.listar();
    }

    @PostMapping(path = "/api/cartas-compromiso/fecha", consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    @ResponseBody
    @Auditado(modulo = "Examenes", accion = "update", entidad = "Carta compromiso FT-SO-25", registro = "nss",
            detalle = {"fechaExamen", "fechaCumplimiento"})
    public Carta cambiarFecha(@RequestParam("nss") String nss, @RequestParam("fechaExamen") String fechaExamen,
                              @RequestParam("fechaCumplimiento") String fechaCumplimiento, Principal principal) {
        try {
            return service.cambiarFecha(nss, fechaExamen, fechaCumplimiento, usuario(principal));
        } catch (IllegalArgumentException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, ex.getMessage(), ex);
        }
    }

    @PostMapping(path = "/api/cartas-compromiso/verificacion", consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    @ResponseBody
    @Auditado(modulo = "Examenes", accion = "update", entidad = "Carta compromiso FT-SO-25 (verificacion)",
            registro = "nss", detalle = {"fechaExamen", "cumplio"})
    public Carta verificar(@RequestParam("nss") String nss, @RequestParam("fechaExamen") String fechaExamen,
                           @RequestParam(name = "cumplio", defaultValue = "") String cumplio,
                           @RequestParam(name = "nota", defaultValue = "") String nota, Principal principal) {
        try {
            return service.verificar(nss, fechaExamen, cumplio, nota, usuario(principal));
        } catch (IllegalArgumentException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, ex.getMessage(), ex);
        }
    }

    private static String usuario(Principal p) {
        return p == null ? "SISTEMA" : p.getName();
    }
}
