package com.ffdl.webjudicial.auth.service;

import com.ffdl.webjudicial.auth.dto.LoginRequest;
import com.ffdl.webjudicial.auth.dto.LoginResponse;
import java.time.Duration;
import java.time.Instant;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.stereotype.Service;

@Service
public class AuthService {
    private final AuthenticationManager authenticationManager;
    private final UsuarioSecurityService usuarios;
    private final JwtEncoder encoder;
    private final Duration ttl;

    public AuthService(AuthenticationManager authenticationManager, UsuarioSecurityService usuarios,
                       JwtEncoder encoder, @Value("${app.security.jwt.ttl}") Duration ttl) {
        if (ttl.isNegative() || ttl.isZero() || ttl.compareTo(Duration.ofHours(24)) > 0) {
            throw new IllegalArgumentException("JWT_TTL debe ser mayor que cero y menor o igual a 24 horas");
        }
        this.authenticationManager = authenticationManager;
        this.usuarios = usuarios;
        this.encoder = encoder;
        this.ttl = ttl;
    }

    public LoginResponse login(LoginRequest request) {
        Contrasenas.validar(request.contrasena());
        authenticationManager.authenticate(UsernamePasswordAuthenticationToken
                .unauthenticated(request.correo(), request.contrasena()));
        var usuario = usuarios.porCorreo(request.correo());
        Instant now = Instant.now();
        var claims = JwtClaimsSet.builder().issuer("webjudicial").subject(usuario.id().toString())
                .issuedAt(now).expiresAt(now.plus(ttl)).build();
        String token = encoder.encode(JwtEncoderParameters.from(
                JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();
        return new LoginResponse(token, "Bearer", ttl.toSeconds(), usuario);
    }
}
