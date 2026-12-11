package cl.nutrivida.autenticacion.controlador;

import cl.nutrivida.autenticacion.dto.RespuestaSesion;
import cl.nutrivida.autenticacion.dto.SolicitudInicioSesion;
import cl.nutrivida.autenticacion.dto.SolicitudRegistroPaciente;
import cl.nutrivida.autenticacion.dto.UsuarioRespuesta;
import cl.nutrivida.autenticacion.servicio.SesionEmitida;
import cl.nutrivida.autenticacion.servicio.ServicioAutenticacion;
import cl.nutrivida.comun.excepciones.PermisoDenegado;
import cl.nutrivida.comun.seguridad.UsuarioActual;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/autenticacion")
@Tag(name = "Autenticación", description = "Registro de pacientes, inicio y cierre de sesión con JWT")
public class ControladorAutenticacion {

    private final ServicioAutenticacion servicioAutenticacion;

    public ControladorAutenticacion(ServicioAutenticacion servicioAutenticacion) {
        this.servicioAutenticacion = servicioAutenticacion;
    }

    @PostMapping("/registro")
    @Operation(summary = "Registra un paciente nuevo. El registro público siempre asigna el rol PACIENTE")
    public ResponseEntity<RespuestaSesion> registrarPaciente(@Valid @RequestBody SolicitudRegistroPaciente solicitud,
                                                             HttpServletRequest peticion) {
        SesionEmitida sesion = servicioAutenticacion.registrarPaciente(solicitud);
        return conCookieDeRefresco(ResponseEntity.status(HttpStatus.CREATED), sesion, peticion);
    }

    @PostMapping("/iniciar-sesion")
    @Operation(summary = "Valida las credenciales y entrega un token JWT de acceso y una cookie HttpOnly de renovación")
    public ResponseEntity<RespuestaSesion> iniciarSesion(@Valid @RequestBody SolicitudInicioSesion solicitud,
                                                         HttpServletRequest peticion) {
        return conCookieDeRefresco(ResponseEntity.ok(), servicioAutenticacion.iniciarSesion(solicitud), peticion);
    }

    @PostMapping("/renovar")
    @Operation(summary = "Rota la cookie de renovación y entrega un nuevo token de acceso")
    public ResponseEntity<RespuestaSesion> renovarSesion(
            @CookieValue(name = CookieRefresco.NOMBRE, required = false) String tokenRefresco,
            @RequestHeader(name = CookieRefresco.ENCABEZADO_CLIENTE, required = false) String cliente,
            HttpServletRequest peticion) {
        if (!CookieRefresco.VALOR_CLIENTE.equals(cliente)) {
            throw new PermisoDenegado("Solicitud de renovación no permitida");
        }
        return conCookieDeRefresco(ResponseEntity.ok(), servicioAutenticacion.renovarSesion(tokenRefresco), peticion);
    }

    @PostMapping("/cerrar-sesion")
    @Operation(summary = "Revoca el token de acceso actual y toda la cadena de renovación de la sesión")
    public ResponseEntity<Void> cerrarSesion(
            @CookieValue(name = CookieRefresco.NOMBRE, required = false) String tokenRefresco,
            HttpServletRequest peticion) {
        servicioAutenticacion.cerrarSesion(UsuarioActual.obtener(), UsuarioActual.obtenerTokenActual(), tokenRefresco);
        return ResponseEntity.noContent().header(HttpHeaders.SET_COOKIE, CookieRefresco.eliminar(peticion)).build();
    }

    private ResponseEntity<RespuestaSesion> conCookieDeRefresco(ResponseEntity.BodyBuilder constructor,
                                                                SesionEmitida sesion, HttpServletRequest peticion) {
        return constructor
                .header(HttpHeaders.SET_COOKIE,
                        CookieRefresco.emitir(peticion, sesion.tokenRefresco(), sesion.vigenciaRefresco()))
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(sesion.respuesta());
    }

    @GetMapping("/yo")
    @Operation(summary = "Devuelve los datos del usuario autenticado")
    public UsuarioRespuesta obtenerUsuarioActual() {
        return servicioAutenticacion.obtenerUsuarioActual(UsuarioActual.obtener());
    }
}
