package com.ffdl.webjudicial.auth;

import com.ffdl.webjudicial.usuarios.entity.Usuario;
import com.ffdl.webjudicial.usuarios.repository.UsuarioRepository;
import com.ffdl.webjudicial.roles.repository.RolRepository;
import java.net.*;
import java.net.http.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.annotation.DirtiesContext;
import static org.assertj.core.api.Assertions.*;

/** HTTP real y reinicio del contenedor; replay explicito de cookies Secure sobre loopback HTTP. */
@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT, properties={
    "server.servlet.session.cookie.name=__Host-FFDL-SESSION",
    "server.servlet.session.cookie.secure=true", "server.servlet.session.cookie.http-only=true",
    "server.servlet.session.cookie.path=/", "server.servlet.session.cookie.same-site=lax",
    "server.servlet.session.persistent=false", "server.servlet.session.tracking-modes=cookie"})
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class SesionReinicioTests {
    @LocalServerPort int port;
    @Autowired UsuarioRepository usuarios; @Autowired RolRepository roles;
    static Integer id; static String correo; static String anterior;
    final HttpClient client=HttpClient.newHttpClient();
    static final String PASSWORD="Solo-pruebas-123!";
    HttpResponse<String> enviar(String method,String ruta,String cookie,String body) throws Exception {
        var request=HttpRequest.newBuilder(URI.create("http://127.0.0.1:"+port+"/api/auth/"+ruta));
        if(cookie!=null)request.header("Cookie",cookie);
        if(method.equals("POST"))request.header("Content-Type","application/json");
        request.method(method,body==null?HttpRequest.BodyPublishers.noBody():HttpRequest.BodyPublishers.ofString(body));
        return client.send(request.build(),HttpResponse.BodyHandlers.ofString());
    }
    String cookie(HttpResponse<String> response,String name) {
        return response.headers().allValues("set-cookie").stream().filter(v->v.startsWith(name+"=")).findFirst().orElseThrow().split(";",2)[0];
    }
    HttpResponse<String> login(boolean persistente) throws Exception {
        var csrf=enviar("GET","csrf",null,null);assertThat(csrf.statusCode()).isEqualTo(204);
        String token=cookie(csrf,"__Host-XSRF-TOKEN");
        var request=HttpRequest.newBuilder(URI.create("http://127.0.0.1:"+port+"/api/auth/login"))
            .header("Cookie",token).header("X-XSRF-TOKEN",token.substring(token.indexOf('=')+1))
            .header("Content-Type","application/json").POST(HttpRequest.BodyPublishers.ofString(
                "{\"correo\":\""+correo+"\",\"contrasena\":\""+PASSWORD+"\",\"mantenerSesion\":"+persistente+"}"));
        return client.send(request.build(),HttpResponse.BodyHandlers.ofString());
    }
    @Test @Order(1) @DirtiesContext(methodMode=DirtiesContext.MethodMode.AFTER_METHOD)
    void cookiesRealesRecargaLogoutYCrearSesionAntesDelReinicio() throws Exception {
        correo=UUID.randomUUID()+"@example.test";
        id=usuarios.saveAndFlush(new Usuario("HTTP",correo,new BCryptPasswordEncoder().encode(PASSWORD),roles.findByNombre("Auditoria").orElseThrow(),null)).getId();
        for(boolean persistente:new boolean[]{false,true}) {
            var response=login(persistente); assertThat(response.statusCode()).isEqualTo(200);
            var headers=response.headers().allValues("set-cookie").stream().filter(v->v.startsWith("__Host-FFDL-SESSION=")).toList();
            assertThat(headers).hasSize(1);
            assertThat(headers.getFirst()).contains("HttpOnly","Secure","SameSite=Lax","Path=/").doesNotContain("Domain=");
            if(persistente)assertThat(headers.getFirst()).contains("Max-Age=604800");
            else assertThat(headers.getFirst()).doesNotContain("Max-Age=","Expires=");
            String sesion=cookie(response,"__Host-FFDL-SESSION");
            // Otro cliente HTTP representa una recarga conservando solo la cookie.
            assertThat(enviar("GET","me",sesion,null).statusCode()).isEqualTo(200);
            String token=cookie(response,"__Host-XSRF-TOKEN");
            var logout=HttpRequest.newBuilder(URI.create("http://127.0.0.1:"+port+"/api/auth/logout"))
                .header("Cookie",sesion+"; "+token).header("X-XSRF-TOKEN",token.substring(token.indexOf('=')+1))
                .POST(HttpRequest.BodyPublishers.noBody()).build();
            assertThat(client.send(logout,HttpResponse.BodyHandlers.ofString()).statusCode()).isEqualTo(204);
            assertThat(enviar("GET","me",sesion,null).statusCode()).isEqualTo(401);
        }
        anterior=cookie(login(true),"__Host-FFDL-SESSION");
    }
    @Test @Order(2)
    void reiniciarServidorInvalidaCookiePersistenteAnterior() throws Exception {
        try { assertThat(enviar("GET","me",anterior,null).statusCode()).isEqualTo(401); }
        finally { usuarios.deleteById(id); }
    }
}
