package com.ffdl.webjudicial.legacy.config;

import com.ffdl.webjudicial.auth.dto.SesionResponse;
import com.ffdl.webjudicial.auth.security.SecurityErrors;
import com.ffdl.webjudicial.auth.security.SesionCookies;
import com.ffdl.webjudicial.auth.security.SesionFilter;
import com.ffdl.webjudicial.auth.service.SesionService;
import com.ffdl.webjudicial.auth.service.VistaPreviaService;
import com.ffdl.webjudicial.legacy.controller.LegacyPreparacionController;
import com.ffdl.webjudicial.legacy.service.LegacyExcelReader;
import com.ffdl.webjudicial.legacy.service.LegacyPreparacionAcceso;
import com.ffdl.webjudicial.legacy.service.LegacyCaptura;
import com.ffdl.webjudicial.legacy.service.LegacyPreviewService;
import com.ffdl.webjudicial.legacy.service.LegacyPreviewStore;
import com.ffdl.webjudicial.legacy.service.LegacyValidator;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Clock;
import java.nio.charset.StandardCharsets;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.authorization.AuthorizationManager;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.RequestAuthorizationContext;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "legacy.preview.enabled", havingValue = "true")
@EnableScheduling
public class LegacyPreviewConfig {
    @Bean
    LegacyPreparacionAcceso legacyPreparacionAcceso(SesionService sesiones, VistaPreviaService contextos,
                                                   ObjectProvider<JdbcTemplate> principal) {
        return new LegacyPreparacionAcceso(sesiones, contextos, principal.getIfAvailable());
    }

    private static final String ROOT = "/api/legacy/previews";

    @Bean
    LegacyPreviewStore legacyPreviewStore(Clock clock, @Value("${legacy.preview.max-lots:8}") int maxLots,
                                          @Value("${legacy.preview.memory-budget-bytes:67108864}") long budget) {
        return new LegacyPreviewStore(clock, maxLots, budget);
    }

    @Bean
    LegacyPreviewService legacyPreviewService(LegacyPreviewStore store,
            @Value("${legacy.import.check-financial-totals:false}") boolean checkTotals,
            @Value("${legacy.preparacion.enabled:false}") boolean preparacion) {
        String huella = preparacion ? LegacyCaptura.sha256(
                ("checkFinancialTotals=" + checkTotals).getBytes(StandardCharsets.UTF_8)) : null;
        return new LegacyPreviewService(new LegacyExcelReader(new LegacyValidator(checkTotals)), store, huella);
    }

    @Bean
    @Order(1)
    SecurityFilterChain legacyPreviewSecurity(HttpSecurity http, SesionService sesiones, SesionCookies cookies,
            CookieCsrfTokenRepository csrfRepository, SecurityErrors errors, VistaPreviaService vistaPrevia,
            HttpSessionSecurityContextRepository contexts) throws Exception {
        var handler = new CsrfTokenRequestAttributeHandler() {
            @Override
            public String resolveCsrfTokenValue(HttpServletRequest request, CsrfToken token) {
                return request.getHeader(token.getHeaderName());
            }
        };
        AuthorizationManager<RequestAuthorizationContext> editorReal = (authentication, context) -> {
            var auth = authentication.get();
            var session = context.getRequest().getAttribute(SesionFilter.SESION);
            return new AuthorizationDecision(auth != null && auth.isAuthenticated()
                    && session instanceof SesionResponse identity
                    && java.util.Set.of("Admin", "Asistente", "Asesor legal").contains(identity.usuario().rol()) && !identity.vistaPrevia().activa());
        };
        String preparaciones = LegacyPreparacionController.RUTA;
        return http.securityMatcher(ROOT, ROOT + "/**", preparaciones, preparaciones + "/**")
                .csrf(csrf -> csrf.csrfTokenRepository(csrfRepository).csrfTokenRequestHandler(handler))
                .httpBasic(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .requestCache(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.IF_REQUIRED))
                .securityContext(context -> context.securityContextRepository(contexts))
                .authorizeHttpRequests(authorize -> authorize
                        .requestMatchers(HttpMethod.POST, ROOT, preparaciones, preparaciones + "/cartera/publicaciones", preparaciones + "/cartera/buscar").access(editorReal)
                        .requestMatchers(HttpMethod.GET, ROOT + "/{id}", ROOT + "/{id}/operations",
                                preparaciones, preparaciones + "/{id}", preparaciones + "/cartera/publicaciones/{sucursal}").access(editorReal)
                        .anyRequest().denyAll())
                .exceptionHandling(exceptions -> exceptions.authenticationEntryPoint(errors).accessDeniedHandler(errors))
                .addFilterBefore(new SesionFilter(sesiones, cookies, errors, vistaPrevia, true), UsernamePasswordAuthenticationFilter.class)
                .build();
    }
}
