package com.ffdl.webjudicial.correlativos.repository;
import com.ffdl.webjudicial.correlativos.entity.CorrelativoSucursal;
import java.util.Optional;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;
public interface CorrelativoRepository extends JpaRepository<CorrelativoSucursal,Integer> {
    @Modifying
    @Query(value="insert into correlativos_sucursal(sucursal_id,siguiente) values (:id,:siguiente) on conflict (sucursal_id) do nothing",nativeQuery=true)
    void inicializar(@Param("id") Integer id,@Param("siguiente") Long siguiente);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from CorrelativoSucursal c where c.sucursalId=:id")
    Optional<CorrelativoSucursal> bloquear(@Param("id") Integer id);
}
