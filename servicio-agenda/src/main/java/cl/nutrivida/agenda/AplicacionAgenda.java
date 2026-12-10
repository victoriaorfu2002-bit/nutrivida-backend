package cl.nutrivida.agenda;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication(scanBasePackages = {"cl.nutrivida.comun", "cl.nutrivida.agenda"})
@EnableScheduling
public class AplicacionAgenda {

    public static void main(String[] argumentos) {
        SpringApplication.run(AplicacionAgenda.class, argumentos);
    }
}
