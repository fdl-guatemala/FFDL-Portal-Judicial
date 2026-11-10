package com.ffdl.webjudicial.correlativos.service;
import com.ffdl.webjudicial.correlativos.repository.CorrelativoRepository;
import com.ffdl.webjudicial.correlativos.dto.CorrelativoDto;
import com.ffdl.webjudicial.casos.repository.CasoRepository;
import com.ffdl.webjudicial.sucursales.repository.SucursalRepository;
import com.ffdl.webjudicial.auth.security.AccesoExpedientes;
import com.ffdl.webjudicial.auditoria.service.AuditoriaService;
import com.ffdl.webjudicial.auditoria.dto.AuditoriaDto;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
@Service
@Transactional(readOnly=true)
public class CorrelativoService {
    private final CorrelativoRepository repository;
    private final CasoRepository casos;
    private final SucursalRepository sucursales;
    private final AccesoExpedientes acceso;
    private final AuditoriaService auditoria;
    private final long inicial;
    public CorrelativoService(CorrelativoRepository repository,CasoRepository casos,SucursalRepository sucursales,
            AccesoExpedientes acceso,AuditoriaService auditoria,@Value("${app.casos.correlativo-actual-inicial:350}") long actual) {
        if(actual<0 || actual>=Integer.MAX_VALUE) throw new IllegalArgumentException("Correlativo inicial fuera de rango");
        this.repository=repository;this.casos=casos;this.sucursales=sucursales;
        this.acceso=acceso;this.auditoria=auditoria;this.inicial=actual+1;
    }
    public CorrelativoDto obtener(Integer sucursal) {
        acceso.administracion(); exigirSucursal(sucursal);
        long siguiente=repository.findById(sucursal).map(c->c.getSiguiente()).orElse(inicial);
        return new CorrelativoDto(siguiente,siguiente);
    }
    @Transactional(propagation=Propagation.MANDATORY)
    public int asignar(Integer sucursal) {
        var alcance=acceso.escritura();
        if(!alcance.global() && !sucursal.equals(alcance.sucursalId())) throw AccesoExpedientes.denegado();
        exigirSucursal(sucursal);
        repository.inicializar(sucursal,inicial);
        var contador=repository.bloquear(sucursal).orElseThrow();
        long numero=contador.getSiguiente();
        while(numero<=Integer.MAX_VALUE && casos.existsBySucursalIdAndCorrelativo(sucursal,(int)numero)) numero++;
        if(numero>Integer.MAX_VALUE) throw new ResponseStatusException(HttpStatus.CONFLICT,"Numeración agotada para la sucursal");
        contador.setSiguiente(numero+1);
        return (int)numero;
    }
    @Transactional
    public CorrelativoDto configurar(Integer sucursal,CorrelativoDto dto) {
        var alcance=acceso.escrituraAdministrativa(); exigirSucursal(sucursal);
        if(dto==null || dto.siguiente()==null || dto.anterior()==null || dto.siguiente()<1 || dto.siguiente()>Integer.MAX_VALUE)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Indique un siguiente correlativo válido");
        repository.inicializar(sucursal,inicial);
        var contador=repository.bloquear(sucursal).orElseThrow();
        long anterior=contador.getSiguiente();
        if(anterior!=dto.anterior()) throw new ResponseStatusException(HttpStatus.CONFLICT,"La configuración cambió; vuelva a consultar");
        if(casos.existsBySucursalIdAndCorrelativo(sucursal,dto.siguiente().intValue()))
            throw new ResponseStatusException(HttpStatus.CONFLICT,"El correlativo ya está ocupado en la sucursal");
        contador.setSiguiente(dto.siguiente());
        auditoria.crear(new AuditoriaDto(null,alcance.usuarioId(),"CONFIG_CORRELATIVO","correlativos_sucursal",sucursal,
                Map.of("siguiente",anterior),Map.of("siguiente",dto.siguiente()),null));
        return new CorrelativoDto(dto.siguiente(),dto.siguiente());
    }
    private void exigirSucursal(Integer id) {
        if(!sucursales.existsById(id)) throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Sucursal no encontrada");
    }
}
