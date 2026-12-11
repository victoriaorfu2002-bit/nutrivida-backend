package cl.nutrivida.autenticacion.controlador;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseCookie;

import java.time.Duration;

final class CookieRefresco {

    static final String NOMBRE = "nutrivida_refresco";
    static final String ENCABEZADO_CLIENTE = "X-Nutrivida-Cliente";
    static final String VALOR_CLIENTE = "web";
    private static final String RUTA_RELATIVA = "/api/v1/autenticacion";

    private CookieRefresco() {
    }

    static String emitir(HttpServletRequest peticion, String token, Duration vigencia) {
        return construir(peticion, token, vigencia).toString();
    }

    static String eliminar(HttpServletRequest peticion) {
        return construir(peticion, "", Duration.ZERO).toString();
    }

    private static ResponseCookie construir(HttpServletRequest peticion, String valor, Duration vigencia) {
        return ResponseCookie.from(NOMBRE, valor)
                .httpOnly(true)
                .secure(peticion.isSecure())
                .sameSite("Strict")
                .path(peticion.getContextPath() + RUTA_RELATIVA)
                .maxAge(vigencia)
                .build();
    }
}
