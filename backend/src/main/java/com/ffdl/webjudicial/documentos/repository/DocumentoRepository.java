package com.ffdl.webjudicial.documentos.repository;

import com.ffdl.webjudicial.documentos.entity.Documento;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface DocumentoRepository extends JpaRepository<Documento, Integer> {
    @Query("select doc from Documento doc join doc.caso c where (:global = true or c.sucursal.id = :sucursalId) "
            + "and (:casoId is null or c.id = :casoId) "
            + "and (doc.demandadoId is null or exists (select d.id from Demandado d where d.id = doc.demandadoId and d.casoId = c.id)) "
            + "order by doc.subidoEn desc, doc.id desc")
    List<Documento> listarVisibles(boolean global, Integer sucursalId, Integer casoId);

    @Query("select doc from Documento doc join doc.caso c where doc.id = :id and (:global = true or c.sucursal.id = :sucursalId) "
            + "and (doc.demandadoId is null or exists (select d.id from Demandado d where d.id = doc.demandadoId and d.casoId = c.id))")
    Optional<Documento> buscarVisible(Integer id, boolean global, Integer sucursalId);

    List<Documento> findByCasoIdOrderBySubidoEnDescIdDesc(Integer casoId);
}
