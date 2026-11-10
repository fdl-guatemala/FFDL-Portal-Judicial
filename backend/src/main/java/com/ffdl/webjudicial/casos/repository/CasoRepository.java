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

    @Query(value = """
            select c.id as "casoId",
                   coalesce(sum(coalesce(d.capital, 0) + coalesce(d.gastos_administrativos, 0)
                       + coalesce(d.mora, 0) + coalesce(d.gastos_cobranza, 0)
                       + coalesce(d.edictos, 0) + coalesce(d.costas_procesales, 0)), 0) as "totalACobrar",
                   ultima.fecha as "ultimaGestion"
            from casos c
            left join demandados d on d.caso_id = c.id
            left join (
                select caso_id, fecha,
                       row_number() over (partition by caso_id order by fecha desc, id desc) as numero
                from actuaciones
            ) ultima on ultima.caso_id = c.id and ultima.numero = 1
            where (:global = true or c.sucursal_id = :sucursalId)
            group by c.id, ultima.fecha
            """, nativeQuery = true)
    List<CasoResumenProjection> resumenVisibles(boolean global, Integer sucursalId);

    boolean existsBySucursalIdAndCorrelativo(Integer sucursalId, Integer correlativo);
    boolean existsBySucursalIdAndCorrelativoAndIdNot(Integer sucursalId, Integer correlativo, Integer id);
    boolean existsByGrupoId(Integer grupoId);
    boolean existsByGrupoIdAndIdNot(Integer grupoId, Integer id);
}
