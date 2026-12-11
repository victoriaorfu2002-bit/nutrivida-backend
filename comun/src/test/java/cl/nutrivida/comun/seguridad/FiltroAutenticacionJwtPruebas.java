package cl.nutrivida.comun.seguridad;

import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

class FiltroAutenticacionJwtPruebas {

    private final ServicioTokens servicioTokens = new ServicioTokens(new PropiedadesSeguridad(
            UUID.randomUUID() + "-" + UUID.randomUUID(), 30, "nutrivida", List.of(), List.of(), List.of()));

    @AfterEach
    void limpiarContexto() {
        SecurityContextHolder.clearContext();
    }

    private boolean autenticar(VerificadorRevocacion verificador, String cabecera) throws Exception {
        MockHttpServletRequest peticion = new MockHttpServletRequest();
        if (cabecera != null) {
            peticion.addHeader("Authorization", cabecera);
        }
        new FiltroAutenticacionJwt(servicioTokens, verificador)
                .doFilter(peticion, new MockHttpServletResponse(), mock(FilterChain.class));
        return SecurityContextHolder.getContext().getAuthentication() != null;
    }

    @Test
    void autenticaUnTokenVigenteNoRevocado() throws Exception {
        String token = servicioTokens.generar("u1", "ana@correo.cl", Rol.PACIENTE);

        assertThat(autenticar(identificador -> false, "Bearer " + token)).isTrue();
    }

    @Test
    void noAutenticaUnTokenRevocado() throws Exception {
        String token = servicioTokens.generar("u1", "ana@correo.cl", Rol.PACIENTE);

        assertThat(autenticar(identificador -> true, "Bearer " + token)).isFalse();
    }

    @Test
    void noAutenticaSiLaConsultaDeRevocacionFalla() throws Exception {
        String token = servicioTokens.generar("u1", "ana@correo.cl", Rol.PACIENTE);
        VerificadorRevocacion roto = identificador -> {
            throw new IllegalStateException("base de datos no disponible");
        };

        assertThat(autenticar(roto, "Bearer " + token)).isFalse();
    }

    @Test
    void exigeUnVerificadorDeRevocacionAlConstruirElFiltro() {
        assertThatThrownBy(() -> new FiltroAutenticacionJwt(servicioTokens, null))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void ignoraCabecerasSinTokenOMalformadas() throws Exception {
        assertThat(autenticar(identificador -> false, null)).isFalse();
        assertThat(autenticar(identificador -> false, "Bearer ")).isFalse();
        assertThat(autenticar(identificador -> false, "Bearer basura")).isFalse();
        assertThat(autenticar(identificador -> false, "Basic abc")).isFalse();
    }
}
