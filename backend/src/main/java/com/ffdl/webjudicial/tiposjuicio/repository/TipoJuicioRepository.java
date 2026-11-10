package com.ffdl.webjudicial.tiposjuicio.repository;

import com.ffdl.webjudicial.tiposjuicio.entity.TipoJuicio;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TipoJuicioRepository extends JpaRepository<TipoJuicio, Integer> {
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select c from TipoJuicio c where c.id = :id")
    java.util.Optional<TipoJuicio> buscarParaEditar(@org.springframework.data.repository.query.Param("id") Integer id);

    boolean existsByNombre(String nombre);
    boolean existsByNombreAndIdNot(String nombre, Integer id);
}
