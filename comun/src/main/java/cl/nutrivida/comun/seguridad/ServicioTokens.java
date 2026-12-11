package cl.nutrivida.comun.seguridad;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.Optional;
import java.util.UUID;

@Component
public class ServicioTokens {

    private static final int LONGITUD_MINIMA_SECRETO = 32;
    private static final String RECLAMO_CORREO = "correo";
    private static final String RECLAMO_ROL = "rol";
    private static final Duration TOLERANCIA_DESFASE_RELOJ = Duration.ofSeconds(60);

    private final SecretKey clave;
    private final PropiedadesSeguridad propiedades;

    public ServicioTokens(PropiedadesSeguridad propiedades) {
        if (propiedades.secretoJwt() == null || propiedades.secretoJwt().length() < LONGITUD_MINIMA_SECRETO) {
            throw new IllegalStateException(
                    "NUTRIVIDA_JWT_SECRETO debe tener al menos " + LONGITUD_MINIMA_SECRETO + " caracteres");
        }
        this.propiedades = propiedades;
        this.clave = Keys.hmacShaKeyFor(propiedades.secretoJwt().getBytes(StandardCharsets.UTF_8));
    }

    public String generar(String usuarioId, String correo, Rol rol) {
        return generar(usuarioId, correo, rol, Duration.ofMinutes(propiedades.expiracionMinutos()));
    }

    public String generar(String usuarioId, String correo, Rol rol, Duration vigencia) {
        Instant ahora = Instant.now();
        return Jwts.builder()
                .id(UUID.randomUUID().toString())
                .issuer(propiedades.emisor())
                .subject(usuarioId)
                .claim(RECLAMO_CORREO, correo)
                .claim(RECLAMO_ROL, rol.name())
                .issuedAt(Date.from(ahora))
                .expiration(Date.from(ahora.plus(vigencia)))
                .signWith(clave)
                .compact();
    }

    public Optional<UsuarioAutenticado> validar(String token) {
        try {
            return validarReclamos(token).flatMap(this::construirUsuario);
        } catch (JwtException | IllegalArgumentException | ClassCastException excepcion) {
            return Optional.empty();
        }
    }

    public Optional<Instant> obtenerExpiracion(String token) {
        return validar(token).isPresent()
                ? validarReclamos(token).map(reclamos -> reclamos.getExpiration().toInstant())
                : Optional.empty();
    }

    private Optional<Claims> validarReclamos(String token) {
        if (token == null || token.isBlank()) {
            return Optional.empty();
        }
        try {
            Claims reclamos = Jwts.parser()
                    .verifyWith(clave)
                    .requireIssuer(propiedades.emisor())
                    .build()
                    .parseSignedClaims(token.trim())
                    .getPayload();
            return Optional.of(reclamos);
        } catch (JwtException | IllegalArgumentException | ClassCastException excepcion) {
            return Optional.empty();
        }
    }

    private Optional<UsuarioAutenticado> construirUsuario(Claims reclamos) {
        String usuarioId = reclamos.getSubject();
        String identificador = reclamos.getId();
        String correo = reclamos.get(RECLAMO_CORREO, String.class);
        String nombreRol = reclamos.get(RECLAMO_ROL, String.class);
        if (esVacio(usuarioId) || esVacio(identificador) || esVacio(correo) || esVacio(nombreRol)) {
            return Optional.empty();
        }
        if (!temporalidadCoherente(reclamos)) {
            return Optional.empty();
        }
        try {
            return Optional.of(new UsuarioAutenticado(usuarioId, correo, Rol.valueOf(nombreRol), identificador,
                    reclamos.getIssuedAt().toInstant()));
        } catch (IllegalArgumentException rolDesconocido) {
            return Optional.empty();
        }
    }

    private boolean temporalidadCoherente(Claims reclamos) {
        if (reclamos.getIssuedAt() == null || reclamos.getExpiration() == null) {
            return false;
        }
        Instant emision = reclamos.getIssuedAt().toInstant();
        Instant expiracion = reclamos.getExpiration().toInstant();
        if (!expiracion.isAfter(emision)) {
            return false;
        }
        return !emision.isAfter(Instant.now().plus(TOLERANCIA_DESFASE_RELOJ));
    }

    private static boolean esVacio(String valor) {
        return valor == null || valor.isBlank();
    }

    public long getExpiracionSegundos() {
        return Duration.ofMinutes(propiedades.expiracionMinutos()).toSeconds();
    }
}
