package cl.quimicaandina.asistencia.dao;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Fuente de conexiones JDBC de la aplicación, respaldada por un pool HikariCP.
 *
 * <p>La configuración conserva el contrato histórico: {@link #URL} y
 * {@link #USUARIO} se resuelven una sola vez, al cargar la clase, priorizando
 * la propiedad JVM ({@code db.url}, {@code db.user}) sobre la variable de
 * entorno ({@code DB_URL}, {@code DB_USER}) y, al final, el valor por defecto.
 * La clave ({@code db.password} o {@code DB_PASSWORD}) se lee al crear el pool.
 * Las pruebas H2 fijan {@code db.url} antes de que esta clase se inicialice, de
 * modo que el pool apunta a su base en memoria.</p>
 *
 * <p>El pool se crea perezosamente en el primer {@link #getConnection()} y se
 * puede cerrar explícitamente con {@link #cerrar()}. Además se registra un
 * shutdown hook para cerrarlo cuando la JVM termina sin una llamada explícita.</p>
 *
 * <p>Valores elegidos para una aplicación de escritorio:</p>
 * <ul>
 *   <li>{@value #TAMANO_MAXIMO_POOL} conexiones como máximo y
 *       {@value #CONEXIONES_MINIMAS_IDLE} inactivas como mínimo: alcanza para
 *       los {@code SwingWorker} de la UI sin acercarse al
 *       {@code max_connections} de MariaDB.</li>
 *   <li>{@code connectionTimeout} de {@value #TIMEOUT_CONEXION_MS} ms: fallar
 *       rápido en lugar de congelar la interfaz esperando el valor por defecto
 *       de 30 s.</li>
 *   <li>{@code queryTimeout} de {@value #TIMEOUT_CONSULTA_SEGUNDOS} s en cada
 *       {@link Statement}: ninguna consulta queda colgada indefinidamente.</li>
 *   <li>{@code idleTimeout} de {@value #TIMEOUT_INACTIVIDAD_MS} ms y
 *       {@code maxLifetime} de {@value #VIDA_MAXIMA_MS} ms: reciclan las
 *       conexiones antes de que el servidor las corte.</li>
 * </ul>
 */
public final class Conexion {

    /** Tamaño máximo del pool; acotado para una instancia de escritorio. */
    static final int TAMANO_MAXIMO_POOL = 10;

    /** Conexiones inactivas que se conservan listas para la UI. */
    static final int CONEXIONES_MINIMAS_IDLE = 2;

    /** Espera máxima para obtener una conexión del pool. */
    static final long TIMEOUT_CONEXION_MS = 5_000L;

    /** Tiempo máximo de ejecución de cada sentencia. */
    static final int TIMEOUT_CONSULTA_SEGUNDOS = 10;

    /** Una conexión inactiva se libera después de este tiempo. */
    static final long TIMEOUT_INACTIVIDAD_MS = 600_000L;

    /** Vida máxima de una conexión física antes de reciclarla. */
    static final long VIDA_MAXIMA_MS = 1_800_000L;

    /** La validación de una conexión no debe demorar más que esto. */
    private static final long TIMEOUT_VALIDACION_MS = 3_000L;

    /** Nombre visible del pool en logs y JMX. */
    private static final String NOMBRE_POOL = "asistencia-pool";

    private static final Logger LOG = LoggerFactory.getLogger(Conexion.class);

    private static final Object CANDADO = new Object();
    private static final AtomicBoolean GANCHO_REGISTRADO = new AtomicBoolean();

    /** Pool compartido; {@code null} mientras no se haya creado o tras cerrarlo. */
    private static volatile HikariDataSource fuente;

    public static final String URL =
            configurar("db.url", "DB_URL", "jdbc:mariadb://localhost:3306/sistema_asistencia");
    public static final String USUARIO = configurar("db.user", "DB_USER", "asistencia");

    private Conexion() {
    }

    private static String configurar(String propiedad, String variable, String defecto) {
        String valor = System.getProperty(propiedad);
        if (valor == null) {
            valor = System.getenv(variable);
        }
        return valor == null ? defecto : valor;
    }

    /**
     * Obtiene una conexión del pool.
     *
     * <p>La conexión se devuelve al pool al cerrarla; los DAO ya lo hacen con
     * {@code try-with-resources}. Las sentencias creadas a partir de esta
     * conexión nacen con {@link #TIMEOUT_CONSULTA_SEGUNDOS} de {@code queryTimeout}.</p>
     *
     * @return conexión del pool, ajustada con el timeout de consulta
     * @throws SQLException si falta la clave, el pool está agotado o la base no
     *         responde dentro de {@link #TIMEOUT_CONEXION_MS}
     */
    public static Connection getConnection() throws SQLException {
        return conTimeoutDeConsulta(fuente().getConnection());
    }

    /**
     * Devuelve el pool compartido, creándolo en la primera llamada.
     *
     * <p>Visible a nivel de paquete para que las pruebas verifiquen la
     * configuración efectiva del pool.</p>
     *
     * @return pool Hikari activo
     * @throws SQLException si falta la clave de la base
     */
    static HikariDataSource fuente() throws SQLException {
        HikariDataSource actual = fuente;
        if (actual != null && !actual.isClosed()) {
            return actual;
        }
        synchronized (CANDADO) {
            actual = fuente;
            if (actual == null || actual.isClosed()) {
                actual = crearFuente();
                fuente = actual;
            }
            return actual;
        }
    }

    /**
     * Cierra el pool y libera sus conexiones. Es idempotente: si no hay pool
     * abierto no hace nada. Después de cerrarlo, el siguiente
     * {@link #getConnection()} crea un pool nuevo.
     */
    public static void cerrar() {
        HikariDataSource actual;
        synchronized (CANDADO) {
            actual = fuente;
            fuente = null;
        }
        if (actual != null) {
            actual.close();
            LOG.info("Pool Hikari '{}' cerrado.", NOMBRE_POOL);
        }
    }

    private static HikariDataSource crearFuente() throws SQLException {
        String clave = configurar("db.password", "DB_PASSWORD", null);
        if (clave == null) {
            throw new SQLException("Configure DB_PASSWORD antes de iniciar el sistema.");
        }

        HikariConfig configuracion = new HikariConfig();
        configuracion.setPoolName(NOMBRE_POOL);
        configuracion.setJdbcUrl(URL);
        configuracion.setUsername(USUARIO);
        configuracion.setPassword(clave);
        configuracion.setMaximumPoolSize(TAMANO_MAXIMO_POOL);
        configuracion.setMinimumIdle(CONEXIONES_MINIMAS_IDLE);
        configuracion.setConnectionTimeout(TIMEOUT_CONEXION_MS);
        configuracion.setValidationTimeout(TIMEOUT_VALIDACION_MS);
        configuracion.setIdleTimeout(TIMEOUT_INACTIVIDAD_MS);
        configuracion.setMaxLifetime(VIDA_MAXIMA_MS);
        // Si la base está caída al arrancar se prefiere diferir el fallo al
        // primer getConnection(), donde connectionTimeout acota la espera.
        configuracion.setInitializationFailTimeout(-1);

        HikariDataSource creada = new HikariDataSource(configuracion);
        registrarCierreAlSalir();
        LOG.info("Pool Hikari '{}' iniciado para {} (máximo {} conexiones, "
                        + "connectionTimeout {} ms, queryTimeout {} s).",
                NOMBRE_POOL, URL, TAMANO_MAXIMO_POOL, TIMEOUT_CONEXION_MS,
                TIMEOUT_CONSULTA_SEGUNDOS);
        return creada;
    }

    /** Garantiza una única llamada a {@link #cerrar()} al terminar la JVM. */
    private static void registrarCierreAlSalir() {
        if (GANCHO_REGISTRADO.compareAndSet(false, true)) {
            Runtime.getRuntime().addShutdownHook(
                    new Thread(Conexion::cerrar, "cierre-pool-asistencia"));
        }
    }

    /**
     * Envuelve la conexión del pool para que cada {@link Statement} que cree
     * tenga el {@code queryTimeout} común, sin repetir la configuración en cada
     * DAO.
     */
    private static Connection conTimeoutDeConsulta(Connection conexion) {
        return (Connection) Proxy.newProxyInstance(
                Conexion.class.getClassLoader(),
                new Class<?>[] {Connection.class},
                (proxy, metodo, argumentos) -> {
                    Object resultado = invocar(conexion, metodo, argumentos);
                    if (resultado instanceof Statement sentencia) {
                        try {
                            sentencia.setQueryTimeout(TIMEOUT_CONSULTA_SEGUNDOS);
                        } catch (SQLException error) {
                            sentencia.close();
                            throw error;
                        }
                    }
                    return resultado;
                });
    }

    private static Object invocar(Connection conexion, Method metodo, Object[] argumentos)
            throws Throwable {
        try {
            return metodo.invoke(conexion, argumentos);
        } catch (InvocationTargetException error) {
            throw error.getCause();
        }
    }
}
