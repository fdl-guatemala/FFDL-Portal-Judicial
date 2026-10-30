package com.ffdl.webjudicial.auditoria.repository;

import com.ffdl.webjudicial.auditoria.entity.Auditoria;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AuditoriaRepository extends JpaRepository<Auditoria, Long> {
    List<Auditoria> findByTablaAndRegistroIdOrderByFechaDesc(String tabla, Integer registroId);
    List<Auditoria> findByTablaOrderByFechaDesc(String tabla);
    List<Auditoria> findByRegistroIdOrderByFechaDesc(Integer registroId);
}
