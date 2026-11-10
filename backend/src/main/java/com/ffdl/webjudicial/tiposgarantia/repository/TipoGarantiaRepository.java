package com.ffdl.webjudicial.tiposgarantia.repository;

import com.ffdl.webjudicial.tiposgarantia.entity.TipoGarantia;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TipoGarantiaRepository extends JpaRepository<TipoGarantia, Integer> {
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select c from TipoGarantia c where c.id = :id")
    java.util.Optional<TipoGarantia> buscarParaEditar(@org.springframework.data.repository.query.Param("id") Integer id);

    boolean existsByNombre(String nombre);
    boolean existsByNombreAndIdNot(String nombre, Integer id);
}
