package com.ffdl.webjudicial.documentos.service;

import com.ffdl.webjudicial.auth.security.AccesoExpedientes;
import com.ffdl.webjudicial.auth.security.AccesoExpedientes.Alcance;
import com.ffdl.webjudicial.casos.service.RelacionesExpediente;
import com.ffdl.webjudicial.casos.service.Versiones;
import com.ffdl.webjudicial.documentos.dto.DocumentoDto;
import com.ffdl.webjudicial.documentos.entity.Documento;
import com.ffdl.webjudicial.documentos.repository.DocumentoRepository;
import com.ffdl.webjudicial.categoriasdocumentos.entity.CategoriaDocumento;
import com.ffdl.webjudicial.categoriasdocumentos.repository.CategoriaDocumentoRepository;
import java.util.List;
import java.util.Map;
import java.util.LinkedHashMap;
import com.ffdl.webjudicial.auditoria.service.AuditoriaService;
import com.ffdl.webjudicial.auditoria.dto.AuditoriaDto;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Service
@Transactional(readOnly = true)
public class DocumentoService {
    private final DocumentoRepository repository;
    private final AccesoExpedientes acceso;
    private final RelacionesExpediente relaciones;
    private final AuditoriaService auditoria;
    private final DocumentoStorageService storage;
    private final CategoriaDocumentoRepository categorias;
    private static final Logger log = LoggerFactory.getLogger(DocumentoService.class);
    public DocumentoService(DocumentoRepository repository, AccesoExpedientes acceso, RelacionesExpediente relaciones,
                            AuditoriaService auditoria, DocumentoStorageService storage,
                            CategoriaDocumentoRepository categorias) {
        this.repository = repository;
        this.acceso = acceso;
        this.relaciones = relaciones;
        this.auditoria = auditoria;
        this.storage = storage;
        this.categorias = categorias;
    }

    public List<DocumentoDto> listar(Integer casoId) {
        var alcance = acceso.lectura();
        if (casoId != null) relaciones.caso(casoId, alcance);
        List<Documento> documentos = repository.listarVisibles(alcance.global(), alcance.sucursalId(), casoId);
        return documentos.stream().map(this::toDto).toList();
    }

    public DocumentoDto obtener(Integer id) { return toDto(buscar(id, acceso.lectura())); }

    @Transactional
    public DocumentoDto crear(DocumentoDto dto) {
        var alcance = acceso.escritura();
        relaciones.caso(dto.casoId(), alcance);
        relaciones.demandado(dto.demandadoId(), dto.casoId(), alcance);
        relaciones.protegerDemandados(dto.demandadoId());
        relaciones.protegerCasos(dto.casoId());
        alcance = acceso.escritura();
        relaciones.caso(dto.casoId(), alcance);
        relaciones.demandado(dto.demandadoId(), dto.casoId(), alcance);
        CategoriaDocumento categoria = categoria(dto.categoriaId());
        Documento documento = new Documento(dto.casoId(), dto.demandadoId(), dto.nombre(), dto.ruta(),
                dto.tipo(), categoria.getId(), dto.tamanoBytes(), alcance.usuarioId());
        documento.setCategoria(categoria);
        repository.save(documento);
        auditoria.crear(new AuditoriaDto(null, alcance.usuarioId(), "CREAR", "documentos", documento.getId(), null, valores(documento), null));
        return toDto(documento);
    }

    @Transactional
    public DocumentoDto crear(MultipartFile archivo, Integer casoId, Integer demandadoId, Integer categoriaId) {
        var alcance = acceso.escritura();
        relaciones.caso(casoId, alcance);
        relaciones.demandado(demandadoId, casoId, alcance);
        relaciones.protegerDemandados(demandadoId);
        relaciones.protegerCasos(casoId);
        alcance = acceso.escritura();
        relaciones.caso(casoId, alcance);
        relaciones.demandado(demandadoId, casoId, alcance);

        CategoriaDocumento categoria = categorias.findById(categoriaId).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.BAD_REQUEST, "Categoría de documento no encontrada"));
        String nombreArchivo = nombreOriginal(archivo);
        String tipo = tipo(archivo);
        String uuid = storage.guardar(archivo);
        try {
            Documento documento = new Documento(casoId, demandadoId, nombreArchivo, uuid, tipo,
                    categoria.getId(), tamano(archivo), alcance.usuarioId());
            documento.setCategoria(categoria);
            repository.saveAndFlush(documento);
            auditoria.crear(new AuditoriaDto(null, alcance.usuarioId(), "CREAR", "documentos",
                    documento.getId(), null, valores(documento), null));
            return toDto(documento);
        } catch (RuntimeException exception) {
            eliminarTrasFallo(uuid, exception);
            throw exception;
        }
    }

    public DocumentoArchivo archivo(Integer id) {
        Documento documento = buscar(id, acceso.lectura());
        Resource recurso = storage.cargarComoRecurso(documento.getRuta());
        MediaType mediaType = MediaType.parseMediaType(documento.getTipo());
        return new DocumentoArchivo(recurso, documento.getNombre(), mediaType);
    }

    private String nombreOriginal(MultipartFile archivo) {
        String nombre = archivo == null ? null : archivo.getOriginalFilename();
        if (nombre == null || nombre.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El nombre original del archivo es obligatorio");
        }
        try {
            String seguro = java.nio.file.Paths.get(nombre).getFileName().toString();
            if (seguro.isBlank() || seguro.length() > 255) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Nombre de archivo invalido");
            }
            return seguro;
        } catch (java.nio.file.InvalidPathException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Nombre de archivo invalido", exception);
        }
    }

    private String tipo(MultipartFile archivo) {
        String nombre = nombreOriginal(archivo).toLowerCase(java.util.Locale.ROOT);
        if (nombre.endsWith(".pdf")) return MediaType.APPLICATION_PDF_VALUE;
        if (nombre.endsWith(".png")) return MediaType.IMAGE_PNG_VALUE;
        return MediaType.IMAGE_JPEG_VALUE;
    }

    private int tamano(MultipartFile archivo) {
        long tamano = archivo.getSize();
        if (tamano <= 0 || tamano > Integer.MAX_VALUE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Tamaño de archivo invalido");
        }
        return (int) tamano;
    }

    private void eliminarTrasFallo(String uuid, RuntimeException original) {
        try {
            storage.eliminar(uuid);
        } catch (RuntimeException limpieza) {
            log.error("No se pudo limpiar el archivo {} tras fallar la persistencia", uuid, limpieza);
            original.addSuppressed(limpieza);
        }
    }

    @Transactional
    public DocumentoDto actualizar(Integer id, DocumentoDto dto) {
        var alcance = acceso.escritura();
        Documento documento = buscar(id, alcance);
        relaciones.protegerDocumentos(id);
        documento = buscar(id, alcance);
        relaciones.caso(dto.casoId(), alcance);
        relaciones.demandado(dto.demandadoId(), dto.casoId(), alcance);
        relaciones.protegerDemandados(documento.getDemandadoId(), dto.demandadoId());
        relaciones.protegerCasos(documento.getCasoId(), dto.casoId());
        alcance = acceso.escritura();
        documento = buscar(id, alcance);
        relaciones.caso(dto.casoId(), alcance);
        relaciones.demandado(dto.demandadoId(), dto.casoId(), alcance);
        Versiones.exigir(dto.version(), documento.getVersion());
        var anterior = valores(documento);
        documento.setCasoId(dto.casoId());
        documento.setDemandadoId(dto.demandadoId());
        documento.setNombre(dto.nombre());
        documento.setRuta(dto.ruta());
        documento.setTipo(dto.tipo());
        CategoriaDocumento categoria = categoria(dto.categoriaId());
        documento.setCategoriaId(categoria.getId());
        documento.setCategoria(categoria);
        documento.setTamanoBytes(dto.tamanoBytes());
        if (!anterior.equals(valores(documento))) {
            auditoria.crear(new AuditoriaDto(null, alcance.usuarioId(), "MODIFICAR", "documentos", id, anterior, valores(documento), null));
        }
        repository.saveAndFlush(documento);
        return toDto(documento);
    }

    @Transactional
    public void eliminar(Integer id) { throw AccesoExpedientes.denegado(); }

    private Documento buscar(Integer id, Alcance alcance) {
        return repository.buscarVisible(id, alcance.global(), alcance.sucursalId()).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "Documento no encontrado"));
    }

    private CategoriaDocumento categoria(Integer id) {
        if (id == null) {
            return categorias.findByNombre("Otro").orElseThrow(() ->
                    new ResponseStatusException(HttpStatus.BAD_REQUEST, "Categoría de documento no encontrada"));
        }
        return categorias.findById(id).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.BAD_REQUEST, "Categoría de documento no encontrada"));
    }

    private Map<String, Object> valores(Documento d) {
        Map<String, Object> v = new LinkedHashMap<>();
        v.put("casoId", d.getCasoId());
        v.put("demandadoId", d.getDemandadoId());
        v.put("nombre", d.getNombre());
        v.put("ruta", d.getRuta());
        v.put("tipo", d.getTipo());
        v.put("categoriaId", d.getCategoriaId());
        v.put("categoria", d.getCategoria().getNombre());
        v.put("tamanoBytes", d.getTamanoBytes());
        v.put("subidoPor", d.getSubidoPor());
        return v;
    }

    private DocumentoDto toDto(Documento d) {
        return new DocumentoDto(d.getId(), d.getCasoId(), d.getDemandadoId(), d.getNombre(), d.getRuta(),
                d.getTipo(), d.getCategoriaId(), d.getCategoria().getNombre(), d.getTamanoBytes(),
                d.getSubidoPor(), d.getSubidoEn(), d.getVersion());
    }

    public record DocumentoArchivo(Resource recurso, String nombre, MediaType mediaType) {}
}
