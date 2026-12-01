package com.ffdl.webjudicial.casos.repository;

import com.ffdl.webjudicial.casos.entity.Caso;
import com.ffdl.webjudicial.demandados.repository.TotalFinancieroSql;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface CasoRepository extends JpaRepository<Caso, Integer> {
    @Query("select c from Caso c where (:global = true or c.sucursal.id = :sucursalId) order by c.id")
    List<Caso> listarVisibles(boolean global, Integer sucursalId);

    @Query("select c from Caso c where c.id = :id and (:global = true or c.sucursal.id = :sucursalId)")
    Optional<Caso> buscarVisible(Integer id, boolean global, Integer sucursalId);

    @Query(value = "select c.id as \"casoId\", " + TotalFinancieroSql.EXPEDIENTE + """
                as "totalACobrar", ultima.fecha as "ultimaGestion"
            from casos c
            left join (
                select caso_id, fecha,
                       row_number() over (partition by caso_id order by fecha desc, id desc) as numero
                from actuaciones
            ) ultima on ultima.caso_id = c.id and ultima.numero = 1
            where (:global = true or c.sucursal_id = :sucursalId)
            """, nativeQuery = true)
    List<CasoResumenProjection> resumenVisibles(boolean global, Integer sucursalId);

    @Query(value = """
            select case when not exists (
                select 1 from casos where sucursal_id = :sucursal and correlativo = :inicio
            ) then cast(:inicio as bigint) else (
                select cast(ocupado.numero as bigint) + 1
                from (
                    select correlativo as numero, lead(correlativo) over (order by correlativo) as siguiente
                    from casos where sucursal_id = :sucursal and correlativo >= :inicio
                ) ocupado
                where ocupado.siguiente is distinct from cast(ocupado.numero as bigint) + 1
                order by ocupado.numero limit 1
            ) end
            """, nativeQuery = true)
    long primerCorrelativoLibre(Integer sucursal, int inicio);

    boolean existsBySucursalIdAndCorrelativo(Integer sucursalId, Integer correlativo);
    boolean existsBySucursalIdAndCorrelativoAndIdNot(Integer sucursalId, Integer correlativo, Integer id);
    boolean existsByGrupoId(Integer grupoId);
    boolean existsByGrupoIdAndIdNot(Integer grupoId, Integer id);
}
