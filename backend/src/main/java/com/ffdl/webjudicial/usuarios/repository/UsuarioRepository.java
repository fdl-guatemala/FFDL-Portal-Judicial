package com.ffdl.webjudicial.usuarios.repository;

import com.ffdl.webjudicial.usuarios.entity.Usuario;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UsuarioRepository extends JpaRepository<Usuario, Integer> {
    @EntityGraph(attributePaths = {"rol", "sucursal"})
    Optional<Usuario> findByCorreo(String correo);

    boolean existsByCorreo(String correo);
    long countByRolNombreAndActivoTrue(String nombre);
    boolean existsByCorreoAndIdNot(String correo, Integer id);
}
