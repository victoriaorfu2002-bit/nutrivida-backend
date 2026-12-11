package cl.nutrivida.autenticacion.modelo;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

@Document(collection = "sesiones_refresco")
public record SesionRefresco(
        @Id String huellaToken,
        @Indexed String familiaId,
        @Indexed String usuarioId,
        Instant creadaEn,
        Instant familiaCreadaEn,
        @Indexed(expireAfterSeconds = 0) Instant expiraEn,
        Instant usadaEn,
        boolean revocada) {
}
