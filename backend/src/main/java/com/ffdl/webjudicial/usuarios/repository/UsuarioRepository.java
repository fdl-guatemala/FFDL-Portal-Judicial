package com.ffdl.webjudicial.usuarios.repository;

import com.ffdl.webjudicial.usuarios.entity.Usuario;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;

public interface UsuarioRepository extends JpaRepository<Usuario, Integer> {
    @Query("select u.id from Usuario u where u.correo=:correo")
    Optional<Integer> buscarIdPorCorreo(@Param("correo") String correo);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from Usuario u where u.id=:id")
    Optional<Usuario> bloquearPorId(@Param("id") Integer id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from Usuario u where u.correo=:correo")
    Optional<Usuario> bloquearPorCorreo(@Param("correo") String correo);
    @EntityGraph(attributePaths = {"rol", "sucursal"})
    Optional<Usuario> findByCorreo(String correo);

    boolean existsByCorreo(String correo);
    long countByRolNombreAndActivoTrue(String nombre);
    boolean existsByCorreoAndIdNot(String correo, Integer id);
}
