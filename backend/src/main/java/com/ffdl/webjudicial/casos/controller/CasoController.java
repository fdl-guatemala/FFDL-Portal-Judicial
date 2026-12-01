package com.ffdl.webjudicial.casos.controller;

import com.ffdl.webjudicial.casos.dto.CasoDto;
import com.ffdl.webjudicial.casos.dto.CasoActualizacionDto;
import com.ffdl.webjudicial.casos.service.CasoService;
import com.ffdl.webjudicial.casos.service.ListadoExpedientes;
import com.ffdl.webjudicial.consultas.PaginacionSql.Pagina;
import jakarta.validation.Valid;
import java.net.URI;
import java.time.LocalDate;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/casos")
public class CasoController {
    private final CasoService service;
    private final ListadoExpedientes listado;

    public CasoController(CasoService service, ListadoExpedientes listado) {
        this.service = service;
        this.listado = listado;
    }

    @GetMapping
    public List<CasoDto> listar() { return service.listar(); }

    @GetMapping("/pagina")
    public Pagina<ListadoExpedientes.Fila> pagina(
            @RequestParam(defaultValue = "") String q, @RequestParam(required = false) Integer sucursalId,
            @RequestParam(defaultValue = "") String estado, @RequestParam(required = false) Integer tipoJuicioId,
            @RequestParam(required = false) LocalDate desde, @RequestParam(required = false) LocalDate hasta,
            @RequestParam(defaultValue = "correlativo") String orden,
            @RequestParam(defaultValue = "false") boolean descendente,
            @RequestParam(defaultValue = "1") int pagina, @RequestParam(defaultValue = "5") int tamano) {
        return listado.listar(new ListadoExpedientes.Filtro(q, sucursalId, estado, tipoJuicioId,
                desde, hasta, orden, descendente, pagina, tamano));
    }

    @GetMapping("/{id}")
    public CasoDto obtener(@PathVariable Integer id) { return service.obtener(id); }

    @PostMapping
    public ResponseEntity<CasoDto> crear(@Valid @RequestBody CasoActualizacionDto dto) {
        CasoDto creado = service.crear(dto.valores(), dto.presentes());
        return ResponseEntity.created(URI.create("/api/casos/" + creado.id())).body(creado);
    }

    @PutMapping("/{id}")
    public CasoDto actualizar(@PathVariable Integer id, @Valid @RequestBody CasoActualizacionDto dto) {
        return service.actualizar(id, dto.valores(), dto.presentes());
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> eliminar(@PathVariable Integer id) {
        service.eliminar(id);
        return ResponseEntity.noContent().build();
    }
}
