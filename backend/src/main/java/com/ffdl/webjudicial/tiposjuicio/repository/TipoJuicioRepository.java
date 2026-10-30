package com.ffdl.webjudicial.tiposjuicio.repository;

import com.ffdl.webjudicial.tiposjuicio.entity.TipoJuicio;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TipoJuicioRepository extends JpaRepository<TipoJuicio, Integer> {
    boolean existsByNombre(String nombre);
    boolean existsByNombreAndIdNot(String nombre, Integer id);
}
