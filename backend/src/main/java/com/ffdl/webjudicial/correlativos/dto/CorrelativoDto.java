package com.ffdl.webjudicial.correlativos.dto;
import jakarta.validation.constraints.*;
public record CorrelativoDto(@NotNull @Min(1) @Max(2147483647) Long siguiente,
                             @NotNull @Min(1) Long anterior) {}
