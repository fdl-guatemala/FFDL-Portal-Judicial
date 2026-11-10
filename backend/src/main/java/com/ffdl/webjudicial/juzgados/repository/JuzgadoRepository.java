package com.ffdl.webjudicial.juzgados.repository;

import com.ffdl.webjudicial.juzgados.entity.Juzgado;
import org.springframework.data.jpa.repository.JpaRepository;

public interface JuzgadoRepository extends JpaRepository<Juzgado, Integer> {
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select c from Juzgado c where c.id = :id")
    java.util.Optional<Juzgado> buscarParaEditar(@org.springframework.data.repository.query.Param("id") Integer id);
    boolean existsByNombreAndIdNot(String nombre, Integer id);
    boolean existsByNombre(String nombre);
}
