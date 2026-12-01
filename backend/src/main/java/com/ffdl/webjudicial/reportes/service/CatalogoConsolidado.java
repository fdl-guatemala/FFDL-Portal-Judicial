package com.ffdl.webjudicial.reportes.service;

import com.ffdl.webjudicial.auth.security.AccesoExpedientes.Alcance;
import com.ffdl.webjudicial.reportes.dto.ReporteDto;
import com.ffdl.webjudicial.reportes.service.CatalogoReportes.CampoElegible;
import com.ffdl.webjudicial.reportes.service.CatalogoReportes.Entidad;
import com.ffdl.webjudicial.reportes.service.CatalogoReportes.Tipo;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

final class CatalogoConsolidado {
    private enum Origen {
        EXPEDIENTE("expedientes", "expediente", "Expediente", Set.of(
                "numeroExpediente", "numeroProceso", "numeroAsistenciaFinanciera", "estado", "juzgado",
                "oficial", "tipoJuicio", "tipoGarantia", "fechaTrasladoJuridico", "fechaPresentacionDemanda",
                "cancelado", "transaccion", "totalACobrar")),
        DEMANDADO("demandados", "demandado", "Demandado", Set.of("montoDemanda", "saldoSistema", "totalCobrar")),
        GRUPO("grupos", "grupo", "Grupo", Set.of("nombre")),
        ACTUACION("actuaciones", "actuacion", "Actuación", Set.of()),
        DOCUMENTO("documentos", "documento", "Documento", Set.of());

        final String entidad;
        final String prefijo;
        final String etiqueta;
        final Set<String> anulables;

        Origen(String entidad, String prefijo, String etiqueta, Set<String> anulables) {
            this.entidad = entidad;
            this.prefijo = prefijo;
            this.etiqueta = etiqueta;
            this.anulables = anulables;
        }

        Entidad definicion() {
            return CatalogoReportes.ENTIDADES.stream().filter(e -> e.clave().equals(entidad))
                    .findFirst().orElseThrow();
        }

        String calificar(String campo) {
            return prefijo + "." + campo;
        }
    }

    private record Ruta(String clave, Origen origen, boolean opcional, boolean mismoExpediente) {
        ReporteDto.RutaConsolidada dto() {
            return new ReporteDto.RutaConsolidada(clave, origen.entidad, opcional, mismoExpediente);
        }
    }

    record Campo(String clave, String etiqueta, String expresion, Tipo tipo, boolean ordenable, boolean admiteNulos,
                 String entidadOrigen, String ruta, List<String> alias, String encabezadoExcel) implements CampoElegible {
        ReporteDto.ColumnaConsolidada dto() {
            return new ReporteDto.ColumnaConsolidada(clave, etiqueta, entidadOrigen, ruta, tipo.name(),
                    admiteNulos, operadores(), ordenable, alias);
        }

        ReporteDto.Columna columnaVista() {
            return new ReporteDto.Columna(clave, etiqueta, tipo.name(), operadores(), ordenable);
        }

        private List<String> operadores() {
            var operadores = new ArrayList<>(tipo.operadores);
            if (admiteNulos) OPERADORES_NULOS.forEach(operador -> operadores.add(operador.clave()));
            return List.copyOf(operadores);
        }
    }

    record Perfil(String entidad, List<Ruta> rutas, List<Campo> campos) {
        Campo resolver(String clave) {
            return campos.stream().filter(campo -> campo.clave().equals(clave) || campo.alias().contains(clave))
                    .findFirst().orElse(null);
        }

        ReporteDto.PerfilConsolidado dto() {
            return new ReporteDto.PerfilConsolidado(entidad, rutas.stream().map(Ruta::dto).toList(),
                    campos.stream().map(Campo::dto).toList());
        }
    }

    record OrigenConsulta(String desde, String restriccion) {}

    private static final List<ReporteDto.OperadorNulo> OPERADORES_NULOS = List.of(
            new ReporteDto.OperadorNulo("esNulo", "Está vacío"),
            new ReporteDto.OperadorNulo("noEsNulo", "No está vacío"));

    private static final Ruta EXPEDIENTE = new Ruta("expediente", Origen.EXPEDIENTE, false, false);
    private static final Ruta GRUPO_DEL_EXPEDIENTE = new Ruta("expediente.grupo", Origen.GRUPO, true, false);
    private static final Ruta DEMANDADO_DEL_MISMO_CASO = new Ruta("demandado", Origen.DEMANDADO, true, true);
    private static final Map<String, Perfil> PERFILES = Map.of(
            "expedientes", crear(Origen.EXPEDIENTE, new Ruta("grupo", Origen.GRUPO, true, false)),
            "demandados", crear(Origen.DEMANDADO, EXPEDIENTE, GRUPO_DEL_EXPEDIENTE),
            "grupos", crear(Origen.GRUPO, new Ruta("expediente", Origen.EXPEDIENTE, true, false)),
            "actuaciones", crear(Origen.ACTUACION, EXPEDIENTE, GRUPO_DEL_EXPEDIENTE, DEMANDADO_DEL_MISMO_CASO),
            "documentos", crear(Origen.DOCUMENTO, EXPEDIENTE, GRUPO_DEL_EXPEDIENTE, DEMANDADO_DEL_MISMO_CASO));

    private CatalogoConsolidado() {}

    private static Perfil crear(Origen principal, Ruta... rutas) {
        var campos = new ArrayList<Campo>();
        agregar(campos, principal, principal, null);
        for (var ruta : rutas) agregar(campos, principal, ruta.origen(), ruta);
        return new Perfil(principal.entidad, List.of(rutas), List.copyOf(campos));
    }

    private static void agregar(List<Campo> destino, Origen principal, Origen origen, Ruta ruta) {
        for (var campo : origen.definicion().campos()) {
            var clave = campo.clave();
            // Se publica una sola vez el dato real, aunque el catálogo independiente lo repita.
            if (clave.equals("codigoGrupo") ||
                    (origen != Origen.EXPEDIENTE && (clave.equals("sucursal") || clave.equals("correlativo"))))
                continue;
            if (ruta != null && origen == Origen.DEMANDADO && !clave.equals("nombre")) continue;
            if (ruta != null && clave.equals("totalACobrar") && principal != Origen.DEMANDADO) continue;

            String alias = null;
            if (ruta == null || (origen == Origen.EXPEDIENTE && (clave.equals("sucursal") || clave.equals("correlativo"))))
                alias = clave;
            if (principal == Origen.EXPEDIENTE && origen == Origen.GRUPO && clave.equals("codigo"))
                alias = "codigoGrupo";
            destino.add(new Campo(origen.calificar(clave), campo.etiqueta(), campo.expresion(), campo.tipo(), campo.ordenable(),
                    origen.anulables.contains(clave) || (ruta != null && ruta.opcional()),
                    origen.entidad, ruta == null ? null : ruta.clave(), alias == null ? List.of() : List.of(alias),
                    origen.etiqueta + " · " + campo.etiqueta()));
        }
    }

    static Perfil perfil(Entidad entidad) {
        return PERFILES.get(entidad.clave());
    }

    static List<String> entidadesRelacionadas(ConsultaReporte.HojaValidada hoja) {
        var perfil = perfil(hoja.entidad());
        return hoja.seleccion().camposUsados().map(campo -> perfil.resolver(campo.clave()))
                .filter(campo -> campo.ruta() != null).map(Campo::entidadOrigen).distinct().toList();
    }

    static OrigenConsulta origen(ConsultaReporte.Consolidada hoja, Alcance alcance) {
        var rutasUsadas = hoja.seleccion().camposUsados().map(Campo::ruta)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        var desde = new StringBuilder(hoja.entidad().desde());
        // Las entidades base ya tienen el expediente y su sucursal unidos por PK/FK.
        if (rutasUsadas.contains("expediente")) desde.append(CatalogoReportes.CATALOGOS_EXPEDIENTE);
        if (rutasUsadas.contains("expediente.grupo"))
            desde.append("left join grupos g on g.id = c.grupo_id\n");
        String idAsociado = switch (hoja.entidad().clave()) {
            case "actuaciones" -> "a.demandado_id";
            case "documentos" -> "doc.demandado_id";
            default -> null;
        };
        String restriccion = hoja.entidad().restriccion().apply(alcance);
        if (idAsociado != null) {
            desde.append("left join demandados d on d.id = ").append(idAsociado)
                    .append(" and d.caso_id = c.id\n");
            // La misma unión comprueba el vínculo y resuelve las columnas del demandado.
            restriccion = "(" + idAsociado + " is null or d.id is not null)";
        }
        return new OrigenConsulta(desde.toString(), restriccion);
    }

    static List<ReporteDto.PerfilConsolidado> perfiles() {
        return CatalogoReportes.ENTIDADES.stream().map(CatalogoConsolidado::perfil).map(Perfil::dto).toList();
    }

    static List<ReporteDto.OperadorNulo> operadoresNulos() {
        return OPERADORES_NULOS;
    }

    static boolean esOperadorNulo(String clave) {
        return OPERADORES_NULOS.stream().anyMatch(operador -> operador.clave().equals(clave));
    }
}
