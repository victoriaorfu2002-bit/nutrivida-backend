package cl.nutrivida.comun.seguridad;

public interface VerificadorRevocacion {

    String PREFIJO_INVALIDACION_USUARIO = "usuario:";

    boolean estaRevocado(UsuarioAutenticado usuario);
}
