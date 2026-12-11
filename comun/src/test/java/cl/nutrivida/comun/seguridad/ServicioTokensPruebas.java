package cl.nutrivida.comun.seguridad;

import io.jsonwebtoken.JwtBuilder;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ServicioTokensPruebas {

    private static final String SECRETO = generarSecretoAleatorio();

    private static String generarSecretoAleatorio() {
        return UUID.randomUUID() + "-" + UUID.randomUUID();
    }

    private JwtBuilder constructorValido() {
        Instant ahora = Instant.now();
        return Jwts.builder()
                .id(UUID.randomUUID().toString())
                .issuer("nutrivida")
                .subject("u1")
                .claim("correo", "ana@correo.cl")
                .claim("rol", "PACIENTE")
                .issuedAt(Date.from(ahora))
                .expiration(Date.from(ahora.plusSeconds(600)));
    }

    private String firmar(JwtBuilder constructor) {
        return constructor.signWith(Keys.hmacShaKeyFor(SECRETO.getBytes(StandardCharsets.UTF_8))).compact();
    }

    private ServicioTokens crearServicio(String secreto, String emisor) {
        return new ServicioTokens(new PropiedadesSeguridad(secreto, 30, emisor, List.of(), List.of(), List.of(), List.of()));
    }

    @Test
    void generaYValidaUnTokenConSusDatos() {
        ServicioTokens servicio = crearServicio(SECRETO, "nutrivida");
        String token = servicio.generar("u1", "ana@correo.cl", Rol.NUTRICIONISTA);

        UsuarioAutenticado usuario = servicio.validar(token).orElseThrow();

        assertThat(usuario.usuarioId()).isEqualTo("u1");
        assertThat(usuario.correo()).isEqualTo("ana@correo.cl");
        assertThat(usuario.rol()).isEqualTo(Rol.NUTRICIONISTA);
        assertThat(usuario.identificadorToken()).isNotBlank();
    }

    @Test
    void rechazaUnTokenExpirado() {
        ServicioTokens servicio = crearServicio(SECRETO, "nutrivida");
        String token = servicio.generar("u1", "ana@correo.cl", Rol.PACIENTE, Duration.ofSeconds(-5));

        assertThat(servicio.validar(token)).isEmpty();
    }

    @Test
    void rechazaUnTokenFirmadoConOtroSecreto() {
        String tokenAjeno = crearServicio(generarSecretoAleatorio(), "nutrivida")
                .generar("u1", "ana@correo.cl", Rol.ADMINISTRADOR);

        assertThat(crearServicio(SECRETO, "nutrivida").validar(tokenAjeno)).isEmpty();
    }

    @Test
    void rechazaUnTokenDeOtroEmisor() {
        String token = crearServicio(SECRETO, "otro-emisor").generar("u1", "ana@correo.cl", Rol.PACIENTE);

        assertThat(crearServicio(SECRETO, "nutrivida").validar(token)).isEmpty();
    }

    @Test
    void rechazaTextoQueNoEsUnToken() {
        assertThat(crearServicio(SECRETO, "nutrivida").validar("no-es-un-token")).isEmpty();
    }

    @Test
    void exigeUnSecretoDeLongitudSuficiente() {
        assertThatThrownBy(() -> crearServicio("corto", "nutrivida")).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void aceptaUnTokenConstruidoConTodosLosReclamosValidos() {
        assertThat(crearServicio(SECRETO, "nutrivida").validar(firmar(constructorValido()))).isPresent();
    }

    @Test
    void rechazaEntradasNulasVaciasOMalformadas() {
        ServicioTokens servicio = crearServicio(SECRETO, "nutrivida");

        assertThat(servicio.validar(null)).isEmpty();
        assertThat(servicio.validar("")).isEmpty();
        assertThat(servicio.validar("   ")).isEmpty();
        assertThat(servicio.validar("a.b.c")).isEmpty();
        assertThat(servicio.validar("....")).isEmpty();
    }

    @Test
    void rechazaTokensSinFirma() {
        String sinFirma = constructorValido().compact();

        assertThat(crearServicio(SECRETO, "nutrivida").validar(sinFirma)).isEmpty();
    }

    @Test
    void rechazaTokensSinIdentificadorDeUsuario() {
        assertThat(crearServicio(SECRETO, "nutrivida").validar(firmar(constructorValido().subject(null)))).isEmpty();
        assertThat(crearServicio(SECRETO, "nutrivida").validar(firmar(constructorValido().subject("  ")))).isEmpty();
    }

    @Test
    void rechazaTokensSinIdentificadorUnico() {
        assertThat(crearServicio(SECRETO, "nutrivida").validar(firmar(constructorValido().id(null)))).isEmpty();
    }

    @Test
    void rechazaTokensSinCorreoOConCorreoVacio() {
        assertThat(crearServicio(SECRETO, "nutrivida").validar(firmar(constructorValido().claim("correo", null)))).isEmpty();
        assertThat(crearServicio(SECRETO, "nutrivida").validar(firmar(constructorValido().claim("correo", " ")))).isEmpty();
    }

    @Test
    void rechazaTokensConCorreoDeTipoIncorrecto() {
        assertThat(crearServicio(SECRETO, "nutrivida").validar(firmar(constructorValido().claim("correo", 12345)))).isEmpty();
    }

    @Test
    void rechazaTokensConRolAusenteDesconocidoOMinusculas() {
        ServicioTokens servicio = crearServicio(SECRETO, "nutrivida");

        assertThat(servicio.validar(firmar(constructorValido().claim("rol", null)))).isEmpty();
        assertThat(servicio.validar(firmar(constructorValido().claim("rol", "SUPERUSUARIO")))).isEmpty();
        assertThat(servicio.validar(firmar(constructorValido().claim("rol", "paciente")))).isEmpty();
        assertThat(servicio.validar(firmar(constructorValido().claim("rol", 7)))).isEmpty();
    }

    @Test
    void rechazaTokensSinFechaDeEmisionOExpiracion() {
        ServicioTokens servicio = crearServicio(SECRETO, "nutrivida");

        assertThat(servicio.validar(firmar(constructorValido().issuedAt(null)))).isEmpty();
        assertThat(servicio.validar(firmar(constructorValido().expiration(null)))).isEmpty();
    }

    @Test
    void rechazaTokensEmitidosEnUnFuturoLejano() {
        Date futuro = Date.from(Instant.now().plus(Duration.ofMinutes(10)));

        assertThat(crearServicio(SECRETO, "nutrivida").validar(firmar(constructorValido().issuedAt(futuro)))).isEmpty();
    }

    @Test
    void toleraUnPequenoDesfaseDeRelojEnLaEmision() {
        Date apenasAdelantado = Date.from(Instant.now().plusSeconds(20));

        assertThat(crearServicio(SECRETO, "nutrivida").validar(firmar(constructorValido().issuedAt(apenasAdelantado))))
                .isPresent();
    }

    @Test
    void rechazaTokensCuyaExpiracionNoEsPosteriorALaEmision() {
        Date emision = Date.from(Instant.now().minusSeconds(120));
        Date expiracion = Date.from(Instant.now().minusSeconds(180));

        assertThat(crearServicio(SECRETO, "nutrivida")
                .validar(firmar(constructorValido().issuedAt(emision).expiration(expiracion)))).isEmpty();
    }

    @Test
    void obtenerExpiracionSoloEntregaFechaDeTokensValidos() {
        ServicioTokens servicio = crearServicio(SECRETO, "nutrivida");

        assertThat(servicio.obtenerExpiracion(servicio.generar("u1", "ana@correo.cl", Rol.PACIENTE))).isPresent();
        assertThat(servicio.obtenerExpiracion("no-es-un-token")).isEmpty();
        assertThat(servicio.obtenerExpiracion(null)).isEmpty();
    }
}
