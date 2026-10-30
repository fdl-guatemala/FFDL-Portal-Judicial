package com.ffdl.webjudicial.auth.service;

import com.ffdl.webjudicial.auth.dto.UsuarioAutenticadoDto;
import com.ffdl.webjudicial.usuarios.entity.Usuario;
import com.ffdl.webjudicial.usuarios.repository.UsuarioRepository;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class UsuarioSecurityService implements UserDetailsService {
    private final UsuarioRepository repository;

    public UsuarioSecurityService(UsuarioRepository repository) { this.repository = repository; }

    @Override
    public UserDetails loadUserByUsername(String correo) {
        Usuario usuario = repository.findByCorreo(correo)
                .orElseThrow(() -> new UsernameNotFoundException("Credenciales invalidas"));
        // Los formatos anteriores nunca se interpretan como contrasenas en texto plano.
        if (!Contrasenas.esBcrypt(usuario.getContrasenaHash())) {
            throw new BadCredentialsException("Credenciales invalidas");
        }
        return User.withUsername(usuario.getCorreo()).password(usuario.getContrasenaHash())
                .authorities("ROLE_" + usuario.getRol().getNombre()).disabled(!usuario.isActivo()).build();
    }

    public UsuarioAutenticadoDto porCorreo(String correo) {
        return toDto(repository.findByCorreo(correo)
                .orElseThrow(() -> new BadCredentialsException("Credenciales invalidas")));
    }

    public UsuarioAutenticadoDto porId(Integer id) {
        return toDto(repository.findById(id)
                .orElseThrow(() -> new BadCredentialsException("Credenciales invalidas")));
    }

    private UsuarioAutenticadoDto toDto(Usuario usuario) {
        if (!usuario.isActivo()) throw new DisabledException("Credenciales invalidas");
        return new UsuarioAutenticadoDto(usuario.getId(), usuario.getNombre(), usuario.getCorreo(),
                usuario.getRol().getId(), usuario.getRol().getNombre(),
                usuario.getSucursal() == null ? null : usuario.getSucursal().getId());
    }
}
