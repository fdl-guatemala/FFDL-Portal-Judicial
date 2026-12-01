package com.ffdl.webjudicial.actuaciones.repository;

import com.ffdl.webjudicial.actuaciones.entity.Actuacion;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface ActuacionRepository extends JpaRepository<Actuacion, Integer> {
    // Los vínculos históricos siguen sujetos a pertenencia al expediente.
    @Query("select a from Actuacion a join a.caso c where (:global = true or c.sucursal.id = :sucursalId) "
            + "and (:casoId is null or c.id = :casoId) "
            + "and (a.demandadoId is null or exists (select d.id from Demandado d where d.id = a.demandadoId and d.casoId = c.id)) "
            + "order by a.fecha desc, a.id desc")
    List<Actuacion> listarVisibles(boolean global, Integer sucursalId, Integer casoId);

    // La ficha combina actuaciones del expediente con las vinculadas históricamente al demandado.
    @Query("select a from Actuacion a join a.caso c where (:global = true or c.sucursal.id = :sucursalId) "
            + "and c.id = :casoId and (a.demandadoId is null or a.demandadoId = :demandadoId) "
            + "and exists (select d.id from Demandado d where d.id = :demandadoId and d.casoId = c.id) "
            + "order by a.fecha desc, a.id desc")
    List<Actuacion> historialDemandado(boolean global, Integer sucursalId, Integer casoId, Integer demandadoId);

    @Query("select a from Actuacion a join a.caso c where a.id = :id and (:global = true or c.sucursal.id = :sucursalId) "
            + "and (a.demandadoId is null or exists (select d.id from Demandado d where d.id = a.demandadoId and d.casoId = c.id))")
    Optional<Actuacion> buscarVisible(Integer id, boolean global, Integer sucursalId);

}
