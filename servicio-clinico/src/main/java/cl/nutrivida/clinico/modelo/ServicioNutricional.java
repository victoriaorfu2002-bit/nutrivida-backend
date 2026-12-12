package cl.nutrivida.clinico.modelo;

import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.Version;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Document(collection = "servicios")
public record ServicioNutricional(
        @Id String id,
        @Indexed(unique = true) String nombre,
        String descripcion,
        @Indexed String categoria,
        int duracionMinutos,
        int precioReferencial,
        boolean activo,
        Instant creadoEn,
        Instant actualizadoEn,
        @Version Long version,
        String objetivos,
        String publicoObjetivo,
        List<String> beneficios,
        List<String> incluye) {

    public ServicioNutricional {
        beneficios = beneficios == null ? new ArrayList<>() : beneficios;
        incluye = incluye == null ? new ArrayList<>() : incluye;
    }

    public ServicioNutricional conDatos(String nuevoNombre, String nuevaDescripcion, String nuevaCategoria,
                                        int nuevaDuracion, int nuevoPrecio, String nuevosObjetivos,
                                        String nuevoPublico, List<String> nuevosBeneficios, List<String> nuevoIncluye) {
        return new ServicioNutricional(id, nuevoNombre, nuevaDescripcion, nuevaCategoria, nuevaDuracion, nuevoPrecio,
                activo, creadoEn, Instant.now(), version, nuevosObjetivos, nuevoPublico, nuevosBeneficios,
                nuevoIncluye);
    }

    public ServicioNutricional conEstado(boolean nuevoEstado) {
        return new ServicioNutricional(id, nombre, descripcion, categoria, duracionMinutos, precioReferencial,
                nuevoEstado, creadoEn, Instant.now(), version, objetivos, publicoObjetivo, beneficios, incluye);
    }
}
