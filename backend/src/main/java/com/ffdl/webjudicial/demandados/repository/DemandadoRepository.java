package com.ffdl.webjudicial.demandados.repository;

import com.ffdl.webjudicial.demandados.entity.Demandado;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface DemandadoRepository extends JpaRepository<Demandado, Integer> {
    @Query("select d from Demandado d join d.caso c where (:global = true or c.sucursal.id = :sucursalId) "
            + "and (:casoId is null or c.id = :casoId) order by d.id")
    List<Demandado> listarVisibles(boolean global, Integer sucursalId, Integer casoId);

    @Query("select d from Demandado d join d.caso c where d.id = :id "
            + "and (:global = true or c.sucursal.id = :sucursalId)")
    Optional<Demandado> buscarVisible(Integer id, boolean global, Integer sucursalId);

    @Query("select (count(d) > 0) from Demandado d where d.id = :id and "
            + "(exists (select a.id from Actuacion a where a.demandadoId = d.id) "
            + "or exists (select doc.id from Documento doc where doc.demandadoId = d.id))")
    boolean tieneReferencias(Integer id);

    List<Demandado> findByCasoIdOrderById(Integer casoId);
}
