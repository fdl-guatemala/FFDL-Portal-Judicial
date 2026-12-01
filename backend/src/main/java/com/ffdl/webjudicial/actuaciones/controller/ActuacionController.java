package com.ffdl.webjudicial.actuaciones.controller;

import com.ffdl.webjudicial.actuaciones.dto.ActuacionDto;
import com.ffdl.webjudicial.actuaciones.service.ActuacionService;
import com.ffdl.webjudicial.actuaciones.service.ListadoActuaciones;
import com.ffdl.webjudicial.consultas.PaginacionSql.Pagina;
import jakarta.validation.Valid;
import java.net.URI;
import java.time.LocalDate;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/actuaciones")
public class ActuacionController {
    private final ActuacionService service;
    private final ListadoActuaciones listado;

    public ActuacionController(ActuacionService service, ListadoActuaciones listado) {
        this.service = service;
        this.listado = listado;
    }

    @GetMapping
    public List<ActuacionDto> listar(@RequestParam(required = false) Integer casoId,
                                    @RequestParam(required = false) Integer demandadoId) {
        return demandadoId == null ? service.listar(casoId) : service.historialDemandado(casoId, demandadoId);
    }

    @GetMapping("/pagina")
    public Pagina<ListadoActuaciones.Fila> pagina(
            @RequestParam(defaultValue = "") String q,
            @RequestParam(required = false) Integer casoId, @RequestParam(required = false) Integer demandadoId,
            @RequestParam(defaultValue = "") String alcance,
            @RequestParam(required = false) LocalDate desde, @RequestParam(required = false) LocalDate hasta,
            @RequestParam(defaultValue = "fecha-desc") String orden,
            @RequestParam(defaultValue = "1") int pagina, @RequestParam(defaultValue = "10") int tamano) {
        return listado.listar(new ListadoActuaciones.Filtro(q, casoId, demandadoId, alcance,
                desde, hasta, orden, pagina, tamano));
    }

    @GetMapping("/referencias/expedientes")
    public ListadoActuaciones.Referencias<ListadoActuaciones.CasoReferencia> expedientes(
            @RequestParam(defaultValue = "") String q, @RequestParam(defaultValue = "1") int pagina,
            @RequestParam(required = false) Integer elegida) {
        return listado.expedientes(q, pagina, elegida);
    }

    @GetMapping("/referencias/demandados")
    public ListadoActuaciones.Referencias<ListadoActuaciones.DemandadoReferencia> demandados(
            @RequestParam(defaultValue = "") String q, @RequestParam(defaultValue = "1") int pagina,
            @RequestParam(required = false) Integer elegida, @RequestParam(required = false) Integer casoId) {
        return listado.demandados(q, pagina, elegida, casoId);
    }

    @GetMapping("/{id}")
    public ActuacionDto obtener(@PathVariable Integer id) { return service.obtener(id); }

    @PostMapping
    public ResponseEntity<ActuacionDto> crear(@Valid @RequestBody ActuacionDto dto) {
        ActuacionDto creado = service.crear(dto);
        return ResponseEntity.created(URI.create("/api/actuaciones/" + creado.id())).body(creado);
    }

    @PutMapping("/{id}")
    public ActuacionDto actualizar(@PathVariable Integer id, @Valid @RequestBody ActuacionDto dto) {
        return service.actualizar(id, dto);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> eliminar(@PathVariable Integer id) {
        service.eliminar(id);
        return ResponseEntity.noContent().build();
    }
}
