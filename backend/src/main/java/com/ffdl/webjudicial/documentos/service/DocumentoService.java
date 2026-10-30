package com.ffdl.webjudicial.documentos.service;

import com.ffdl.webjudicial.auth.security.AccesoExpedientes;
import com.ffdl.webjudicial.auth.security.AccesoExpedientes.Alcance;
import com.ffdl.webjudicial.casos.service.RelacionesExpediente;
import com.ffdl.webjudicial.documentos.dto.DocumentoDto;
import com.ffdl.webjudicial.documentos.entity.Documento;
import com.ffdl.webjudicial.documentos.repository.DocumentoRepository;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional(readOnly = true)
public class DocumentoService {
    private final DocumentoRepository repository;
    private final AccesoExpedientes acceso;
    private final RelacionesExpediente relaciones;

    public DocumentoService(DocumentoRepository repository, AccesoExpedientes acceso, RelacionesExpediente relaciones) {
        this.repository = repository;
        this.acceso = acceso;
        this.relaciones = relaciones;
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
        Documento documento = new Documento(dto.casoId(), dto.demandadoId(), dto.nombre(), dto.ruta(),
                dto.tipo(), dto.tamanoBytes(), alcance.usuarioId());
        return toDto(repository.save(documento));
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
        documento.setCasoId(dto.casoId());
        documento.setDemandadoId(dto.demandadoId());
        documento.setNombre(dto.nombre());
        documento.setRuta(dto.ruta());
        documento.setTipo(dto.tipo());
        documento.setTamanoBytes(dto.tamanoBytes());
        return toDto(repository.save(documento));
    }

    @Transactional
    public void eliminar(Integer id) { throw AccesoExpedientes.denegado(); }

    private Documento buscar(Integer id, Alcance alcance) {
        return repository.buscarVisible(id, alcance.global(), alcance.sucursalId()).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "Documento no encontrado"));
    }

    private DocumentoDto toDto(Documento d) {
        return new DocumentoDto(d.getId(), d.getCasoId(), d.getDemandadoId(), d.getNombre(), d.getRuta(),
                d.getTipo(), d.getTamanoBytes(), d.getSubidoPor(), d.getSubidoEn());
    }
}
