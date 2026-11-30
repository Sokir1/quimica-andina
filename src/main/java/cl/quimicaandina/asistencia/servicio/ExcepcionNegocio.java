package cl.quimicaandina.asistencia.servicio;

/** Excepcion con mensaje legible para el usuario cuando una regla de negocio no se cumple. */
public class ExcepcionNegocio extends RuntimeException {

    public ExcepcionNegocio(String mensaje) {
        super(mensaje);
    }

    /**
     * Conserva la causa técnica (por ejemplo, una {@code SQLException} de
     * integridad) sin exponerla en el mensaje que ve la persona usuaria.
     */
    public ExcepcionNegocio(String mensaje, Throwable causa) {
        super(mensaje, causa);
    }
}
