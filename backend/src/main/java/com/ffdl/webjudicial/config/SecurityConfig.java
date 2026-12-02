package com.ffdl.webjudicial.config;

import com.ffdl.webjudicial.auth.service.UsuarioSecurityService;
import com.ffdl.webjudicial.auth.security.AccesoExpedientes;
import jakarta.servlet.DispatcherType;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.beans.factory.annotation.Value;
import com.ffdl.webjudicial.historico.service.HistoricalBranchScope;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import com.ffdl.webjudicial.auth.security.SecurityErrors;
import com.ffdl.webjudicial.auth.security.SesionCookies;
import com.ffdl.webjudicial.auth.security.SesionFilter;
import com.ffdl.webjudicial.auth.service.SesionService;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.csrf.*;
import jakarta.servlet.http.HttpServletRequest;

@Configuration
public class SecurityConfig {

    @Bean
    CookieCsrfTokenRepository csrfRepository(SesionCookies cookies) { return cookies.csrfRepository(); }

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, SesionService sesiones, SesionCookies cookies,
                                            CookieCsrfTokenRepository csrfRepository, SecurityErrors errors,
                                            com.ffdl.webjudicial.auth.service.VistaPreviaService vistaPrevia,
                                            org.springframework.security.web.context.HttpSessionSecurityContextRepository contexts,
                                            org.springframework.core.env.Environment environment,
                                            @Value("${" + HistoricalBranchScope.ENABLED + ":false}") boolean historicalBranchScope) throws Exception {
        String[] historicalRoles = historicalBranchScope ? new String[]{"Admin", "Asistente", "Asesor legal"} : new String[]{"Admin"};
        boolean coordinateHistoricalImport = environment.matchesProfiles("historical-decisions-lab") &&
                environment.getProperty("historico.decisions.enabled", Boolean.class, false) &&
                environment.getProperty("historico.migration.lab-enabled", Boolean.class, false);
        boolean coordinateCartera = environment.matchesProfiles("legacy-preparacion-lab")
                && environment.getProperty("legacy.preview.enabled", Boolean.class, false)
                && environment.getProperty("legacy.preparacion.enabled", Boolean.class, false)
                && environment.getProperty("legacy.preparacion.api.enabled", Boolean.class, false);
        var handler = new CsrfTokenRequestAttributeHandler() {
            @Override public String resolveCsrfTokenValue(HttpServletRequest request, CsrfToken token) {
                return request.getHeader(token.getHeaderName());
            }
        };
        return http
                .csrf(csrf -> csrf.csrfTokenRepository(csrfRepository).csrfTokenRequestHandler(handler))
                .httpBasic(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .requestCache(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.IF_REQUIRED))
                .securityContext(context -> context.securityContextRepository(contexts))
                .authorizeHttpRequests(authorize -> authorize
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/auth/login").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/auth/csrf").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/auth/logout").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/auth/me").authenticated()
                        .requestMatchers(HttpMethod.GET, "/api/auth/preview/roles").authenticated()
                        .requestMatchers(HttpMethod.POST, "/api/auth/preview/switch", "/api/auth/preview/exit").authenticated()
                        .requestMatchers(HttpMethod.POST, "/api/importaciones/excel-abogado/analisis").hasAnyRole(historicalRoles)
                        .requestMatchers("/api/importaciones/excel-abogado/analisis/*/migracion-laboratorio").hasRole("Admin")
                        .requestMatchers(HttpMethod.GET, "/api/importaciones/excel-abogado/analisis/migracion-laboratorio/recibos/*").hasRole("Admin")
                        .requestMatchers(HttpMethod.GET,
                                "/api/importaciones/excel-abogado/analisis/migracion-laboratorio/actuaciones-pendientes",
                                "/api/importaciones/excel-abogado/analisis/migracion-laboratorio/actuaciones-pendientes/*",
                                "/api/importaciones/excel-abogado/analisis/migracion-laboratorio/actuaciones-pendientes/*/revision").hasAnyRole(historicalRoles)
                        .requestMatchers(HttpMethod.POST,
                                "/api/importaciones/excel-abogado/analisis/migracion-laboratorio/actuaciones-pendientes/*/revision").hasAnyRole(historicalRoles)
                        .requestMatchers(HttpMethod.POST, "/api/importaciones/excel-abogado/analisis/*/correspondencias-agrupadas/*/decisiones")
                            .hasAnyRole(historicalRoles)
                        .requestMatchers(HttpMethod.GET, "/api/importaciones/excel-abogado/analisis/*",
                                "/api/importaciones/excel-abogado/analisis/*/expedientes",
                                "/api/importaciones/excel-abogado/analisis/*/incidencias",
                                "/api/importaciones/excel-abogado/analisis/*/actuaciones",
                                "/api/importaciones/excel-abogado/analisis/*/referencias-catalogo",
                                "/api/importaciones/excel-abogado/analisis/*/correspondencias-agrupadas",
                                "/api/importaciones/excel-abogado/analisis/*/correspondencias-agrupadas/*",
                                "/api/importaciones/excel-abogado/analisis/*/correspondencias-agrupadas/*/decisiones").hasAnyRole(historicalRoles)
                        .requestMatchers(HttpMethod.GET, "/api/auditoria", "/api/auditoria/**").hasRole("Admin")
                        .requestMatchers("/api/auditoria", "/api/auditoria/**").denyAll()
                        .requestMatchers(HttpMethod.GET, "/api/reportes/catalogo").hasAnyRole(AccesoExpedientes.rolesLectura())
                        .requestMatchers(HttpMethod.POST, "/api/reportes/previsualizar", "/api/reportes/exportar")
                            .hasAnyRole(AccesoExpedientes.rolesLectura())
                        .requestMatchers("/api/reportes", "/api/reportes/**").denyAll()
                        .requestMatchers("/api/usuarios", "/api/usuarios/**").hasRole("Admin")
                        .requestMatchers(HttpMethod.DELETE, expedientes()).denyAll()
                        .requestMatchers(HttpMethod.GET, expedientes()).hasAnyRole(AccesoExpedientes.rolesLectura())
                        .requestMatchers(HttpMethod.POST, "/api/grupos", "/api/grupos/**").hasRole("Admin")
                        .requestMatchers(HttpMethod.POST, "/api/casos/{casoId}/grupo").hasAnyRole("Admin", "Asistente", "Asesor legal")
                        .requestMatchers(HttpMethod.POST, expedientes()).hasAnyRole(AccesoExpedientes.rolesEscritura())
                        .requestMatchers(HttpMethod.PUT, expedientes()).hasAnyRole(AccesoExpedientes.rolesEscritura())
                        .requestMatchers(expedientes()).denyAll()
                        .requestMatchers(HttpMethod.GET, "/api/sucursales/{id}/correlativo/siguiente")
                            .hasAnyRole(AccesoExpedientes.rolesEscritura())
                        .requestMatchers("/api/sucursales/{id}/correlativo", "/api/sucursales/{id}/correlativo/**").hasRole("Admin")
                        .requestMatchers(HttpMethod.GET, "/api/juzgados", "/api/juzgados/{id}").hasAnyRole(AccesoExpedientes.rolesLectura())
                        .requestMatchers(HttpMethod.POST, "/api/juzgados").hasAnyRole("Admin", "Asistente", "Asesor legal")
                        .requestMatchers(HttpMethod.PUT, "/api/juzgados/{id}").hasAnyRole("Admin", "Asistente", "Asesor legal")
                        .requestMatchers(HttpMethod.DELETE, "/api/juzgados/{id}").hasRole("Admin")
                        .requestMatchers("/api/juzgados", "/api/juzgados/**").denyAll()
                        .requestMatchers(HttpMethod.GET, catalogos()).authenticated()
                        .requestMatchers(HttpMethod.POST, "/api/tiposJuicio", "/api/tiposGarantia", "/api/oficiales")
                            .hasAnyRole("Admin", "Asistente", "Asesor legal")
                        .requestMatchers(HttpMethod.PUT, "/api/tiposJuicio/{id}", "/api/tiposGarantia/{id}", "/api/oficiales/{id}")
                            .hasAnyRole("Admin", "Asistente", "Asesor legal")
                        .requestMatchers(HttpMethod.POST, "/api/categorias-documentos", "/api/categorias-documento")
                            .hasAnyRole("Admin", "Asistente", "Asesor legal")
                        .requestMatchers(HttpMethod.PUT, "/api/categorias-documentos/{id}", "/api/categorias-documento/{id}")
                            .hasAnyRole("Admin", "Asistente", "Asesor legal")
                        .requestMatchers(HttpMethod.DELETE, "/api/categorias-documentos/{id}", "/api/categorias-documento/{id}")
                            .hasRole("Admin")
                        .requestMatchers("/api/estados", "/api/estados/**").denyAll()
                        .requestMatchers(catalogos()).hasRole("Admin")
                        .anyRequest().denyAll()
                )
                .exceptionHandling(exceptions -> exceptions.authenticationEntryPoint(errors).accessDeniedHandler(errors))
                .addFilterBefore(new SesionFilter(sesiones, cookies, errors, vistaPrevia, coordinateHistoricalImport || coordinateCartera),
                        UsernamePasswordAuthenticationFilter.class)
                .build();
    }

    private static String[] catalogos() {
        return new String[]{"/api/roles", "/api/roles/**", "/api/sucursales", "/api/sucursales/**",
                "/api/estados", "/api/estados/**", "/api/tiposJuicio", "/api/tiposJuicio/**",
                "/api/tiposGarantia", "/api/tiposGarantia/**", "/api/oficiales", "/api/oficiales/**",
                "/api/categorias-documentos", "/api/categorias-documentos/**",
                "/api/categorias-documento", "/api/categorias-documento/**"};
                
    }

    private static String[] expedientes() {
        return new String[]{"/api/casos", "/api/casos/**", "/api/grupos", "/api/grupos/**",
                "/api/demandados", "/api/demandados/**", "/api/actuaciones", "/api/actuaciones/**",
                "/api/documentos", "/api/documentos/**"};
    }

    @Bean
    PasswordEncoder passwordEncoder() { return new BCryptPasswordEncoder(); }

    @Bean
    AuthenticationManager authenticationManager(UsuarioSecurityService usuarios, PasswordEncoder encoder) {
        var provider = new DaoAuthenticationProvider(usuarios);
        provider.setPasswordEncoder(encoder);
        return new ProviderManager(provider);
    }
}
