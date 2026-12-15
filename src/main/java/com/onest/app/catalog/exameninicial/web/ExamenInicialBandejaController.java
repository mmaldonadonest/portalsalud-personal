package com.onest.app.catalog.exameninicial.web;

import com.onest.app.integration.ocr.SolicitudExamen;
import com.onest.app.integration.ocr.SolicitudExamenService;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.server.ResponseStatusException;

/**
 * Bandeja de examenes iniciales: todas las solicitudes (hoy solo llegan de OCR) con filtros por
 * estatus, NSS, nombre y fechas, y quien las esta atendiendo. Pagina standalone del grupo
 * "Examenes" del sidebar; se asigna por rol con el CODE EXAMEN_INICIAL_BANDEJA
 * (db/sql/app_domain/examen-inicial-bandeja.sql) y la ruta la bloquea ClinicalAccessFilter.
 */
@Controller
public class ExamenInicialBandejaController {

    private final SolicitudExamenService solicitudes;
    private final com.onest.app.catalog.exameninicial.repository.ExamenBorradorRepository borradores;

    public ExamenInicialBandejaController(SolicitudExamenService solicitudes,
                                          com.onest.app.catalog.exameninicial.repository.ExamenBorradorRepository borradores) {
        this.solicitudes = solicitudes;
        this.borradores = borradores;
    }

    @GetMapping("/examen-inicial/bandeja")
    public String bandeja(@RequestParam(name = "estatus", required = false) String estatus,
                          @RequestParam(name = "nss", required = false) String nss,
                          @RequestParam(name = "nombre", required = false) String nombre,
                          @RequestParam(name = "desde", required = false) String desde,
                          @RequestParam(name = "hasta", required = false) String hasta,
                          @RequestParam(name = "origen", required = false) String origen,
                          @RequestParam(name = "cuenta", required = false) List<String> cuenta,
                          Model model) {
        Armado a = armar(estatus, nss, nombre, desde, hasta, origen, cuenta);
        List<SolicitudExamen> lista = a.lista();
        long pendientes = lista.stream().filter(s -> SolicitudExamen.PENDIENTE.equals(s.estatus())).count();
        long enCaptura = lista.stream().filter(s -> SolicitudExamen.EN_CAPTURA.equals(s.estatus())).count();
        model.addAttribute("solicitudes", lista);
        model.addAttribute("pendientes", pendientes);
        model.addAttribute("enCaptura", enCaptura);
        model.addAttribute("disponible", a.disponible());
        model.addAttribute("estatus", estatus == null ? "" : estatus);
        model.addAttribute("nss", nss == null ? "" : nss);
        model.addAttribute("nombre", nombre == null ? "" : nombre);
        model.addAttribute("desde", desde == null ? "" : desde);
        model.addAttribute("hasta", hasta == null ? "" : hasta);
        model.addAttribute("origen", a.origen());
        model.addAttribute("cuenta", a.cuenta());
        model.addAttribute("cuentas", a.cuentas());
        model.addAttribute("usuarioActual", usuarioActual());
        // 8-dic-2026: llegada del candidato. null = faltan las columnas (solicitud-llegada-8dic.sql): sin boton «Llegó»
        java.util.Map<Long, com.onest.app.integration.ocr.Llegada> llegadas = solicitudes.llegadas(idsOcr(lista));
        model.addAttribute("llegadaDisponible", llegadas != null);
        model.addAttribute("llegadas", llegadas == null ? java.util.Map.of() : llegadas);
        if (llegadas != null) {
            try {
                model.addAttribute("ahoraBase", solicitudes.ahoraBase()
                        .format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm")));
            } catch (org.springframework.dao.DataAccessException ex) {
                model.addAttribute("ahoraBase", "");
            }
        }
        // 9-dic-2026: «No acudió». motivos null = faltan las tablas (examen-no-acudio-9dic.sql): sin boton
        List<String> motivos = solicitudes.motivosNoAcudio();
        model.addAttribute("noAcudioDisponible", motivos != null && !motivos.isEmpty());
        model.addAttribute("motivosNoAcudio", motivos == null ? List.of() : motivos);
        model.addAttribute("noAcudio", a.noAcudio());
        model.addAttribute("noAcudioAOcr", solicitudes.avisoNoAcudioAOcr());
        // 11-dic-2026 (usuario): NSS que llego con personas distintas -> marcador rojo junto al NSS
        java.util.Map<String, List<String>> nssRepetidos = solicitudes.nssConNombresDistintos(lista);
        model.addAttribute("nssRepetidos", nssRepetidos);
        // 15-dic-2026 (usuario): misma persona con 2+ solicitudes vivas -> marcador amarillo (el rojo manda)
        model.addAttribute("nssVariasActivas", solicitudes.nssConVariasActivas(lista, nssRepetidos.keySet()));
        model.addAttribute("dictamenOcr", solicitudes.dictamenesOcrDistintos(lista));
        return "pages/examen-inicial-bandeja";
    }

    /**
     * 9-dic-2026 (usuario): «No acudió» desde la bandeja. id positivo = solicitud de OCR, negativo = examen Directo.
     * No es un dictamen: regresa el examen a Pendiente y lo libera del medico. Mismo prefijo y permiso que «Tomar».
     */
    @PostMapping(path = "/api/examen-inicial/bandeja/{id}/no-acudio", produces = "text/plain;charset=UTF-8")
    public org.springframework.http.ResponseEntity<String> noAcudio(@org.springframework.web.bind.annotation.PathVariable long id,
                          @RequestParam(name = "motivo", required = false) String motivo,
                          @RequestParam(name = "observaciones", required = false) String observaciones,
                          HttpServletRequest request) {
        try {
            return org.springframework.http.ResponseEntity.ok(solicitudes.noAcudio(id, motivo, observaciones, usuarioActual(), request));
        } catch (IllegalArgumentException ex) {
            org.slf4j.LoggerFactory.getLogger(com.onest.app.integration.ocr.OcrTrazaFilter.LOGGER)
                    .warn("[ocr-no-acudio] bandejaId={} rechazado: {}", id, ex.getMessage());
            return org.springframework.http.ResponseEntity.badRequest().body(ex.getMessage());
        } catch (org.springframework.dao.DataAccessException ex) {
            // con stack: si truena la base o la cola de envios, aqui se ve en que sentencia
            org.slf4j.LoggerFactory.getLogger(com.onest.app.integration.ocr.OcrTrazaFilter.LOGGER)
                    .error("[ocr-no-acudio] bandejaId={} error de base: {}", id, ex.getMessage(), ex);
            return org.springframework.http.ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body("No se pudo guardar el aviso. Avisa a sistemas (falta aplicar examen-no-acudio-9dic.sql en la base).");
        }
    }

    /** Ids de las solicitudes de OCR (los examenes directos llevan id negativo y no tienen llegada). */
    private static List<Long> idsOcr(List<SolicitudExamen> lista) {
        return lista.stream().map(SolicitudExamen::id).filter(id -> id > 0).toList();
    }

    /**
     * 8-dic-2026 (usuario): «Llegó». accion = registrar | corregir | quitar; hora = yyyy-MM-ddTHH:mm (vacia = ahora);
     * corregir y quitar llevan motivo. Mismo prefijo que «Tomar», con el mismo permiso (ClinicalAccessFilter).
     */
    @PostMapping(path = "/api/examen-inicial/bandeja/{id}/llegada", produces = "text/plain;charset=UTF-8")
    public org.springframework.http.ResponseEntity<String> llegada(@org.springframework.web.bind.annotation.PathVariable long id,
                          @RequestParam(name = "accion") String accion,
                          @RequestParam(name = "hora", required = false) String hora,
                          @RequestParam(name = "motivo", required = false) String motivo,
                          HttpServletRequest request) {
        // el texto va en el cuerpo tal cual: la pantalla lo muestra (el error estandar de Spring no trae el mensaje)
        java.time.LocalDateTime h = null;
        if (hora != null && !hora.isBlank()) {
            try {
                h = java.time.LocalDateTime.parse(hora.trim());
            } catch (java.time.format.DateTimeParseException ex) {
                return org.springframework.http.ResponseEntity.badRequest().body("Hora inválida.");
            }
        }
        try {
            return org.springframework.http.ResponseEntity.ok(solicitudes.llegada(id, accion, h, motivo, usuarioActual(), request));
        } catch (IllegalArgumentException ex) {
            return org.springframework.http.ResponseEntity.badRequest().body(ex.getMessage());
        } catch (org.springframework.dao.DataAccessException ex) {
            return org.springframework.http.ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body("No se pudo guardar la llegada. Avisa a sistemas (falta aplicar solicitud-llegada-8dic.sql en la base).");
        }
    }

    /**
     * 8-dic-2026 (SM): «cuántos no se hicieron». Descarga en Excel lo mismo que muestra la bandeja con los filtros
     * que tenga puestos (arma la lista con el mismo metodo, asi la pantalla y el archivo nunca difieren). La ruta
     * cae bajo /examen-inicial/bandeja, asi que ClinicalAccessFilter le aplica el mismo permiso que a la bandeja.
     * Sin CURP, RFC, domicilio ni telefono: solo lo que ya se ve en pantalla mas fechas de seguimiento.
     */
    @GetMapping("/examen-inicial/bandeja/excel")
    @com.onest.app.audit.web.Auditado(modulo = "Examenes", accion = "export", entidad = "Bandeja de examenes iniciales (Excel)")
    public org.springframework.http.ResponseEntity<byte[]> excel(
            @RequestParam(name = "estatus", required = false) String estatus,
            @RequestParam(name = "nss", required = false) String nss,
            @RequestParam(name = "nombre", required = false) String nombre,
            @RequestParam(name = "desde", required = false) String desde,
            @RequestParam(name = "hasta", required = false) String hasta,
            @RequestParam(name = "origen", required = false) String origen,
            @RequestParam(name = "cuenta", required = false) List<String> cuenta) {
        Armado a = armar(estatus, nss, nombre, desde, hasta, origen, cuenta);
        String filtros = "Estatus: " + vacio(estatus, "Todos") + " · NSS: " + vacio(nss, "—") + " · Origen: "
                + vacio(origen, "Todos") + " · Nombre: " + vacio(nombre, "—") + " · Desde: " + vacio(desde, "—")
                + " · Hasta: " + vacio(hasta, "—") + " · Cuenta: "
                + (a.cuenta().isEmpty() ? "Todas" : String.join(", ", a.cuenta()));
        // 8-dic-2026: llegada y minutos de espera (si faltan las columnas, esas celdas salen vacias)
        java.util.Map<Long, com.onest.app.integration.ocr.Llegada> llegadas = solicitudes.llegadas(idsOcr(a.lista()));
        byte[] xlsx = BandejaExcel.generar(a.lista(), filtros, llegadas == null ? java.util.Map.of() : llegadas, a.noAcudio());
        String archivo = "bandeja-examenes-iniciales-"
                + java.time.LocalDateTime.now(java.time.ZoneId.of("America/Mexico_City"))
                        .format(java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd-HHmm")) + ".xlsx";
        return org.springframework.http.ResponseEntity.ok()
                .header(org.springframework.http.HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + archivo + "\"")
                .contentType(org.springframework.http.MediaType.parseMediaType(
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(xlsx);
    }

    private static String vacio(String v, String siVacio) {
        return v == null || v.isBlank() ? siVacio : v.trim();
    }

    /** Lista ya filtrada y ordenada, mas lo que la pantalla necesita para pintar los filtros. */
    private record Armado(List<SolicitudExamen> lista, List<String> cuentas, boolean disponible, String origen, List<String> cuenta,
                          java.util.Map<Long, com.onest.app.integration.ocr.NoAcudio> noAcudio) {
    }

    private Armado armar(String estatus, String nss, String nombre, String desde, String hasta, String origen, List<String> cuenta) {
        List<SolicitudExamen> lista = new java.util.ArrayList<>();
        boolean disponible = true;
        String org = origen == null ? "" : origen.trim();
        // 9-nov-2026: ademas de las solicitudes de OCR, los examenes iniciales capturados directo (borradores)
        if (!"DIRECTO".equals(org)) {
            try {
                lista.addAll(solicitudes.bandeja(estatus, nss, nombre, desde, hasta));
            } catch (org.springframework.dao.DataAccessException ex) {
                // Falta integracion-ocr.sql o examen-inicial-bandeja.sql: se avisa en pantalla, no se cae
                disponible = false;
            }
        }
        if (!"OCR".equals(org)) {
            // 9-dic-2026: un Directo con «No acudió» se ve PENDIENTE (o CANCELADO ya caducado) pero en la tabla sigue
            // siendo un borrador abierto: para esos filtros se traen los abiertos y se filtra despues de pintarlos.
            String est = estatus == null ? "" : estatus.trim();
            String estDirecto = List.of(SolicitudExamen.PENDIENTE, SolicitudExamen.CANCELADO).contains(est)
                    ? SolicitudExamen.EN_CAPTURA : est;
            try {
                lista.addAll(borradores.directos(estDirecto, nss, nombre, fecha(desde), fecha(hasta), 500));
            } catch (org.springframework.dao.DataAccessException ex) {
                // sin SERV_MED_EXAMEN_SOLICITUD el NOT EXISTS falla: la bandeja sigue con lo que haya
            }
        }
        java.util.Map<Long, com.onest.app.integration.ocr.NoAcudio> noAcudio =
                solicitudes.noAcudioVigentes(lista.stream().map(SolicitudExamen::id).toList());
        java.time.LocalDate hoy = java.time.LocalDate.now(java.time.ZoneId.of("America/Mexico_City"));
        lista.replaceAll(s -> pintarDirectoNoAcudio(s, noAcudio.get(s.id()), hoy));
        if (estatus != null && !estatus.isBlank()) {
            String est = estatus.trim();
            lista.removeIf(s -> !est.equals(s.estatus()));
        }
        // mismo orden que la de OCR: pendientes, en captura, finalizados, cancelados; dentro, lo mas reciente arriba
        java.util.Map<String, Integer> orden = java.util.Map.of(SolicitudExamen.PENDIENTE, 0, SolicitudExamen.EN_CAPTURA, 1,
                SolicitudExamen.FINALIZADO, 2, SolicitudExamen.CANCELADO, 3);
        lista.sort(java.util.Comparator.<SolicitudExamen>comparingInt(s -> orden.getOrDefault(s.estatus(), 4))
                .thenComparing(s -> s.createdAt() == null ? java.time.LocalDateTime.MIN : s.createdAt(),
                        java.util.Comparator.reverseOrder()));

        // 7-dic-2026 (SM): filtro por cuenta. La cuenta ya viene en la solicitud (OCR la saca del mismo getCuentas =
        // biometrico_cuenta_SAP). Se filtra en memoria sobre la lista ya armada; las cuentas del desplegable se toman
        // ANTES de filtrar, para poder cambiar de seleccion. El filtro por predio se quito para este WAR (decision del
        // usuario 7-dic: las cuentas de la bandeja no tienen predio asignado en /admin/predios); version con predio en
        // docs/filtro-bandeja-cuenta-y-predio-7dic.patch.
        java.util.List<String> cuentas = lista.stream().map(SolicitudExamen::cuenta)
                .filter(c -> c != null && !c.isBlank()).map(String::trim)
                .distinct().sorted(String.CASE_INSENSITIVE_ORDER).toList();
        // 8-dic-2026 (usuario): varias cuentas a la vez (?cuenta=FISCAL&cuenta=MARTI). Ninguna = todas, como antes.
        List<String> elegidas = cuenta == null ? List.of() : cuenta.stream()
                .filter(c -> c != null && !c.isBlank()).map(String::trim).distinct().toList();
        if (!elegidas.isEmpty()) {
            java.util.Set<String> claves = elegidas.stream().map(c -> c.toUpperCase(java.util.Locale.ROOT))
                    .collect(java.util.stream.Collectors.toSet());
            lista.removeIf(s -> s.cuenta() == null || !claves.contains(s.cuenta().trim().toUpperCase(java.util.Locale.ROOT)));
        }
        return new Armado(lista, cuentas, disponible, org, elegidas, noAcudio);
    }

    /**
     * Directo abierto con «No acudió» vigente: PENDIENTE sin medico (se libero) y con su fecha de caducidad; pasada esa
     * fecha, CANCELADO por caducidad (lo capturado sigue en el borrador: si lo reabren, vuelve a «En captura»).
     * Las solicitudes de OCR no se tocan: su estatus ya cambio en la tabla.
     */
    private static SolicitudExamen pintarDirectoNoAcudio(SolicitudExamen s, com.onest.app.integration.ocr.NoAcudio a,
                                                        java.time.LocalDate hoy) {
        if (a == null || s.id() >= 0 || !SolicitudExamen.EN_CAPTURA.equals(s.estatus())) {
            return s;
        }
        boolean caducado = a.caducado(hoy);
        return new SolicitudExamen(s.id(), s.origen(), s.referencia(), s.nss(), s.curp(), s.rfc(), s.nombre(),
                s.apellidoPaterno(), s.apellidoMaterno(), s.fechaNacimiento(), s.sexo(), s.estadoCivil(), s.escolaridad(),
                s.profesionOficio(), s.domicilio(), s.telefono(), s.empresa(), s.cuenta(), s.agencia(), s.puestoSolicitado(),
                s.fechaCita(), s.callbackUrl(), caducado ? SolicitudExamen.CANCELADO : SolicitudExamen.PENDIENTE, a.caduca(),
                caducado ? "CADUCIDAD" : null, caducado ? a.caduca().plusDays(1).atStartOfDay() : null, s.dictamen(),
                s.fechaExamen(), s.historicoId(), s.notificadoAt(), s.createdAt(), s.updatedAt(), null, null);
    }

    /** Fecha del filtro (yyyy-MM-dd del input date); vacia o invalida = sin filtro. */
    private static java.time.LocalDate fecha(String s) {
        try {
            return s == null || s.isBlank() ? null : java.time.LocalDate.parse(s.trim());
        } catch (java.time.format.DateTimeParseException ex) {
            return null;
        }
    }

    /** "Tomar examen" desde la bandeja o desde el shell: se lo asigna al usuario en sesion. */
    @PostMapping(path = "/api/examen-inicial/bandeja/{id}/tomar", produces = "text/plain;charset=UTF-8")
    @ResponseBody
    public String tomar(@org.springframework.web.bind.annotation.PathVariable long id, HttpServletRequest request) {
        try {
            solicitudes.tomar(id, usuarioActual(), request);
            return "Examen asignado a " + usuarioActual() + ".";
        } catch (IllegalArgumentException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, ex.getMessage(), ex);
        }
    }

    private static String usuarioActual() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth == null || auth.getName() == null ? "anonimo" : auth.getName();
    }
}
