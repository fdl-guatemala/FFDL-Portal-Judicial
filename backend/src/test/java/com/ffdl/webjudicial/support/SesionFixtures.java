package com.ffdl.webjudicial.support;
import com.ffdl.webjudicial.auth.service.SesionService;
import com.ffdl.webjudicial.usuarios.entity.Usuario;
import org.springframework.mock.web.*;
public final class SesionFixtures {
    private SesionFixtures() {}
    public static MockHttpSession crear(SesionService sesiones,Usuario usuario) {
        var request=new MockHttpServletRequest();
        sesiones.establecer(usuario,false,request,new MockHttpServletResponse());
        return (MockHttpSession)request.getSession(false);
    }
}
