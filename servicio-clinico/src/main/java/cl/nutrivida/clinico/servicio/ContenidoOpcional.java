package cl.nutrivida.clinico.servicio;

import java.util.List;

final class ContenidoOpcional {

    private ContenidoOpcional() {
    }

    static String texto(String nuevo, String actual) {
        if (nuevo == null) {
            return actual;
        }
        return nuevo.isBlank() ? null : nuevo.trim();
    }

    static List<String> lista(List<String> nueva, List<String> actual) {
        if (nueva == null) {
            return actual;
        }
        return nueva.stream().map(String::trim).toList();
    }
}
