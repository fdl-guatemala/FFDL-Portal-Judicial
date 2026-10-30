package com.ffdl.webjudicial.roles.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RolDto(
        @JsonProperty(access = JsonProperty.Access.READ_ONLY) Integer id,
        @NotBlank @Size(max = 50) String nombre
) {}
