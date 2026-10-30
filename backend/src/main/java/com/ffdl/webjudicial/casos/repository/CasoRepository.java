package com.ffdl.webjudicial.casos.repository;

import com.ffdl.webjudicial.casos.entity.Caso;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface CasoRepository extends JpaRepository<Caso, Integer> {
    @Query("select c from Caso c where (:global = true or c.sucursal.id = :sucursalId) order by c.id")
    List<Caso> listarVisibles(boolean global, Integer sucursalId);

    @Query("select c from Caso c where c.id = :id and (:global = true or c.sucursal.id = :sucursalId)")
    Optional<Caso> buscarVisible(Integer id, boolean global, Integer sucursalId);

    boolean existsBySucursalIdAndCorrelativo(Integer sucursalId, Integer correlativo);
    boolean existsBySucursalIdAndCorrelativoAndIdNot(Integer sucursalId, Integer correlativo, Integer id);
    boolean existsByGrupoId(Integer grupoId);
    boolean existsByGrupoIdAndIdNot(Integer grupoId, Integer id);
}
