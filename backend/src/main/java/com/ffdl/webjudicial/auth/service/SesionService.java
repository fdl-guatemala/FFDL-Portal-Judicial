package com.ffdl.webjudicial.auth.service;

import com.ffdl.webjudicial.auth.dto.SesionResponse;
import com.ffdl.webjudicial.auth.security.SesionCookies;
import com.ffdl.webjudicial.usuarios.entity.Usuario;
import com.ffdl.webjudicial.usuarios.repository.UsuarioRepository;
import jakarta.servlet.http.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.locks.ReentrantLock;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.security.authentication.*;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.security.web.authentication.session.SessionFixationProtectionStrategy;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import org.springframework.transaction.support.*;

@Service
public class SesionService {
    private static final String DATOS = SesionService.class.getName();
    private final UsuarioRepository usuarios;
    private final UsuarioSecurityService identidad;
    private final Clock clock;
    private final SessionRegistry registry;
    private final HttpSessionSecurityContextRepository contexts;
    private final SesionCookies cookies;
    private final byte[] bootKey = new SecureRandom().generateSeed(32);
    // Solo coordinacion transaccional: el almacenamiento de sesiones pertenece al contenedor.
    private final ReentrantLock[] locks = new ReentrantLock[64];

    public SesionService(UsuarioRepository usuarios, UsuarioSecurityService identidad, Clock clock,
                        SessionRegistry registry, HttpSessionSecurityContextRepository contexts, SesionCookies cookies) {
        this.usuarios=usuarios; this.identidad=identidad; this.clock=clock;
        this.registry=registry; this.contexts=contexts; this.cookies=cookies;
        Arrays.setAll(locks, ignored -> new ReentrantLock());
    }
    public void coordinar(Integer id) {
        if (!TransactionSynchronizationManager.isActualTransactionActive()) throw new IllegalStateException("Transaccion requerida");
        var lock=locks[Math.floorMod(id,locks.length)];
        lock.lock();
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override public void afterCompletion(int status) { lock.unlock(); }
        });
    }
    public Object monitorContexto(HttpSession session) {
        try {
            // El atributo se comparte entre las fachadas HTTP de la misma sesión.
            Object datos = session.getAttribute(DATOS);
            return datos == null ? session : datos;
        } catch (IllegalStateException ignored) {
            return session;
        }
    }
    @Transactional(propagation=Propagation.MANDATORY)
    public SesionResponse establecer(Usuario usuario, boolean persistente, HttpServletRequest request, HttpServletResponse response) {
        if (!usuario.isActivo()) throw invalida();
        var token=UsernamePasswordAuthenticationToken.authenticated(usuario.getId().toString(), null,
                List.of(new SimpleGrantedAuthority("ROLE_"+usuario.getRol().getNombre())));
        var fixation=new SessionFixationProtectionStrategy();
        fixation.setMigrateSessionAttributes(false);
        fixation.setAlwaysCreateSession(true);
        var anterior=request.getSession(false);
        if(anterior!=null) invalidar(anterior);
        fixation.onAuthentication(token,request,response);
        var session=request.getSession(true);
        Instant fin=clock.instant().plus(persistente?Duration.ofDays(7):Duration.ofHours(1));
        session.setAttribute(DATOS,new Datos(usuario.getId(),huella(usuario),fin,persistente));
        session.setMaxInactiveInterval(persistente?604800:3600);
        registry.registerNewSession(session.getId(),usuario.getId().toString());
        var context=SecurityContextHolder.createEmptyContext(); context.setAuthentication(token);
        SecurityContextHolder.setContext(context); contexts.saveContext(context,request,response);
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override public void afterCompletion(int status) {
                if(status!=STATUS_COMMITTED) invalidar(session);
            }
        });
        return new SesionResponse(identidad.porId(usuario.getId()),fin,persistente);
    }
    @Transactional(readOnly=true)
    public SesionResponse validar(HttpSession session) {
        try {
            var datos=(Datos)session.getAttribute(DATOS);
            var info=registry.getSessionInformation(session.getId());
            if(datos==null || info==null || info.isExpired() || !clock.instant().isBefore(datos.fin())) throw invalida();
            var usuario=usuarios.findById(datos.usuario()).orElseThrow(SesionService::invalida);
            if(!usuario.isActivo() || !MessageDigest.isEqual(datos.huella(),huella(usuario))) throw invalida();
            long restante=Duration.between(clock.instant(),datos.fin()).toSeconds();
            session.setMaxInactiveInterval((int)Math.max(1,restante));
            return new SesionResponse(identidad.porId(usuario.getId()),datos.fin(),datos.persistente());
        } catch(IllegalStateException e) { throw invalida(); }
    }
    public void logout(HttpServletRequest request,HttpServletResponse response) {
        var session=request.getSession(false);
        if (session != null) {
            synchronized (monitorContexto(session)) {
                registry.removeSessionInformation(session.getId());
                cerrarContexto(request, response);
            }
        } else cerrarContexto(request, response);
        cookies.borrar(response);
    }
    private void cerrarContexto(HttpServletRequest request, HttpServletResponse response) {
        new SecurityContextLogoutHandler().logout(request, response, SecurityContextHolder.getContext().getAuthentication());
    }
    public void invalidar(HttpSession session) {
        try { registry.removeSessionInformation(session.getId()); session.invalidate(); }
        catch(IllegalStateException ignored) { /* Ya invalidada por otra peticion. */ }
    }
    @Transactional(propagation=Propagation.MANDATORY)
    public void revocarUsuario(Integer id,String motivo) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override public void afterCommit() {
                registry.getAllSessions(id.toString(),false).forEach(info -> info.expireNow());
            }
        });
    }
    private byte[] huella(Usuario usuario) {
        try {
            Mac mac=Mac.getInstance("HmacSHA256"); mac.init(new SecretKeySpec(bootKey,"HmacSHA256"));
            // Derivado no reutilizable, solo RAM; nunca contrasenas o hashes en el principal.
            String value=usuario.getId()+"|"+usuario.getCorreo()+"|"+usuario.getContrasenaHash()+"|"+
                    usuario.getRol().getId()+"|"+usuario.getRol().getNombre()+"|"+
                    (usuario.getSucursal()==null?null:usuario.getSucursal().getId());
            return mac.doFinal(value.getBytes(StandardCharsets.UTF_8));
        } catch(GeneralSecurityException e) { throw new IllegalStateException("HMAC no disponible"); }
    }
    private static BadCredentialsException invalida() { return new BadCredentialsException("Sesion invalida"); }
    private record Datos(Integer usuario,byte[] huella,Instant fin,boolean persistente) {
        @Override public String toString() { return "Sesion[datos protegidos]"; }
    }
}
