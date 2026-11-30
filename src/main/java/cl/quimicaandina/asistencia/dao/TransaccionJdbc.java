package cl.quimicaandina.asistencia.dao;

/**
 * Transacción real sobre el pool Hikari de {@link Conexion}.
 *
 * <p>Todas las conexiones que pidan los DAO durante el trabajo salen del mismo
 * hilo y se enlazan a la conexión transaccional única, de modo que las
 * operaciones compuestas de los servicios comparten un {@code commit} o un
 * {@code rollback}. El pool no cambia: se sigue obteniendo una conexión con
 * {@link Conexion#getConnection()}.</p>
 */
public final class TransaccionJdbc implements Transaccion {

    @Override
    public <T> T ejecutar(Trabajo<T> trabajo) {
        return Conexion.enTransaccion(trabajo);
    }

    @Override
    public <T> T ejecutarLectura(Trabajo<T> trabajo) {
        return Conexion.enTransaccionLectura(trabajo);
    }
}
