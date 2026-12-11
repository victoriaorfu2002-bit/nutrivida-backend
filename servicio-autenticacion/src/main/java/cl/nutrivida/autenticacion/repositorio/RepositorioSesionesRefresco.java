package cl.nutrivida.autenticacion.repositorio;

import cl.nutrivida.autenticacion.modelo.SesionRefresco;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface RepositorioSesionesRefresco extends MongoRepository<SesionRefresco, String> {
}
