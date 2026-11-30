package cl.quimicaandina.asistencia.dao;

import java.util.Objects;

/**
 * Frontera transaccional que comparten los servicios para agrupar varias
 * escrituras (o varias lecturas relacionadas) en una sola conexión JDBC.
 *
 * <p>La capa de servicio no puede importar {@code java.sql}: esta interfaz
 * mantiene el contrato en términos de una unidad de trabajo y deja que
 * {@link TransaccionJdbc} hable con el pool de {@link Conexion}. El trabajo se
 * ejecuta una sola vez; si lanza una excepción, la implementación real revierte
 * todo lo escrito antes de propagarla.</p>
 *
 * <p>Para los dobles de prueba existe {@link #directa()}, que ejecuta el trabajo
 * sin abrir una conexión y conserva el comportamiento histórico de los
 * constructores inyectables.</p>
 */
public interface Transaccion {

    /**
     * Ejecuta el trabajo dentro de una transacción de escritura.
     *
     * <p>Si ya hay una transacción abierta en el hilo actual, el trabajo se une
     * a ella sin confirmar ni revertir: la transacción exterior decide.</p>
     *
     * @param trabajo operación que se quiere hacer atómica
     * @param <T> tipo de resultado
     * @return el resultado que produzca el trabajo
     */
    <T> T ejecutar(Trabajo<T> trabajo);

    /**
     * Ejecuta el trabajo dentro de una transacción de solo lectura.
     *
     * <p>La implementación JDBC usa aislamiento {@code REPEATABLE_READ} para
     * que dos consultas consecutivas vean el mismo snapshot. La implementación
     * directa solo ejecuta el trabajo, sin conexión compartida.</p>
     */
    default <T> T ejecutarLectura(Trabajo<T> trabajo) {
        return ejecutar(trabajo);
    }

    /** Unidad de trabajo que puede devolver un resultado o {@code null}. */
    @FunctionalInterface
    interface Trabajo<T> {

        /**
         * Ejecuta el trabajo.
         *
         * <p>Los DAO ya traducen {@code SQLException} a excepciones de tiempo de
         * ejecución, así que la interfaz no declara excepciones comprobadas.</p>
         *
         * @return resultado del trabajo
         */
        T ejecutar();
    }

    /**
     * Implementación sin transacción para pruebas unitarias con dobles.
     *
     * @return ejecutor directo que no abre conexiones
     */
    static Transaccion directa() {
        return new Transaccion() {
            @Override
            public <T> T ejecutar(Trabajo<T> trabajo) {
                return Objects.requireNonNull(trabajo, "trabajo").ejecutar();
            }
        };
    }
}
