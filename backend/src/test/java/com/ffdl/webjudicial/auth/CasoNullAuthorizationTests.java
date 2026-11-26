package com.ffdl.webjudicial.auth;

import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class CasoNullAuthorizationTests {
    @Test void servicioAutorizaAntesDeLeerDtoNuloEnAmbasSobrecargas(){
        var f=new CasoServiceTests();f.preparar();
        when(f.acceso.escritura()).thenThrow(new AccessDeniedException("denegado"));
        assertThatThrownBy(()->f.service.actualizar(10,null)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(()->f.service.actualizar(10,null,Set.of("cancelado"))).isInstanceOf(AccessDeniedException.class);
        verifyNoInteractions(f.auditoria);
    }
}
