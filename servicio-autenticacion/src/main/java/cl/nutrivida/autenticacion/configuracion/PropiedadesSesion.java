package cl.nutrivida.autenticacion.configuracion;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@ConfigurationProperties(prefix = "nutrivida.sesion")
public record PropiedadesSesion(long refrescoDias, long refrescoMaximoDias, long graciaConcurrenciaSegundos) {

    public PropiedadesSesion {
        refrescoDias = refrescoDias <= 0 ? 7 : refrescoDias;
        refrescoMaximoDias = refrescoMaximoDias < refrescoDias ? Math.max(30, refrescoDias) : refrescoMaximoDias;
        graciaConcurrenciaSegundos = graciaConcurrenciaSegundos <= 0 ? 10 : graciaConcurrenciaSegundos;
    }

    public Duration vigenciaRefresco() {
        return Duration.ofDays(refrescoDias);
    }

    public Duration vigenciaMaximaFamilia() {
        return Duration.ofDays(refrescoMaximoDias);
    }

    public Duration gracia() {
        return Duration.ofSeconds(graciaConcurrenciaSegundos);
    }
}
