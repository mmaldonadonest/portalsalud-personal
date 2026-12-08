package com.onest.app.config;

import com.onest.app.catalog.module.client.LocalModulePermissionClient;
import com.onest.app.security.legacy.LegacyPhpAuthenticationProvider;
import com.onest.app.security.permission.ClinicalAccessFilter;
import com.onest.app.security.permission.PermissionService;
import com.onest.app.security.service.PortalUserDetailsService;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authentication.LockedException;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;
import com.onest.app.audit.service.AuditoriaService;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.security.web.authentication.SimpleUrlAuthenticationFailureHandler;
import org.springframework.security.web.authentication.SimpleUrlAuthenticationSuccessHandler;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter;
import org.springframework.security.web.header.writers.StaticHeadersWriter;

@Configuration
public class SecurityConfiguration {

    private static final Logger log = LoggerFactory.getLogger(SecurityConfiguration.class);

    @Bean
    SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            AuthenticationManager authenticationManager,
            PermissionService permissionService,
            LocalModulePermissionClient localModulePermissionClient,
            @Value("${portal.permissions.shadow:false}") boolean permissionsShadow,
            @Value("${portal.permissions.source:ORDS}") String permissionsSource,
            AuditoriaService auditoriaService)
            throws Exception {
        boolean useLocalKeys = "LOCAL".equalsIgnoreCase(permissionsSource);
        http
                .authenticationManager(authenticationManager)
                .authorizeHttpRequests(authorize -> authorize
                        .requestMatchers("/theme/**", "/css/**", "/js/**", "/img/**", "/login", "/sso/login", "/error", "/actuator/health", "/actuator/info").permitAll()
                        // Integracion OCR: la autentica OcrApiKeyFilter (X-Api-Key), no la sesion de usuarios
                        .requestMatchers("/api/integracion/**").permitAll()
                        .requestMatchers("/admin/**", "/api/admin/**").hasRole("ADMIN")
                        .requestMatchers("/analisis/**", "/api/analisis/**", "/api/auditoria/**").hasRole("MEDICO_ANALISTA")
                        .anyRequest().authenticated())
                // Matriz de permisos - Rol + Tipo de informacion (docs/checklist-bloqueadores-negocio.html #7):
                // bloquea con 403 real el acceso a rutas clinicas si el rol no tiene el id_menu
                // correspondiente. Se instancia a mano (no @Component) para que corra UNA sola vez,
                // ya dentro de la cadena de Spring Security, despues de que exista Authentication.
                // localModulePermissionClient/permissionsShadow son solo para el modo sombra
                // (portal.permissions.shadow=true, ver docs/plan-rbac-local.md) - no afectan la
                // decision real mientras portal.permissions.source siga en ORDS (default).
                // useLocalKeys SI afecta la decision real: con source=LOCAL, PermissionService
                // ya no trae los id_menu fijos de ORDS, hay que comparar por code.
                .addFilterAfter(
                        new ClinicalAccessFilter(
                                permissionService, localModulePermissionClient, permissionsShadow, useLocalKeys),
                        AuthorizationFilter.class)
                .formLogin(form -> form
                        .loginPage("/login")
                        .loginProcessingUrl("/login")
                        .successHandler(loginSuccessHandler(auditoriaService))
                        .failureHandler(loginFailureHandler())
                        .permitAll())
                .logout(logout -> logout
                        .logoutUrl("/logout")
                        .logoutSuccessUrl("/login?logout")
                        .invalidateHttpSession(true)
                        .deleteCookies("JSESSIONID")
                        .permitAll())
                // /sso/login lo llama el launcher externo (SsoLoginController) - no tiene forma
                // de traer un token CSRF de una sesion nuestra que todavia no existe. La proteccion
                // real de ese endpoint es la firma del JWT (SsoJwtConfiguration), no el token CSRF.
                .csrf(csrf -> csrf.ignoringRequestMatchers("/sso/login", "/api/integracion/**"))
                // 17-nov-2026: el login (o el logout) enviado con un token CSRF de una sesion que ya no existe
                // (reinicio del servidor, la pagina abierta mas de 60 min, entrar en otra pestana) salia como
                // «403 Sin permiso para esta sección», aunque nadie hubiera revisado permisos todavia. E-035 cubrio
                // los guardados por fetch (sesion.js); aqui se cubren los dos formularios: se regresa al login con
                // un token nuevo y un aviso. Cualquier otro 403 sigue igual.
                .exceptionHandling(ex -> ex.accessDeniedHandler(tokenCaducadoEnLoginHandler()))
                .headers(headers -> headers
                        // X-XSS-Protection desactivado (header obsoleto; valor 0 es el correcto moderno)
                        .xssProtection(xss -> xss.disable())
                        // X-Frame-Options: SAMEORIGIN (permite embeber en mismo origen si fuera necesario)
                        .frameOptions(frame -> frame.sameOrigin())
                        // CSP: frame-ancestors complementa y reemplaza progresivamente X-Frame-Options
                        .contentSecurityPolicy(csp -> csp
                                .policyDirectives("frame-ancestors 'self'"))
                        // Referrer-Policy: no enviar información del referrer a terceros
                        .referrerPolicy(referrer -> referrer
                                .policy(ReferrerPolicyHeaderWriter.ReferrerPolicy.STRICT_ORIGIN_WHEN_CROSS_ORIGIN))
                        // Permissions-Policy: deshabilitar APIs sensibles del navegador
                        .addHeaderWriter(new StaticHeadersWriter("Permissions-Policy",
                                "geolocation=(), microphone=(), camera=()")));

        return http.build();
    }

    /**
     * Token CSRF caducado en POST /login o /logout: al login con token nuevo. Logout caducado = la sesion ya
     * termino, asi que se trata como salida normal. Todo lo demas va al manejador estandar (403).
     */
    private static org.springframework.security.web.access.AccessDeniedHandler tokenCaducadoEnLoginHandler() {
        var estandar = new org.springframework.security.web.access.AccessDeniedHandlerImpl();
        return (request, response, denied) -> {
            if (denied instanceof org.springframework.security.web.csrf.CsrfException
                    && "POST".equalsIgnoreCase(request.getMethod())) {
                String ruta = request.getRequestURI().substring(request.getContextPath().length());
                if ("/login".equals(ruta)) {
                    response.sendRedirect(request.getContextPath() + "/login?caducada");
                    return;
                }
                if ("/logout".equals(ruta)) {
                    response.sendRedirect(request.getContextPath() + "/login?logout");
                    return;
                }
            }
            estandar.handle(request, response, denied);
        };
    }

    /**
     * Handler de login exitoso: loguea usuario + autoridades (el rol delata el
     * proveedor: ROLE_ADMIN = BD local, ROLE_USER = login ORDS legacy) y redirige
     * siempre a /home (equivale al viejo defaultSuccessUrl("/home", true)).
     */
    private AuthenticationSuccessHandler loginSuccessHandler(AuditoriaService auditoriaService) {
        SimpleUrlAuthenticationSuccessHandler delegate = new SimpleUrlAuthenticationSuccessHandler("/home");
        delegate.setAlwaysUseDefaultTargetUrl(true);
        return (request, response, authentication) -> {
            String principal = authentication.getPrincipal() == null
                    ? "null" : authentication.getPrincipal().getClass().getSimpleName();
            // sesion= (7-dic-2026, diagnostico de sesiones): primeros 4 caracteres, para seguirla hasta su
            // «[sesion-diag] fin» (UsuariosEnLinea); nunca el id completo
            jakarta.servlet.http.HttpSession sesionNueva = request.getSession(false);
            log.info("[login] OK usuario={} autoridades={} principal={} sesion={}",
                    authentication.getName(), authentication.getAuthorities(), principal,
                    com.onest.app.web.SesionDiagnosticoFilter.corto(sesionNueva == null ? null : sesionNueva.getId()));
            // Bitacora (modulo Auditoria): el login es el unico evento que no pasa por un
            // handler MVC, por eso se registra aqui y no con @Auditado.
            auditoriaService.registrar("Sistema", "login", "Sesion", authentication.getName(),
                    "sesión iniciada · " + principal, request);
            delegate.onAuthenticationSuccess(request, response, authentication);
        };
    }

    /**
     * Handler de login fallido: loguea usuario y causa (util para depurar el login
     * ORDS) y redirige a /login?error.
     */
    private AuthenticationFailureHandler loginFailureHandler() {
        SimpleUrlAuthenticationFailureHandler delegate = new SimpleUrlAuthenticationFailureHandler("/login?error");
        SimpleUrlAuthenticationFailureHandler bloqueado = new SimpleUrlAuthenticationFailureHandler("/login?bloqueado");
        return (request, response, exception) -> {
            String usuario = request.getParameter("username");
            log.warn("[login] FALLIDO usuario={} causa={}", usuario, exception.getMessage());
            // bloqueado en Admin > Usuarios (PortalPrincipalResolver): mensaje propio, no "credenciales invalidas"
            (exception instanceof LockedException ? bloqueado : delegate).onAuthenticationFailure(request, response, exception);
        };
    }

    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    DaoAuthenticationProvider daoAuthenticationProvider(
            PortalUserDetailsService userDetailsService, PasswordEncoder passwordEncoder) {
        // Spring Security 7: el UserDetailsService va en el constructor (setUserDetailsService ya no existe)
        DaoAuthenticationProvider provider = new DaoAuthenticationProvider(userDetailsService);
        provider.setPasswordEncoder(passwordEncoder);
        return provider;
    }

    /**
     * Selector de estrategia de autenticacion (U08): JAVA | LEGACY_PHP | HYBRID.
     * - JAVA (default): solo BD local (DaoAuthenticationProvider).
     * - LEGACY_PHP: solo login ORDS legacy.
     * - HYBRID: intenta BD local y, si falla, login legacy.
     * Cambiable por propiedad `portal.auth.strategy` sin tocar codigo.
     */
    @Bean
    AuthenticationManager authenticationManager(
            DaoAuthenticationProvider daoAuthenticationProvider,
            LegacyPhpAuthenticationProvider legacyPhpAuthenticationProvider,
            @Value("${portal.auth.strategy:JAVA}") String strategy) {

        String normalized = strategy == null ? "JAVA" : strategy.trim().toUpperCase();
        List<AuthenticationProvider> providers = switch (normalized) {
            case "LEGACY_PHP" -> List.of(legacyPhpAuthenticationProvider);
            case "HYBRID" -> List.of(daoAuthenticationProvider, legacyPhpAuthenticationProvider);
            default -> List.of(daoAuthenticationProvider);
        };
        log.info("Estrategia de autenticacion: {} ({} provider/s)", normalized, providers.size());
        return new ProviderManager(providers);
    }
}
