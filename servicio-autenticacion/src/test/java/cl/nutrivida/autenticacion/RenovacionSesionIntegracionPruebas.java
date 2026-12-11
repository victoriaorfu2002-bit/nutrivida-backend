package cl.nutrivida.autenticacion;

import cl.nutrivida.autenticacion.modelo.Usuario;
import cl.nutrivida.autenticacion.servicio.ClienteServicioClinico;
import cl.nutrivida.comun.pruebas.RequiereMongoDisponible;
import cl.nutrivida.comun.seguridad.Rol;
import cl.nutrivida.comun.seguridad.ServicioTokens;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.Instant;
import java.util.Date;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@RequiereMongoDisponible
@SpringBootTest
@AutoConfigureMockMvc
class RenovacionSesionIntegracionPruebas {

    private static final String CONTRASENA = "Clave" + UUID.randomUUID().toString().substring(0, 8) + "1";
    private static final String COOKIE = "nutrivida_refresco";
    private static final String ENCABEZADO = "X-Nutrivida-Cliente";
    private static final long ESPERA_GRACIA_MS = 1300;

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
        plantillaMongo.remove(new Query(), "sesiones_refresco");
        plantillaMongo.remove(new Query(), "auditorias");
    }

    private Usuario crearUsuario(String correo, Rol rol) {
        return plantillaMongo.insert(new Usuario(null, correo, new BCryptPasswordEncoder().encode(CONTRASENA),
                "Usuario Ficticio", rol, true, Instant.now(), Instant.now(), null, null));
    }

    private MvcResult iniciarSesion(String correo) throws Exception {
        return mockMvc.perform(post("/api/v1/autenticacion/iniciar-sesion").contentType(MediaType.APPLICATION_JSON)
                .content(convertidorJson.writeValueAsString(Map.of("correo", correo, "contrasena", CONTRASENA))))
                .andExpect(status().isOk()).andReturn();
    }

    private String valorCookie(MvcResult resultado) {
        Cookie cookie = resultado.getResponse().getCookie(COOKIE);
        assertThat(cookie).isNotNull();
        return cookie.getValue();
    }

    private MvcResult renovar(String refresco, int estadoEsperado) throws Exception {
        return mockMvc.perform(post("/api/v1/autenticacion/renovar").header(ENCABEZADO, "web")
                .cookie(new Cookie(COOKIE, refresco))).andExpect(status().is(estadoEsperado)).andReturn();
    }

    @Test
    void elInicioDeSesionEntregaUnaCookieHttpOnlyYNuncaExponeElRefrescoEnElCuerpo() throws Exception {
        crearUsuario("paciente@nutrivida.test", Rol.PACIENTE);

        MvcResult resultado = iniciarSesion("paciente@nutrivida.test");

        String cabecera = resultado.getResponse().getHeader("Set-Cookie");
        assertThat(cabecera).contains(COOKIE + "=", "HttpOnly", "SameSite=Strict", "Path=/api/v1/autenticacion");
        assertThat(resultado.getResponse().getContentAsString()).doesNotContain(valorCookie(resultado));
        assertThat(resultado.getResponse().getHeader("Cache-Control")).contains("no-store");
    }

    @Test
    void guardaSoloLaHuellaDelRefrescoYNuncaElValorEnClaro() throws Exception {
        crearUsuario("paciente@nutrivida.test", Rol.PACIENTE);

        String refresco = valorCookie(iniciarSesion("paciente@nutrivida.test"));

        var documento = plantillaMongo.findAll(org.bson.Document.class, "sesiones_refresco").getFirst();
        assertThat(documento.get("_id", String.class)).isNotEqualTo(refresco).hasSize(64);
        assertThat(documento.toJson()).doesNotContain(refresco);
    }

    @Test
    void renovarRotaLaCookieYEntregaUnNuevoTokenDeAcceso() throws Exception {
        crearUsuario("paciente@nutrivida.test", Rol.PACIENTE);
        MvcResult inicio = iniciarSesion("paciente@nutrivida.test");
        String refrescoInicial = valorCookie(inicio);

        MvcResult renovada = renovar(refrescoInicial, 200);

        JsonNode cuerpo = convertidorJson.readTree(renovada.getResponse().getContentAsString());
        assertThat(valorCookie(renovada)).isNotEqualTo(refrescoInicial);
        mockMvc.perform(get("/api/v1/autenticacion/yo").header("Authorization", "Bearer " + cuerpo.get("token").asText()))
                .andExpect(status().isOk());
        assertThat(cuerpo.get("usuario").get("rol").asText()).isEqualTo("PACIENTE");
    }

    @Test
    void exigeElEncabezadoDeClienteYLaCookie() throws Exception {
        crearUsuario("paciente@nutrivida.test", Rol.PACIENTE);
        String refresco = valorCookie(iniciarSesion("paciente@nutrivida.test"));

        mockMvc.perform(post("/api/v1/autenticacion/renovar").cookie(new Cookie(COOKIE, refresco)))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/autenticacion/renovar").header(ENCABEZADO, "otro")
                .cookie(new Cookie(COOKIE, refresco))).andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/autenticacion/renovar").header(ENCABEZADO, "web"))
                .andExpect(status().isUnauthorized());
        renovar("valor-inventado-que-no-existe", 401);
        renovar(" ", 401);
    }

    @Test
    void reutilizarUnRefrescoUsadoFueraDeLaGraciaRevocaTodaLaFamilia() throws Exception {
        crearUsuario("paciente@nutrivida.test", Rol.PACIENTE);
        String refrescoInicial = valorCookie(iniciarSesion("paciente@nutrivida.test"));
        String refrescoVigente = valorCookie(renovar(refrescoInicial, 200));
        Thread.sleep(ESPERA_GRACIA_MS);

        renovar(refrescoInicial, 401);

        renovar(refrescoVigente, 401);
        assertThat(plantillaMongo.getCollection("auditorias").countDocuments(
                new org.bson.Document("operacion", "REUTILIZACION_TOKEN_REFRESCO"))).isEqualTo(1);
    }

    @Test
    void unaRenovacionConcurrenteDentroDeLaGraciaDevuelveConflictoSinRevocarLaFamilia() throws Exception {
        crearUsuario("paciente@nutrivida.test", Rol.PACIENTE);
        String refrescoInicial = valorCookie(iniciarSesion("paciente@nutrivida.test"));
        String refrescoVigente = valorCookie(renovar(refrescoInicial, 200));

        renovar(refrescoInicial, 409);

        renovar(refrescoVigente, 200);
    }

    @Test
    void cerrarSesionRevocaLaCadenaDeRenovacionYBorraLaCookie() throws Exception {
        crearUsuario("paciente@nutrivida.test", Rol.PACIENTE);
        MvcResult inicio = iniciarSesion("paciente@nutrivida.test");
        String token = convertidorJson.readTree(inicio.getResponse().getContentAsString()).get("token").asText();
        String refresco = valorCookie(inicio);

        MockHttpServletResponse cierre = mockMvc.perform(post("/api/v1/autenticacion/cerrar-sesion")
                        .header("Authorization", "Bearer " + token).cookie(new Cookie(COOKIE, refresco)))
                .andExpect(status().isNoContent()).andReturn().getResponse();

        assertThat(cierre.getHeader("Set-Cookie")).contains("Max-Age=0");
        renovar(refresco, 401);
        mockMvc.perform(get("/api/v1/autenticacion/yo").header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void cerrarSesionNoAfectaLaRenovacionDeOtroUsuarioConUnaCookieAjena() throws Exception {
        crearUsuario("uno@nutrivida.test", Rol.PACIENTE);
        crearUsuario("dos@nutrivida.test", Rol.PACIENTE);
        MvcResult sesionUno = iniciarSesion("uno@nutrivida.test");
        String refrescoDos = valorCookie(iniciarSesion("dos@nutrivida.test"));
        String tokenUno = convertidorJson.readTree(sesionUno.getResponse().getContentAsString()).get("token").asText();

        mockMvc.perform(post("/api/v1/autenticacion/cerrar-sesion").header("Authorization", "Bearer " + tokenUno)
                .cookie(new Cookie(COOKIE, refrescoDos))).andExpect(status().isNoContent());

        renovar(refrescoDos, 200);
    }

    @Test
    void desactivarUnUsuarioImpideRenovarSuSesion() throws Exception {
        Usuario administrador = crearUsuario("admin@nutrivida.test", Rol.ADMINISTRADOR);
        Usuario paciente = crearUsuario("paciente@nutrivida.test", Rol.PACIENTE);
        String refresco = valorCookie(iniciarSesion("paciente@nutrivida.test"));

        mockMvc.perform(patch("/api/v1/usuarios/" + paciente.id() + "/estado")
                        .header("Authorization", "Bearer " + servicioTokens.generar(administrador.id(),
                                administrador.correo(), Rol.ADMINISTRADOR))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"activo\":false}"))
                .andExpect(status().isOk());

        renovar(refresco, 401);
    }

    @Test
    void cambiarElRolImpideRenovarConElRolAnterior() throws Exception {
        Usuario administrador = crearUsuario("admin@nutrivida.test", Rol.ADMINISTRADOR);
        Usuario nutricionista = crearUsuario("nutri@nutrivida.test", Rol.NUTRICIONISTA);
        String refresco = valorCookie(iniciarSesion("nutri@nutrivida.test"));

        mockMvc.perform(patch("/api/v1/usuarios/" + nutricionista.id() + "/rol")
                        .header("Authorization", "Bearer " + servicioTokens.generar(administrador.id(),
                                administrador.correo(), Rol.ADMINISTRADOR))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"rol\":\"PACIENTE\"}"))
                .andExpect(status().isOk());

        renovar(refresco, 401);
    }

    @Test
    void unRefrescoExpiradoEnLaBaseDeDatosEsRechazado() throws Exception {
        crearUsuario("paciente@nutrivida.test", Rol.PACIENTE);
        String refresco = valorCookie(iniciarSesion("paciente@nutrivida.test"));
        plantillaMongo.updateMulti(new Query(Criteria.where("revocada").is(false)),
                Update.update("expiraEn", Date.from(Instant.now().minusSeconds(5))), "sesiones_refresco");

        renovar(refresco, 401);
    }

    @Test
    void unaFamiliaMasAntiguaQueSuLimiteAbsolutoNoSePuedeRenovar() throws Exception {
        crearUsuario("paciente@nutrivida.test", Rol.PACIENTE);
        String refresco = valorCookie(iniciarSesion("paciente@nutrivida.test"));
        plantillaMongo.updateMulti(new Query(), Update.update("familiaCreadaEn",
                Date.from(Instant.now().minusSeconds(60L * 24 * 3600 * 31))), "sesiones_refresco");

        renovar(refresco, 401);
    }
}
