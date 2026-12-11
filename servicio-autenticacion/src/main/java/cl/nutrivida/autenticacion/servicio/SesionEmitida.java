package cl.nutrivida.autenticacion.servicio;

import cl.nutrivida.autenticacion.dto.RespuestaSesion;

import java.time.Duration;

public record SesionEmitida(RespuestaSesion respuesta, String tokenRefresco, Duration vigenciaRefresco) {
}
