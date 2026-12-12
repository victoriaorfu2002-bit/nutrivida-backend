package cl.nutrivida.clinico.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.List;

public record SolicitudServicio(
        @NotBlank @Size(min = 3, max = 100) String nombre,
        @NotBlank @Size(max = 500) String descripcion,
        @NotBlank @Size(max = 60) String categoria,
        @Min(15) @Max(180) int duracionMinutos,
        @Min(0) @Max(1000000) int precioReferencial,
        @Size(max = 500) String objetivos,
        @Size(max = 300) String publicoObjetivo,
        @Size(max = 6) List<@NotBlank @Size(max = 120) String> beneficios,
        @Size(max = 8) List<@NotBlank @Size(max = 120) String> incluye) {
}
