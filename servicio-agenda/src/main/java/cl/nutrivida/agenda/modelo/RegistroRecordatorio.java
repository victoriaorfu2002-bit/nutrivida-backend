package cl.nutrivida.agenda.modelo;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Field;
import org.springframework.data.mongodb.core.mapping.FieldType;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

@Document(collection = "recordatorios_citas")
public record RegistroRecordatorio(@Id @Field(targetType = FieldType.OBJECT_ID) String citaId, Instant registradoEn) {
}
