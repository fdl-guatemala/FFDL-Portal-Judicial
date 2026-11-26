package com.ffdl.webjudicial.legacy.service;

import java.util.UUID;

@FunctionalInterface
public interface LegacyDisposicionPermisos {
    enum Facultad { PROPIETARIO, REVISOR, APROBADOR, EJECUTOR }

    boolean permite(int actor, Facultad facultad, UUID lote);
}
