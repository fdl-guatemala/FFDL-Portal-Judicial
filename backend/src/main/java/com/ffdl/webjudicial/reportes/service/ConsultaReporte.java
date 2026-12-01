package com.ffdl.webjudicial.reportes.service;

import com.ffdl.webjudicial.consultas.PaginacionSql;
import com.ffdl.webjudicial.reportes.service.CatalogoReportes.Campo;
import com.ffdl.webjudicial.reportes.service.CatalogoReportes.CampoElegible;
import com.ffdl.webjudicial.reportes.service.CatalogoReportes.Entidad;
import com.ffdl.webjudicial.reportes.dto.ReporteDto;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.HashSet;
import java.util.List;
import java.util.function.Function;
import java.util.stream.Stream;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;

record ConsultaReporte(Entidad entidad, List<Campo> columnas, List<Filtro<Campo>> filtros, List<Orden<Campo>> orden,
                       int pagina, int tamano) {
    static final int TAMANO_PREDETERMINADO = 25;
    static final int TAMANO_MAXIMO = 100;
    static final int FILTROS_MAXIMOS = 20;
    static final int ORDENAMIENTOS_MAXIMOS = 5;

    private static final ReporteDto.Modalidad INDEPENDIENTE =
            new ReporteDto.Modalidad("independiente", "Independiente", true, true, true);
    private static final ReporteDto.Modalidad CONSOLIDADA =
            new ReporteDto.Modalidad("consolidada", "Consolidada", false, true, true);

    record Filtro<C extends CampoElegible>(C campo, String operador, Object valor) {}
    record Orden<C extends CampoElegible>(C campo, boolean descendente) {}
    record Seleccion<C extends CampoElegible>(List<C> columnas, List<Filtro<C>> filtros, List<Orden<C>> orden) {
        Stream<C> camposUsados() {
            return Stream.of(columnas.stream(), filtros.stream().map(Filtro::campo),
                    orden.stream().map(Orden::campo)).flatMap(stream -> stream);
        }
    }

    sealed interface HojaValidada permits Independiente, Consolidada {
        Entidad entidad();
        Seleccion<? extends CampoElegible> seleccion();
        String modo();
    }

    record Independiente(ConsultaReporte consulta) implements HojaValidada {
        @Override public Entidad entidad() { return consulta.entidad(); }
        @Override public Seleccion<Campo> seleccion() { return consulta.seleccion(); }
        @Override public String modo() { return INDEPENDIENTE.clave(); }
    }

    record Consolidada(Entidad entidad, Seleccion<CatalogoConsolidado.Campo> seleccion,
                       int pagina, int tamano) implements HojaValidada {
        @Override public String modo() { return CONSOLIDADA.clave(); }
    }

    Seleccion<Campo> seleccion() {
        return new Seleccion<>(columnas, filtros, orden);
    }

    static List<ReporteDto.Modalidad> modalidades() {
        return List.of(INDEPENDIENTE, CONSOLIDADA);
    }

    static HojaValidada validarVista(JsonNode solicitud) {
        return validarHoja(solicitud, true);
    }

    static ConsultaReporte validarIndependiente(JsonNode solicitud) {
        if (validarVista(solicitud) instanceof Independiente independiente) return independiente.consulta();
        throw invalido("Se requiere una hoja independiente");
    }

    static List<HojaValidada> validarLibro(JsonNode solicitud) {
        objeto(solicitud, "hojas");
        var hojas = arreglo(solicitud.path("hojas"), 1, CatalogoReportes.ENTIDADES.size()).stream()
                .map(hoja -> validarHoja(hoja, false)).toList();
        if (hojas.stream().map(HojaValidada::entidad).distinct().count() != hojas.size())
            throw invalido("Entidades duplicadas");
        return hojas;
    }

    private static HojaValidada validarHoja(JsonNode solicitud, boolean paginada) {
        if (paginada) objeto(solicitud, "modo", "entidad", "columnas", "filtros", "orden", "pagina", "tamano");
        else objeto(solicitud, "modo", "entidad", "columnas", "filtros", "orden");
        String modo = solicitud.has("modo") ? texto(solicitud.path("modo"), 20) : INDEPENDIENTE.clave();
        if (!modo.equals(INDEPENDIENTE.clave()) && !modo.equals(CONSOLIDADA.clave()))
            throw invalido("Modalidad de reporte no permitida");
        String clave = texto(solicitud.path("entidad"), 50);
        var entidad = CatalogoReportes.ENTIDADES.stream().filter(e -> e.clave().equals(clave)).findFirst()
                .orElseThrow(() -> invalido("Entidad no permitida"));
        int pagina = enteroOpcional(solicitud, "pagina", 0, 0, Integer.MAX_VALUE);
        int tamano = enteroOpcional(solicitud, "tamano", TAMANO_PREDETERMINADO, 1, TAMANO_MAXIMO);
        if (modo.equals(CONSOLIDADA.clave())) {
            var perfil = CatalogoConsolidado.perfil(entidad);
            return new Consolidada(entidad, seleccionar(solicitud, perfil.campos().size(), perfil::resolver),
                    pagina, tamano);
        }
        var seleccion = seleccionar(solicitud, entidad.campos().size(), claveCampo -> entidad.campos().stream()
                .filter(campo -> campo.clave().equals(claveCampo)).findFirst().orElse(null));
        return new Independiente(new ConsultaReporte(entidad, seleccion.columnas(), seleccion.filtros(),
                seleccion.orden(), pagina, tamano));
    }

    private static <C extends CampoElegible> Seleccion<C> seleccionar(
            JsonNode solicitud, int maximoColumnas, Function<String, C> resolver) {
        var columnas = arreglo(solicitud.path("columnas"), 1, maximoColumnas).stream()
                .map(nodo -> campo(resolver, nodo)).toList();
        sinDuplicados(columnas);
        var filtros = opcional(solicitud, "filtros", FILTROS_MAXIMOS).stream()
                .map(nodo -> filtro(resolver, nodo)).toList();
        var orden = opcional(solicitud, "orden", ORDENAMIENTOS_MAXIMOS).stream()
                .map(nodo -> orden(resolver, nodo)).toList();
        sinDuplicados(orden.stream().map(Orden::campo).toList());
        return new Seleccion<>(columnas, filtros, orden);
    }

    private static <C extends CampoElegible> C campo(Function<String, C> resolver, JsonNode nodo) {
        String clave = texto(nodo, 50);
        C campo = resolver.apply(clave);
        if (campo == null) throw invalido("Columna no permitida para la entidad y modalidad");
        return campo;
    }

    private static <C extends CampoElegible> Filtro<C> filtro(Function<String, C> resolver, JsonNode nodo) {
        objeto(nodo, "campo", "operador", "valor");
        var campo = campo(resolver, nodo.path("campo"));
        String operador = texto(nodo.path("operador"), 10);
        if (CatalogoConsolidado.esOperadorNulo(operador)) {
            if (!campo.admiteNulos()) throw invalido("Operador no permitido para la columna y modalidad");
            if (nodo.has("valor") && !nodo.path("valor").isNull())
                throw invalido("El operador de nulidad no acepta valor");
            return new Filtro<>(campo, operador, null);
        }
        if (!campo.tipo().operadores.contains(operador)) throw invalido("Operador no permitido");
        JsonNode valor = nodo.path("valor");
        try {
            Object tipado = switch (campo.tipo()) {
                case TEXTO -> texto(valor, PaginacionSql.TEXTO_MAXIMO);
                case ENTERO -> entero(valor);
                case DECIMAL -> {
                    if (!valor.isNumber()) throw invalido("Se requiere un número");
                    var decimal = valor.decimalValue();
                    if (decimal.precision() > 20 || decimal.scale() < -20 || decimal.scale() > 20)
                        throw invalido("Número fuera del rango admitido");
                    yield decimal;
                }
                case FECHA -> LocalDate.parse(texto(valor, 10));
                case FECHA_HORA -> LocalDateTime.parse(texto(valor, 26));
                case BOOLEANO -> {
                    if (!valor.isBoolean()) throw invalido("Se requiere un booleano");
                    yield valor.booleanValue();
                }
            };
            return new Filtro<>(campo, operador, tipado);
        } catch (DateTimeParseException e) {
            throw invalido("Fecha o fecha y hora inválida");
        }
    }

    private static <C extends CampoElegible> Orden<C> orden(Function<String, C> resolver, JsonNode nodo) {
        objeto(nodo, "campo", "direccion");
        var campo = campo(resolver, nodo.path("campo"));
        if (!campo.ordenable()) throw invalido("Columna no ordenable");
        return switch (texto(nodo.path("direccion"), 4)) {
            case "asc" -> new Orden<>(campo, false);
            case "desc" -> new Orden<>(campo, true);
            default -> throw invalido("Dirección de orden inválida");
        };
    }

    private static void objeto(JsonNode nodo, String... claves) {
        if (!nodo.isObject() || !List.of(claves).containsAll(nodo.propertyNames()))
            throw invalido("La solicitud contiene propiedades no permitidas");
    }

    private static List<JsonNode> arreglo(JsonNode nodo, int minimo, int maximo) {
        if (!nodo.isArray() || nodo.size() < minimo || nodo.size() > maximo)
            throw invalido("Cantidad de elementos inválida");
        return List.copyOf(nodo.values());
    }

    private static List<JsonNode> opcional(JsonNode nodo, String clave, int maximo) {
        return nodo.has(clave) ? arreglo(nodo.path(clave), 0, maximo) : List.of();
    }

    private static String texto(JsonNode nodo, int maximo) {
        if (!nodo.isString() || nodo.asString().isBlank() || !PaginacionSql.textoAcotado(nodo.asString(), maximo))
            throw invalido("Texto inválido");
        return nodo.asString();
    }

    private static int entero(JsonNode nodo) {
        if (!nodo.isIntegralNumber() || !nodo.canConvertToInt()) throw invalido("Se requiere un entero");
        return nodo.intValue();
    }

    private static int enteroOpcional(JsonNode nodo, String clave, int defecto, int minimo, int maximo) {
        int valor = nodo.has(clave) ? entero(nodo.path(clave)) : defecto;
        if (valor < minimo || valor > maximo) throw invalido("Paginación fuera del rango admitido");
        return valor;
    }

    private static void sinDuplicados(List<? extends CampoElegible> campos) {
        if (new HashSet<>(campos).size() != campos.size()) throw invalido("Columnas duplicadas");
    }

    private static ResponseStatusException invalido(String mensaje) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, mensaje);
    }
}
