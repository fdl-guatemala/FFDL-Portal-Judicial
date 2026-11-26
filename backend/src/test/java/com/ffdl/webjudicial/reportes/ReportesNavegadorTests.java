package com.ffdl.webjudicial.reportes;

import com.ffdl.webjudicial.auth.config.VistaPreviaConfig;
import com.ffdl.webjudicial.roles.repository.RolRepository;
import com.ffdl.webjudicial.sucursales.entity.Sucursal;
import com.ffdl.webjudicial.sucursales.repository.SucursalRepository;
import com.ffdl.webjudicial.usuarios.entity.Usuario;
import com.ffdl.webjudicial.usuarios.repository.UsuarioRepository;
import java.nio.file.Path;
import java.nio.file.Files;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@EnabledIfSystemProperty(named = "reportes.navegador", matches = "true")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"server.address=127.0.0.1", "app.dev.permission-preview.enabled=true"})
class ReportesNavegadorTests {
    @LocalServerPort int puerto;
    @Autowired JdbcTemplate jdbc;
    @Autowired RolRepository roles;
    @Autowired UsuarioRepository usuarios;
    @Autowired SucursalRepository sucursales;
    @Autowired PasswordEncoder passwordEncoder;
    @MockitoBean VistaPreviaConfig vistaPreviaConfig;

    @Test
    void ejecutaAngularContraSpringYPostgresAislado() throws Exception {
        assertThat(jdbc.queryForObject("select current_database()", String.class)).isEqualTo("webjudicial_test");
        when(vistaPreviaConfig.enabled()).thenReturn(true);
        var sucursal = sucursales.saveAndFlush(new Sucursal("R4-A", "Sucursal sintética A"));
        var otra = sucursales.saveAndFlush(new Sucursal("R4-B", "Sucursal sintética B"));
        jdbc.update("""
                insert into casos(sucursal_id, correlativo, fecha_traslado_juridico, no_expediente)
                select ?, n, date '2026-11-01', 'R4-A-' || n from generate_series(1, 26) n
                """, sucursal.getId());
        jdbc.update("""
                insert into casos(sucursal_id, correlativo, fecha_traslado_juridico, no_expediente)
                values (?, 1, date '2026-11-01', 'R4-B-1')
                """, otra.getId());
        jdbc.update("""
                insert into demandados(caso_id, nombre)
                select id, 'Persona sintética' from casos where sucursal_id = ? and correlativo = 1
                """, sucursal.getId());
        String hash = passwordEncoder.encode("Reportes-sinteticos-123!");
        var nombres = List.of("Admin", "Asistente", "Asesor legal", "Gerente de sucursal",
                "Gerencia general", "Auditoria", "Jefe de operaciones");
        for (int i = 0; i < nombres.size(); i++) {
            var rol = roles.findByNombre(nombres.get(i)).orElseThrow();
            usuarios.saveAndFlush(new Usuario("Rol sintético " + i, "r4-" + i + "@example.test", hash,
                    rol, i >= 1 && i <= 3 ? sucursal : null));
        }
        var frontend = Path.of("..", "frontend").toAbsolutePath().normalize();
        var registro = Path.of("target", "r4-navegador.log").toAbsolutePath();
        var navegador = new ProcessBuilder("node", "docs/reportes-e2e.cjs", Integer.toString(puerto))
                .directory(frontend.toFile()).redirectErrorStream(true).redirectOutput(registro.toFile()).start();
        try {
            assertThat(navegador.waitFor(180, TimeUnit.SECONDS)).as("Flujo de Chrome").isTrue();
            assertThat(navegador.exitValue()).as("Resultado del navegador: %s", Files.readString(registro)).isZero();
        } finally {
            if (navegador.isAlive()) navegador.destroyForcibly();
        }
    }
}
