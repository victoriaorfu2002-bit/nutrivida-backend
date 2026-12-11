package cl.nutrivida.agenda.dto;

import cl.nutrivida.agenda.modelo.Pago.MetodoSimulado;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

public record SolicitudPago(
        @NotNull @Schema(description = "Medio de pago ficticio") MetodoSimulado metodo,
        @Schema(description = "Si es true, devuelve un rechazo simulado que permite reintentar sin crear otra cita")
        boolean simularRechazo) {
}
