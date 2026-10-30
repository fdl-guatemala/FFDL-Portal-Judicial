package com.ffdl.webjudicial.dev;

import com.ffdl.webjudicial.auth.service.Contrasenas;
import com.ffdl.webjudicial.casos.entity.Caso;
import com.ffdl.webjudicial.casos.repository.CasoRepository;
import com.ffdl.webjudicial.demandados.entity.Demandado;
import com.ffdl.webjudicial.demandados.repository.DemandadoRepository;
import com.ffdl.webjudicial.roles.entity.Rol;
import com.ffdl.webjudicial.roles.repository.RolRepository;
import com.ffdl.webjudicial.sucursales.entity.Sucursal;
import com.ffdl.webjudicial.sucursales.repository.SucursalRepository;
import com.ffdl.webjudicial.usuarios.entity.Usuario;
import com.ffdl.webjudicial.usuarios.repository.UsuarioRepository;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.data.domain.Sort;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Datos ficticios: nunca actualiza registros encontrados. */
@Component
@Profile("dev")
@ConditionalOnProperty(name = "app.dev.seed.enabled", havingValue = "true")
public class DevSeed implements ApplicationRunner {
    private static final Set<String> GLOBALES = Set.of("Admin", "Gerencia general", "Auditoria");
    private final UsuarioRepository usuarios;
    private final RolRepository roles;
    private final SucursalRepository sucursales;
    private final CasoRepository casos;
    private final DemandadoRepository demandados;
    private final PasswordEncoder encoder;
    private final Environment environment;
    private final String password;

    public DevSeed(UsuarioRepository usuarios, RolRepository roles, SucursalRepository sucursales,
                   CasoRepository casos, DemandadoRepository demandados, PasswordEncoder encoder,
                   Environment environment, @Value("${DEV_SEED_PASSWORD:}") String password) {
        this.usuarios = usuarios;
        this.roles = roles;
        this.sucursales = sucursales;
        this.casos = casos;
        this.demandados = demandados;
        this.encoder = encoder;
        this.environment = environment;
        this.password = password;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (!Arrays.equals(environment.getActiveProfiles(), new String[]{"dev"})) {
            throw new IllegalStateException("El seed requiere dev como unico perfil activo");
        }
        Contrasenas.validar(password);
        var catalogo = roles.findAll(Sort.by("id"));
        var sedes = sucursales.findAll(Sort.by("id")).stream().limit(2).toList();
        if (catalogo.isEmpty() || sedes.size() != 2) {
            throw new IllegalStateException("El seed requiere roles existentes y al menos dos sucursales");
        }
        for (Rol rol : catalogo) {
            if (GLOBALES.contains(rol.getNombre())) crearUsuario(rol, null);
            else for (Sucursal sede : sedes) crearUsuario(rol, sede);
        }
        for (Sucursal sede : sedes) crearCaso(sede);
    }

    private void crearUsuario(Rol rol, Sucursal sede) {
        String correo = "dev.rol" + rol.getId() + (sede == null ? ".global" : ".sucursal" + sede.getId()) + "@example.test";
        if (!usuarios.existsByCorreo(correo)) {
            usuarios.save(new Usuario("DEV " + rol.getNombre(), correo, encoder.encode(password), rol, sede));
        }
    }

    private void crearCaso(Sucursal sede) {
        String referencia = "DEV-SEED-SUCURSAL-" + sede.getId();
        if (casos.listarVisibles(false, sede.getId()).stream()
                .anyMatch(c -> referencia.equals(c.getNoExpediente()))) return;
        int correlativo = 1;
        while (casos.existsBySucursalIdAndCorrelativo(sede.getId(), correlativo)) {
            correlativo = Math.incrementExact(correlativo);
        }
        Caso caso = new Caso(sede, correlativo, LocalDate.of(2026, 1, 1));
        caso.setNoExpediente(referencia);
        caso.setJuzgado("Juzgado ficticio de desarrollo");
        casos.save(caso);
        Demandado demandado = new Demandado(caso.getId(), "Persona ficticia DEV sucursal " + sede.getId());
        demandado.setOrigenDatos("DEV-SEED");
        demandado.setReferenciaOrigen(referencia);
        demandados.save(demandado);
    }
}
