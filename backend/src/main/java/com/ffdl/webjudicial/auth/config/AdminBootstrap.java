package com.ffdl.webjudicial.auth.config;

import com.ffdl.webjudicial.auth.dto.LoginRequest;
import com.ffdl.webjudicial.auth.service.Contrasenas;
import com.ffdl.webjudicial.roles.repository.RolRepository;
import com.ffdl.webjudicial.usuarios.entity.Usuario;
import com.ffdl.webjudicial.usuarios.repository.UsuarioRepository;
import jakarta.validation.Validator;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@ConditionalOnProperty(name = "app.security.bootstrap.enabled", havingValue = "true")
public class AdminBootstrap implements ApplicationRunner {
    private final UsuarioRepository usuarios;
    private final RolRepository roles;
    private final PasswordEncoder encoder;
    private final Validator validator;
    private final String nombre;
    private final String correo;
    private final String contrasena;

    public AdminBootstrap(UsuarioRepository usuarios, RolRepository roles, PasswordEncoder encoder,
                          Validator validator,
                          @Value("${BOOTSTRAP_ADMIN_NOMBRE:}") String nombre,
                          @Value("${BOOTSTRAP_ADMIN_CORREO:}") String correo,
                          @Value("${BOOTSTRAP_ADMIN_PASSWORD:}") String contrasena) {
        this.usuarios = usuarios;
        this.roles = roles;
        this.encoder = encoder;
        this.validator = validator;
        this.nombre = nombre;
        this.correo = correo;
        this.contrasena = contrasena;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (nombre.isBlank() || nombre.length() > 100
                || !validator.validate(new LoginRequest(correo, contrasena, false)).isEmpty()) {
            throw new IllegalStateException("Configura BOOTSTRAP_ADMIN_NOMBRE, BOOTSTRAP_ADMIN_CORREO y BOOTSTRAP_ADMIN_PASSWORD validos");
        }
        Contrasenas.validar(contrasena);
        var existente = usuarios.findByCorreo(correo);
        if (existente.isPresent()) {
            Usuario usuario = existente.get();
            if (!usuario.isActivo() || !"Admin".equals(usuario.getRol().getNombre())
                    || !Contrasenas.esBcrypt(usuario.getContrasenaHash())) {
                throw new IllegalStateException("El correo del bootstrap ya existe y no es un Admin activo con BCrypt; no se modifico");
            }
            return;
        }
        var rol = roles.findByNombre("Admin")
                .orElseThrow(() -> new IllegalStateException("El rol Admin no existe; revisa los roles iniciales"));
        usuarios.save(new Usuario(nombre, correo, encoder.encode(contrasena), rol, null));
    }
}
