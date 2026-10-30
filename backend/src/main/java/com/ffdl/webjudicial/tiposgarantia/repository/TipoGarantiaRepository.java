package com.ffdl.webjudicial.tiposgarantia.repository;

import com.ffdl.webjudicial.tiposgarantia.entity.TipoGarantia;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TipoGarantiaRepository extends JpaRepository<TipoGarantia, Integer> {
    boolean existsByNombre(String nombre);
    boolean existsByNombreAndIdNot(String nombre, Integer id);
}
