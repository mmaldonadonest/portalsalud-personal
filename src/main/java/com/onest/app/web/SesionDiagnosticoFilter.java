package com.onest.app.web;

import com.onest.app.audit.service.AuditoriaService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Diagnostico de sesiones (7-dic-2026): usuarios que «trabajando, sueltan tantito el mouse y los saca» directo al
 * login sin mensaje (Karen, 15 entradas en un dia, ninguna pegada a un reinicio). Escribe una linea cuando llega una
 * peticion a una ruta protegida SIN sesion valida, justo antes de que Spring la mande al login:
 * <ul>
 *   <li>{@code traia cookie=SI ... (desconocida)}: el navegador mando su sesion y el servidor ya no la tenia
 *       (problema del lado del servidor).</li>
 *   <li>{@code traia cookie=NO}: el navegador no la mando (lo cerro, borro cookies, otra direccion).</li>
 * </ul>
 * Solo la ruta, sin parametros (nunca el NSS de un paciente), y solo los primeros 4 caracteres del id de sesion: la
 * cookie completa serviria para hacerse pasar por el usuario. El fin de cada sesion lo escribe UsuariosEnLinea.
 * Temporal: quitar cuando se encuentre la causa.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class SesionDiagnosticoFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(SesionDiagnosticoFilter.class);

    /** Rutas que no piden sesion (login, estaticos, integraciones con su propia llave). */
    private static final List<String> PUBLICAS = List.of("/login", "/logout", "/sso/", "/error", "/actuator",
            "/api/integracion/", "/theme/", "/css/", "/js/", "/img/", "/favicon");

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String ruta = ruta(request);
        if (PUBLICAS.stream().anyMatch(ruta::startsWith)) {
            return true;
        }
        // cualquier archivo (algo.png, algo.js...) es estatico
        String ultimo = ruta.substring(ruta.lastIndexOf('/') + 1);
        return ultimo.contains(".");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        try {
            String pedida = request.getRequestedSessionId();
            if (pedida == null || !request.isRequestedSessionIdValid()) {
                log.info("[sesion-diag] sin sesion: traia cookie={} sesion={} ruta={} metodo={} ip={}",
                        pedida == null ? "NO" : "SI", pedida == null ? "-" : corto(pedida) + "... (desconocida)",
                        ruta(request), request.getMethod(), AuditoriaService.ipDe(request));
            }
        } catch (RuntimeException ignorada) {
            // diagnostico: nunca debe tumbar una peticion
        }
        chain.doFilter(request, response);
    }

    /** Primeros 4 caracteres del id de sesion: alcanza para relacionar lineas sin exponer la cookie. */
    public static String corto(String idSesion) {
        if (idSesion == null || idSesion.isBlank()) {
            return "-";
        }
        return idSesion.length() <= 4 ? idSesion : idSesion.substring(0, 4);
    }

    private static String ruta(HttpServletRequest request) {
        return request.getRequestURI().substring(request.getContextPath().length());
    }
}
