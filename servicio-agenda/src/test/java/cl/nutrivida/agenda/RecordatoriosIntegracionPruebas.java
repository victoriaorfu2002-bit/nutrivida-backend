package cl.nutrivida.agenda;

import cl.nutrivida.agenda.modelo.RegistroRecordatorio;
import cl.nutrivida.agenda.servicio.ServicioRecordatorios;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class RecordatoriosIntegracionPruebas extends BaseIntegracionAgenda {

    @Autowired
    private ServicioRecordatorios servicioRecordatorios;

    @Test
    void registraUnaSolaVezYListaSoloLasCitasProximasDelUsuarioAutenticado() throws Exception {
        definirJornadaLaboral(nutricionistaAna);
        String citaId = leer(ejecutar(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/citas"),
                pacientePedro, solicitudCita(nutricionistaAna, servicioControlId, a(MARTES, 9, 0)))
                .andExpect(status().isCreated())).get("id").asText();

        servicioRecordatorios.registrarRecordatoriosProximos();
        servicioRecordatorios.registrarRecordatoriosProximos();

        assertThat(plantillaMongo.findById(citaId, RegistroRecordatorio.class)).isNotNull();
        assertThat(plantillaMongo.getCollection("recordatorios_citas").countDocuments()).isEqualTo(1);
        ejecutar(get("/api/citas/recordatorios"), pacientePedro, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(citaId))
                .andExpect(jsonPath("$.length()").value(1));
        ejecutar(get("/api/citas/recordatorios"), nutricionistaAna, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(citaId));
        ejecutar(get("/api/citas/recordatorios"), pacientePaula, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
        ejecutar(get("/api/citas/recordatorios"), administrador, null)
                .andExpect(status().isForbidden());
        ejecutar(get("/api/citas/recordatorios"), null, null)
                .andExpect(status().isUnauthorized());
    }

    @Test
    void limitaLosRecordatoriosALaVentanaDe48HorasYACitasActivas() throws Exception {
        definirJornadaLaboral(nutricionistaAna);
        String dentro = crearCita(a(MARTES, 9, 0));
        crearCita(Instant.parse("2026-11-05T13:00:00Z"));

        ejecutar(get("/api/citas/recordatorios"), pacientePedro, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(dentro));
    }

    private String crearCita(Instant inicio) throws Exception {
        return leer(ejecutar(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/citas"),
                pacientePedro, solicitudCita(nutricionistaAna, servicioControlId, inicio))
                .andExpect(status().isCreated())).get("id").asText();
    }
}
