package com.ffdl.webjudicial.categoriasdocumentos.repository;

import com.ffdl.webjudicial.categoriasdocumentos.entity.CategoriaDocumento;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;

import java.util.Optional;

public interface CategoriaDocumentoRepository extends JpaRepository<CategoriaDocumento, Integer> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from CategoriaDocumento c where c.id = :id")
    Optional<CategoriaDocumento> buscarParaEditar(@Param("id") Integer id);
    boolean existsByNombre(String nombre);
    boolean existsByNombreAndIdNot(String nombre, Integer id);
    Optional<CategoriaDocumento> findByNombre(String nombre);
}
