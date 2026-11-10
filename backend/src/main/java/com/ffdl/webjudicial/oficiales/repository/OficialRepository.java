package com.ffdl.webjudicial.oficiales.repository;

import com.ffdl.webjudicial.oficiales.entity.Oficial;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OficialRepository extends JpaRepository<Oficial, Integer> {
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select c from Oficial c where c.id = :id")
    java.util.Optional<Oficial> buscarParaEditar(@org.springframework.data.repository.query.Param("id") Integer id);

    boolean existsByNombre(String nombre);
    boolean existsByNombreAndIdNot(String nombre, Integer id);
}
