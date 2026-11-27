package com.ffdl.webjudicial.casos.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.Set;
import java.util.TreeSet;
import tools.jackson.core.JsonParser;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.ValueDeserializer;
import tools.jackson.databind.annotation.JsonDeserialize;

/** Mantiene el JSON plano del PUT y distingue propiedad omitida de NULL explicito. */
@JsonDeserialize(using = CasoActualizacionDto.Lector.class)
public record CasoActualizacionDto(@NotNull @Valid CasoDto valores, Set<String> presentes) {
    public CasoActualizacionDto { presentes=Set.copyOf(presentes); }
    public static final class Lector extends ValueDeserializer<CasoActualizacionDto> {
        @Override public CasoActualizacionDto deserialize(JsonParser parser, DeserializationContext context) {
            var tree=context.readTree(parser);
            if(!tree.isObject())return context.reportInputMismatch(CasoActualizacionDto.class,"Se requiere un objeto de expediente");
            var presentes=new TreeSet<String>();
            for(String field:Set.of("cancelado","transaccion","estadoId","grupoId"))if(tree.has(field))presentes.add(field);
            return new CasoActualizacionDto(context.readTreeAsValue(tree,CasoDto.class),presentes);
        }
    }
}
