package com.ffdl.webjudicial.historico.config;

import com.ffdl.webjudicial.historico.controller.HistoricalPreviewController;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.web.multipart.support.StandardServletMultipartResolver;

@Configuration(proxyBeanMethods = false)
@EnableScheduling
public class HistoricalPreviewMultipart {
    @Bean
    StandardServletMultipartResolver multipartResolver(
            @Value("${spring.servlet.multipart.resolve-lazily:false}") boolean lazy,
            @Value("${spring.servlet.multipart.strict-servlet-compliance:false}") boolean strict) {
        var resolver = new StandardServletMultipartResolver() {
            @Override public boolean isMultipart(HttpServletRequest request) {
                String path = request.getRequestURI().substring(request.getContextPath().length());
                // Esta ruta lee un único archivo en streaming. El resto conserva el resolver del servlet.
                return !("POST".equals(request.getMethod()) && HistoricalPreviewController.PATH.equals(path))
                        && super.isMultipart(request);
            }
        };
        resolver.setResolveLazily(lazy);
        resolver.setStrictServletCompliance(strict);
        return resolver;
    }
}
