package com.ffdl.webjudicial.casos.repository;

import java.math.BigDecimal;
import java.time.LocalDate;

public interface CasoResumenProjection {
    Integer getCasoId();
    BigDecimal getTotalACobrar();
    LocalDate getUltimaGestion();
}
