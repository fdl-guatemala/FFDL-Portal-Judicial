package com.ffdl.webjudicial.roles.repository;

import com.ffdl.webjudicial.roles.entity.Rol;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import jakarta.persistence.LockModeType;

public interface RolRepository extends JpaRepository<Rol, Integer> {
    // Fila estable compartida por todas las operaciones administrativas de usuarios.
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from Rol r where r.nombre = 'Admin'")
    Optional<Rol> bloquearAdmin();

    Optional<Rol> findByNombre(String nombre);
    boolean existsByNombre(String nombre);
    boolean existsByNombreAndIdNot(String nombre, Integer id);
}
