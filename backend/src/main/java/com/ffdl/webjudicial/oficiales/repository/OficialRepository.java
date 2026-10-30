package com.ffdl.webjudicial.oficiales.repository;

import com.ffdl.webjudicial.oficiales.entity.Oficial;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OficialRepository extends JpaRepository<Oficial, Integer> {
    boolean existsByNombre(String nombre);
    boolean existsByNombreAndIdNot(String nombre, Integer id);
}
