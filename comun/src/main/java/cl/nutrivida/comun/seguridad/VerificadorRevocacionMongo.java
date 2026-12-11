package cl.nutrivida.comun.seguridad;

import org.bson.Document;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Date;

@Component
public class VerificadorRevocacionMongo implements VerificadorRevocacion {

    static final String COLECCION_TOKENS_REVOCADOS = "tokens_revocados";

    private final MongoTemplate plantillaMongo;

    public VerificadorRevocacionMongo(MongoTemplate plantillaMongo) {
        this.plantillaMongo = plantillaMongo;
    }

    @Override
    public boolean estaRevocado(UsuarioAutenticado usuario) {
        Query porToken = Query.query(Criteria.where("_id").is(usuario.identificadorToken()));
        if (plantillaMongo.exists(porToken, COLECCION_TOKENS_REVOCADOS)) {
            return true;
        }
        Document invalidacion = plantillaMongo.findById(PREFIJO_INVALIDACION_USUARIO + usuario.usuarioId(),
                Document.class, COLECCION_TOKENS_REVOCADOS);
        if (invalidacion == null) {
            return false;
        }
        Date momento = invalidacion.get("revocadoEn", Date.class);
        if (momento == null) {
            return true;
        }
        Instant limite = momento.toInstant().truncatedTo(ChronoUnit.SECONDS);
        return !usuario.emitidoEn().isAfter(limite);
    }
}
