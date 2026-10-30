package com.ffdl.webjudicial.auth.security;

import com.ffdl.webjudicial.auth.service.UsuarioSecurityService;
import java.util.List;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

@Component
public class UsuarioJwtConverter implements Converter<Jwt, AbstractAuthenticationToken> {
    private final UsuarioSecurityService usuarios;

    public UsuarioJwtConverter(UsuarioSecurityService usuarios) { this.usuarios = usuarios; }

    @Override
    public AbstractAuthenticationToken convert(Jwt jwt) {
        try {
            // Se consultan estado y rol actuales: desactivar o cambiar el rol tiene efecto inmediato.
            var usuario = usuarios.porId(Integer.valueOf(jwt.getSubject()));
            var authorities = List.of(new SimpleGrantedAuthority("ROLE_" + usuario.rol()));
            return new JwtAuthenticationToken(jwt, authorities, usuario.id().toString());
        } catch (AuthenticationException | IllegalArgumentException exception) {
            throw new OAuth2AuthenticationException(new OAuth2Error("invalid_token"));
        }
    }
}
