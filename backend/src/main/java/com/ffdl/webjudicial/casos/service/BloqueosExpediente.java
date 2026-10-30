package com.ffdl.webjudicial.casos.service;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.util.Arrays;
import java.util.Objects;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Orden compartido: actuacion/documento propio, demandados, casos, grupos; IDs ascendentes. */
@Service
@Transactional(propagation = Propagation.MANDATORY)
public class BloqueosExpediente {
    private final EntityManager em;

    public BloqueosExpediente(EntityManager em) { this.em = em; }

    public void bloquear(Class<?> tipo, Integer... ids) {
        em.createNativeQuery("SET LOCAL lock_timeout = '5s'").executeUpdate();
        Arrays.stream(ids).filter(Objects::nonNull).distinct().sorted().forEach(id -> {
            Object entidad = em.find(tipo, id);
            if (entidad == null) throw RelacionesExpediente.noEncontrado(tipo.getSimpleName());
            // find puede devolver una instancia leida antes de esperar: refresh revalida sus valores.
            em.refresh(entidad, LockModeType.PESSIMISTIC_WRITE);
        });
    }
}
