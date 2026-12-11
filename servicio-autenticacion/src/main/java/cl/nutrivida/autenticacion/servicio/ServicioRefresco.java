package cl.nutrivida.autenticacion.servicio;

import cl.nutrivida.autenticacion.configuracion.PropiedadesSesion;
import cl.nutrivida.autenticacion.dto.RespuestaSesion;
import cl.nutrivida.autenticacion.dto.UsuarioRespuesta;
import cl.nutrivida.autenticacion.modelo.SesionRefresco;
import cl.nutrivida.autenticacion.modelo.Usuario;
import cl.nutrivida.autenticacion.repositorio.RepositorioSesionesRefresco;
import cl.nutrivida.autenticacion.repositorio.RepositorioUsuarios;
import cl.nutrivida.comun.auditoria.ServicioAuditoria;
import cl.nutrivida.comun.excepciones.ConflictoDeNegocio;
import cl.nutrivida.comun.excepciones.CredencialesInvalidas;
import cl.nutrivida.comun.seguridad.ServicioTokens;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Service
public class ServicioRefresco {

    private static final int BYTES_TOKEN = 32;
    private static final String MENSAJE_SESION_INVALIDA = "La sesión ya no es válida. Inicie sesión nuevamente";

    private final RepositorioSesionesRefresco repositorioSesiones;
    private final RepositorioUsuarios repositorioUsuarios;
    private final MongoTemplate plantillaMongo;
    private final ServicioTokens servicioTokens;
    private final ServicioAuditoria servicioAuditoria;
    private final PropiedadesSesion propiedades;
    private final SecureRandom generadorAleatorio = new SecureRandom();

    public ServicioRefresco(RepositorioSesionesRefresco repositorioSesiones, RepositorioUsuarios repositorioUsuarios,
                            MongoTemplate plantillaMongo, ServicioTokens servicioTokens,
                            ServicioAuditoria servicioAuditoria, PropiedadesSesion propiedades) {
        this.repositorioSesiones = repositorioSesiones;
        this.repositorioUsuarios = repositorioUsuarios;
        this.plantillaMongo = plantillaMongo;
        this.servicioTokens = servicioTokens;
        this.servicioAuditoria = servicioAuditoria;
        this.propiedades = propiedades;
    }

    public SesionEmitida iniciarSesion(Usuario usuario) {
        Instant ahora = Instant.now();
        return emitir(usuario, UUID.randomUUID().toString(), ahora, ahora);
    }

    public SesionEmitida renovar(String tokenRefresco) {
        if (tokenRefresco == null || tokenRefresco.isBlank()) {
            throw new CredencialesInvalidas(MENSAJE_SESION_INVALIDA);
        }
        Instant ahora = Instant.now();
        SesionRefresco presentada = repositorioSesiones.findById(calcularHuella(tokenRefresco.trim()))
                .orElseThrow(() -> new CredencialesInvalidas(MENSAJE_SESION_INVALIDA));
        if (presentada.revocada() || !presentada.expiraEn().isAfter(ahora)) {
            throw new CredencialesInvalidas(MENSAJE_SESION_INVALIDA);
        }
        if (presentada.usadaEn() != null) {
            rechazarReutilizacion(presentada, ahora);
        }
        if (!marcarComoUsada(presentada.huellaToken(), ahora)) {
            throw new ConflictoDeNegocio("La renovación ya está en curso. Intente nuevamente");
        }
        Usuario usuario = repositorioUsuarios.findById(presentada.usuarioId()).filter(Usuario::activo).orElse(null);
        boolean familiaVencida = !presentada.familiaCreadaEn().plus(propiedades.vigenciaMaximaFamilia()).isAfter(ahora);
        if (usuario == null || familiaVencida) {
            revocarFamilia(presentada.familiaId());
            throw new CredencialesInvalidas(MENSAJE_SESION_INVALIDA);
        }
        return emitir(usuario, presentada.familiaId(), presentada.familiaCreadaEn(), ahora);
    }

    public void cerrarFamilia(String tokenRefresco, String usuarioId) {
        if (tokenRefresco == null || tokenRefresco.isBlank()) {
            return;
        }
        Optional<SesionRefresco> sesion = repositorioSesiones.findById(calcularHuella(tokenRefresco.trim()));
        sesion.filter(encontrada -> encontrada.usuarioId().equals(usuarioId))
                .ifPresent(encontrada -> revocarFamilia(encontrada.familiaId()));
    }

    public void revocarTodasLasSesionesDeUsuario(String usuarioId) {
        plantillaMongo.updateMulti(Query.query(Criteria.where("usuarioId").is(usuarioId)),
                Update.update("revocada", true), SesionRefresco.class);
    }

    private void rechazarReutilizacion(SesionRefresco presentada, Instant ahora) {
        boolean dentroDeLaGracia = presentada.usadaEn().plus(propiedades.gracia()).isAfter(ahora);
        if (dentroDeLaGracia) {
            throw new ConflictoDeNegocio("La renovación ya está en curso. Intente nuevamente");
        }
        revocarFamilia(presentada.familiaId());
        servicioAuditoria.registrar("usuarios", presentada.usuarioId(), "REUTILIZACION_TOKEN_REFRESCO", null,
                Map.of("familiaId", presentada.familiaId()));
        throw new CredencialesInvalidas(MENSAJE_SESION_INVALIDA);
    }

    private boolean marcarComoUsada(String huella, Instant ahora) {
        Query consulta = Query.query(Criteria.where("_id").is(huella).and("usadaEn").is(null).and("revocada").is(false));
        SesionRefresco anterior = plantillaMongo.findAndModify(consulta, Update.update("usadaEn", ahora),
                FindAndModifyOptions.options().returnNew(false), SesionRefresco.class);
        return anterior != null;
    }

    private void revocarFamilia(String familiaId) {
        plantillaMongo.updateMulti(Query.query(Criteria.where("familiaId").is(familiaId)),
                Update.update("revocada", true), SesionRefresco.class);
    }

    private SesionEmitida emitir(Usuario usuario, String familiaId, Instant familiaCreadaEn, Instant ahora) {
        Instant limiteFamilia = familiaCreadaEn.plus(propiedades.vigenciaMaximaFamilia());
        Instant expiracion = ahora.plus(propiedades.vigenciaRefresco());
        if (expiracion.isAfter(limiteFamilia)) {
            expiracion = limiteFamilia;
        }
        String tokenRefresco = generarTokenOpaco();
        repositorioSesiones.save(new SesionRefresco(calcularHuella(tokenRefresco), familiaId, usuario.id(), ahora,
                familiaCreadaEn, expiracion, null, false));
        String tokenAcceso = servicioTokens.generar(usuario.id(), usuario.correo(), usuario.rol());
        RespuestaSesion respuesta = RespuestaSesion.bearer(tokenAcceso, servicioTokens.getExpiracionSegundos(),
                UsuarioRespuesta.desde(usuario));
        return new SesionEmitida(respuesta, tokenRefresco, Duration.between(ahora, expiracion));
    }

    private String generarTokenOpaco() {
        byte[] bytes = new byte[BYTES_TOKEN];
        generadorAleatorio.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    static String calcularHuella(String tokenRefresco) {
        try {
            byte[] resumen = MessageDigest.getInstance("SHA-256").digest(tokenRefresco.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(resumen);
        } catch (NoSuchAlgorithmException excepcion) {
            throw new IllegalStateException("SHA-256 no está disponible", excepcion);
        }
    }
}
