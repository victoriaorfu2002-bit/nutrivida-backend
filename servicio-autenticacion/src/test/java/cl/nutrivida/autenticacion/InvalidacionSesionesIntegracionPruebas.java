package cl.nutrivida.autenticacion;

import cl.nutrivida.autenticacion.modelo.Usuario;
import cl.nutrivida.autenticacion.servicio.ClienteServicioClinico;
import cl.nutrivida.comun.pruebas.RequiereMongoDisponible;
import cl.nutrivida.comun.seguridad.Rol;
import cl.nutrivida.comun.seguridad.ServicioTokens;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@RequiereMongoDisponible
@SpringBootTest
@AutoConfigureMockMvc
class InvalidacionSesionesIntegracionPruebas {

    private static final String CONTRASENA = "Clave" + UUID.randomUUID().toString().substring(0, 8) + "1";
    private static final long ESPERA_CAMBIO_DE_SEGUNDO_MS = 1100;

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper convertidorJson;
    @Autowired
    private MongoTemplate plantillaMongo;
    @Autowired
    private ServicioTokens servicioTokens;
    @MockitoBean
    private ClienteServicioClinico clienteServicioClinico;

    @BeforeEach
    void limpiarColecciones() {
        plantillaMongo.remove(new Query(), "usuarios");
        plantillaMongo.remove(new Query(), "tokens_revocados");
        plantillaMongo.remove(new Query(), "auditorias");
    }

    private Usuario crearUsuario(String correo, Rol rol) {
        return plantillaMongo.insert(new Usuario(null, correo, new BCryptPasswordEncoder().encode(CONTRASENA),
                "Usuario Ficticio", rol, true, Instant.now(), Instant.now(), null, null));
    }

    private String tokenDe(Usuario usuario) {
        return servicioTokens.generar(usuario.id(), usuario.correo(), usuario.rol());
    }

    private void esperarCambioDeSegundo() throws InterruptedException {
        Thread.sleep(ESPERA_CAMBIO_DE_SEGUNDO_MS);
    }

    private void exigirSesion(String token, int estadoEsperado) throws Exception {
        mockMvc.perform(get("/api/v1/autenticacion/yo").header("Authorization", "Bearer " + token))
                .andExpect(status().is(estadoEsperado));
    }

    @Test
    void desactivarUnUsuarioInvalidaSuSesionAbierta() throws Exception {
        Usuario administrador = crearUsuario("admin@nutrivida.test", Rol.ADMINISTRADOR);
        Usuario paciente = crearUsuario("paciente@nutrivida.test", Rol.PACIENTE);
        String tokenPaciente = tokenDe(paciente);
        exigirSesion(tokenPaciente, 200);
        esperarCambioDeSegundo();

        mockMvc.perform(patch("/api/v1/usuarios/" + paciente.id() + "/estado")
                        .header("Authorization", "Bearer " + tokenDe(administrador))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"activo\":false}"))
                .andExpect(status().isOk());

        exigirSesion(tokenPaciente, 401);
    }

    @Test
    void cambiarElRolInvalidaLosTokensEmitidosConElRolAnterior() throws Exception {
        Usuario administrador = crearUsuario("admin@nutrivida.test", Rol.ADMINISTRADOR);
        Usuario nutricionista = crearUsuario("nutri@nutrivida.test", Rol.NUTRICIONISTA);
        String tokenAnterior = tokenDe(nutricionista);
        exigirSesion(tokenAnterior, 200);
        esperarCambioDeSegundo();

        mockMvc.perform(patch("/api/v1/usuarios/" + nutricionista.id() + "/rol")
                        .header("Authorization", "Bearer " + tokenDe(administrador))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"rol\":\"PACIENTE\"}"))
                .andExpect(status().isOk());

        exigirSesion(tokenAnterior, 401);
        esperarCambioDeSegundo();
        exigirSesion(servicioTokens.generar(nutricionista.id(), nutricionista.correo(), Rol.PACIENTE), 200);
    }

    @Test
    void cambiarLaContrasenaInvalidaLasSesionesDelUsuario() throws Exception {
        Usuario paciente = crearUsuario("paciente@nutrivida.test", Rol.PACIENTE);
        String token = tokenDe(paciente);
        esperarCambioDeSegundo();

        mockMvc.perform(patch("/api/v1/usuarios/yo/contrasena").header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(convertidorJson.writeValueAsString(Map.of(
                                "contrasenaActual", CONTRASENA, "contrasenaNueva", CONTRASENA + "x"))))
                .andExpect(status().isNoContent());

        exigirSesion(token, 401);
    }

    @Test
    void cambiarElCorreoInvalidaLasSesionesDelUsuarioAfectado() throws Exception {
        Usuario administrador = crearUsuario("admin@nutrivida.test", Rol.ADMINISTRADOR);
        Usuario paciente = crearUsuario("paciente@nutrivida.test", Rol.PACIENTE);
        String tokenPaciente = tokenDe(paciente);
        esperarCambioDeSegundo();

        mockMvc.perform(put("/api/v1/usuarios/" + paciente.id())
                        .header("Authorization", "Bearer " + tokenDe(administrador))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(convertidorJson.writeValueAsString(Map.of(
                                "nombreCompleto", "Usuario Ficticio", "correo", "nuevo@nutrivida.test"))))
                .andExpect(status().isOk());

        exigirSesion(tokenPaciente, 401);
    }

    @Test
    void invalidarUnUsuarioNoAfectaLasSesionesDeOtros() throws Exception {
        Usuario administrador = crearUsuario("admin@nutrivida.test", Rol.ADMINISTRADOR);
        Usuario afectado = crearUsuario("afectado@nutrivida.test", Rol.PACIENTE);
        Usuario otro = crearUsuario("otro@nutrivida.test", Rol.PACIENTE);
        String tokenAdministrador = tokenDe(administrador);
        String tokenOtro = tokenDe(otro);
        esperarCambioDeSegundo();

        mockMvc.perform(patch("/api/v1/usuarios/" + afectado.id() + "/estado")
                        .header("Authorization", "Bearer " + tokenAdministrador)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"activo\":false}"))
                .andExpect(status().isOk());

        exigirSesion(tokenOtro, 200);
        exigirSesion(tokenAdministrador, 200);
    }

    @Test
    void elLoginDeUnaCuentaDesactivadaSigueRechazadoYLaReactivadaPuedeEntrar() throws Exception {
        Usuario administrador = crearUsuario("admin@nutrivida.test", Rol.ADMINISTRADOR);
        Usuario paciente = crearUsuario("paciente@nutrivida.test", Rol.PACIENTE);
        String tokenAdministrador = tokenDe(administrador);
        String cuerpoLogin = convertidorJson.writeValueAsString(
                Map.of("correo", paciente.correo(), "contrasena", CONTRASENA));
        mockMvc.perform(patch("/api/v1/usuarios/" + paciente.id() + "/estado")
                .header("Authorization", "Bearer " + tokenAdministrador)
                .contentType(MediaType.APPLICATION_JSON).content("{\"activo\":false}")).andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/autenticacion/iniciar-sesion").contentType(MediaType.APPLICATION_JSON)
                .content(cuerpoLogin)).andExpect(status().isForbidden());

        mockMvc.perform(patch("/api/v1/usuarios/" + paciente.id() + "/estado")
                .header("Authorization", "Bearer " + tokenAdministrador)
                .contentType(MediaType.APPLICATION_JSON).content("{\"activo\":true}")).andExpect(status().isOk());
        esperarCambioDeSegundo();
        mockMvc.perform(post("/api/v1/autenticacion/iniciar-sesion").contentType(MediaType.APPLICATION_JSON)
                .content(cuerpoLogin)).andExpect(status().isOk());
    }
}
