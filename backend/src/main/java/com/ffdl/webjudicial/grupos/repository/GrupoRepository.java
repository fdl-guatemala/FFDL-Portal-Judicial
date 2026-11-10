package com.ffdl.webjudicial.grupos.repository;

import com.ffdl.webjudicial.grupos.entity.Grupo;
import java.util.List;
import java.util.Optional;
import java.util.Collection;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface GrupoRepository extends JpaRepository<Grupo, Integer> {
    @Query("select g from Grupo g where :admin = true or exists (select c.id from Caso c "
            + "where c.grupo = g and (:global = true or c.sucursal.id = :sucursalId)) order by g.id")
    List<Grupo> listarVisibles(boolean admin, boolean global, Integer sucursalId);

    @Query("select g from Grupo g where g.id = :id and (:admin = true or exists (select c.id from Caso c "
            + "where c.grupo = g and (:global = true or c.sucursal.id = :sucursalId)))")
    Optional<Grupo> buscarVisible(Integer id, boolean admin, boolean global, Integer sucursalId);

    @Query("select c.grupo.id as grupoId, c.id as casoId from Caso c where c.grupo.id in :grupoIds")
    List<GrupoCasoProjection> casosPorGrupos(Collection<Integer> grupoIds);

    boolean existsByCodigo(String codigo);
    boolean existsByCodigoAndIdNot(String codigo, Integer id);

    default void validarCodigo(String codigo, Integer id) {
        boolean existe = id == null ? existsByCodigo(codigo) : existsByCodigoAndIdNot(codigo, id);
        if (existe) throw new org.springframework.web.server.ResponseStatusException(
                org.springframework.http.HttpStatus.CONFLICT, "Ya existe un grupo con ese codigo");
    }
}
