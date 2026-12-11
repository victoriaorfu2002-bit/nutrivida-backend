package cl.nutrivida.agenda.servicio;

import cl.nutrivida.agenda.dto.CitaRespuesta;
import cl.nutrivida.agenda.modelo.Cita;
import cl.nutrivida.agenda.modelo.Cita.EstadoCita;
import cl.nutrivida.agenda.modelo.RegistroRecordatorio;
import cl.nutrivida.agenda.servicio.IdentidadSolicitante.Contexto;
import cl.nutrivida.comun.excepciones.PermisoDenegado;
import cl.nutrivida.comun.seguridad.UsuarioAutenticado;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;

@Service
public class ServicioRecordatorios {

    private static final Duration VENTANA_RECORDATORIO = Duration.ofHours(48);
    private static final EnumSet<EstadoCita> ESTADOS_ACTIVOS =
            EnumSet.of(EstadoCita.SOLICITADA, EstadoCita.CONFIRMADA);

    private final MongoTemplate plantillaMongo;
    private final IdentidadSolicitante identidadSolicitante;
    private final Clock reloj;

    public ServicioRecordatorios(MongoTemplate plantillaMongo, IdentidadSolicitante identidadSolicitante, Clock reloj) {
        this.plantillaMongo = plantillaMongo;
        this.identidadSolicitante = identidadSolicitante;
        this.reloj = reloj;
    }

    @Scheduled(fixedDelayString = "${nutrivida.agenda.intervalo-recordatorios-ms:3600000}")
    public void registrarRecordatoriosProximos() {
        Instant ahora = reloj.instant();
        List<Cita> citas = plantillaMongo.find(consultaCitasProximas(ahora), Cita.class);
        for (Cita cita : citas) {
            Query porCita = Query.query(Criteria.where("_id").is(cita.id()));
            Update registrarUnaVez = new Update().setOnInsert("registradoEn", ahora);
            plantillaMongo.upsert(porCita, registrarUnaVez, RegistroRecordatorio.class);
        }
    }

    public List<CitaRespuesta> listarProximas(UsuarioAutenticado usuario) {
        Contexto contexto = identidadSolicitante.resolver(usuario);
        Query consulta = consultaCitasProximas(reloj.instant());
        if (usuario.esPaciente()) {
            consulta.addCriteria(Criteria.where("pacienteId").is(contexto.pacienteId()));
        } else if (usuario.esNutricionista()) {
            consulta.addCriteria(Criteria.where("nutricionistaId").is(contexto.nutricionistaId()));
        } else {
            throw new PermisoDenegado("Solo pacientes y nutricionistas pueden consultar sus recordatorios");
        }
        consulta.with(Sort.by(Sort.Direction.ASC, "inicio"));
        return plantillaMongo.find(consulta, Cita.class).stream().map(CitaRespuesta::desde).toList();
    }

    private Query consultaCitasProximas(Instant ahora) {
        return Query.query(new Criteria().andOperator(
                Criteria.where("estado").in(ESTADOS_ACTIVOS),
                Criteria.where("inicio").gte(ahora).lte(ahora.plus(VENTANA_RECORDATORIO))));
    }
}
