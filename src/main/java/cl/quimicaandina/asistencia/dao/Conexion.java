package cl.quimicaandina.asistencia.dao;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Fuente de conexiones JDBC de la aplicación, respaldada por un pool HikariCP.
 *
 * <p>La configuración se resuelve al crear el pool, no al cargar la clase:
 * {@code db.url} o {@code DB_URL} y {@code db.user} o {@code DB_USER} se leen
 * en ese momento, priorizando la propiedad JVM sobre la variable de entorno y,
 * al final, el valor por defecto; la clave ({@code db.password} o
 * {@code DB_PASSWORD}) se lee en la misma creación. Como el pool se crea en el
 * primer {@link #getConnection()} (o después de {@link #cerrar()}), el orden en
 * que otras clases o pruebas fijen esas propiedades deja de importar: siempre
 * se usa la configuración vigente. Las pruebas H2 fijan {@code db.url} antes de
 * pedir su primera conexión, de modo que el pool apunta a su base en memoria.</p>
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

    /**
     * Conexión de la transacción explícita del hilo actual.
     *
     * <p>Mientras tiene valor, {@link #getConnection()} devuelve una vista de
     * esa misma conexión para que todos los DAO participen del {@code commit} o
     * del {@code rollback} que administra {@link #enTransaccion}. El enlace es
     * por hilo: dos {@code SwingWorker} concurrentes no comparten transacción.</p>
     */
    private static final ThreadLocal<Connection> TRANSACCION = new ThreadLocal<>();

    /** URL usada cuando no hay {@code db.url} ni {@code DB_URL}. */
    private static final String URL_POR_DEFECTO =
            "jdbc:mariadb://localhost:3306/sistema_asistencia";

    /** Usuario usado cuando no hay {@code db.user} ni {@code DB_USER}. */
    private static final String USUARIO_POR_DEFECTO = "asistencia";

    private Conexion() {
    }

    /**
     * URL efectiva de la base, resuelta con las propiedades vigentes.
     *
     * <p>Se consulta al crear el pool, de modo que un cambio de {@code db.url}
     * seguido de {@link #cerrar()} se aplica al siguiente
     * {@link #getConnection()}. Visible a nivel de paquete para las pruebas.</p>
     *
     * @return URL de conexión vigente
     */
    static String url() {
        return configurar("db.url", "DB_URL", URL_POR_DEFECTO);
    }

    /**
     * Usuario efectivo de la base, resuelto con las propiedades vigentes.
     *
     * <p>Se consulta al crear el pool, igual que {@link #url()}. Visible a
     * nivel de paquete para las pruebas.</p>
     *
     * @return usuario de conexión vigente
     */
    static String usuario() {
        return configurar("db.user", "DB_USER", USUARIO_POR_DEFECTO);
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
     * <p>Dentro de {@link #enTransaccion}, devuelve una vista de la conexión
     * transaccional del hilo: cerrarla no cierra la conexión real, de modo que
     * cada DAO puede seguir usando su {@code try-with-resources} sin cortar la
     * transacción común.</p>
     *
     * @return conexión del pool, ajustada con el timeout de consulta
     * @throws SQLException si falta la clave, el pool está agotado o la base no
     *         responde dentro de {@link #TIMEOUT_CONEXION_MS}
     */
    public static Connection getConnection() throws SQLException {
        Connection transaccional = TRANSACCION.get();
        if (transaccional != null) {
            return conTimeoutDeConsulta(sinCerrar(transaccional));
        }
        return conTimeoutDeConsulta(fuente().getConnection());
    }

    /**
     * Indica si el hilo actual ya está dentro de una transacción explícita.
     *
     * <p>La auditoría lo consulta para decidir si un fallo del evento debe
     * propagarse y revertir la operación de negocio.</p>
     *
     * @return {@code true} si hay una transacción abierta en este hilo
     */
    public static boolean transaccionActiva() {
        return TRANSACCION.get() != null;
    }

    /**
     * Ejecuta un trabajo dentro de una transacción de escritura.
     *
     * <p>Obtiene una conexión del pool con {@code try-with-resources}, la pone en
     * {@code autoCommit=false}, la enlaza al hilo actual y confirma al terminar.
     * Si el trabajo falla, revierte antes de propagar la misma excepción. Si ya
     * hay una transacción abierta en el hilo, el trabajo se une a ella: no se
     * confirma ni se revierte por separado.</p>
     *
     * @param trabajo operación compuesta que debe ser atómica
     * @param <T> tipo de resultado
     * @return resultado del trabajo
     */
    public static <T> T enTransaccion(Transaccion.Trabajo<T> trabajo) {
        return ejecutarTransaccion(trabajo, false);
    }

    /**
     * Ejecuta un trabajo dentro de una transacción de solo lectura.
     *
     * <p>Usa el mismo enlace de conexión que {@link #enTransaccion}, pero sube
     * el aislamiento a {@code REPEATABLE_READ} mientras dura el trabajo: las dos
     * consultas del resumen ven el mismo snapshot y no pueden mezclar datos de
     * dos instantes distintos.</p>
     *
     * @param trabajo lecturas relacionadas que deben ser consistentes
     * @param <T> tipo de resultado
     * @return resultado del trabajo
     */
    public static <T> T enTransaccionLectura(Transaccion.Trabajo<T> trabajo) {
        return ejecutarTransaccion(trabajo, true);
    }

    private static <T> T ejecutarTransaccion(Transaccion.Trabajo<T> trabajo,
            boolean soloLectura) {
        Objects.requireNonNull(trabajo, "trabajo");
        if (TRANSACCION.get() != null) {
            // Transacción anidada: la exterior sigue siendo la dueña del commit.
            return trabajo.ejecutar();
        }

        try (Connection conexion = fuente().getConnection()) {
            boolean autoCommitOriginal = conexion.getAutoCommit();
            int aislamientoOriginal = conexion.getTransactionIsolation();
            try {
                if (soloLectura) {
                    conexion.setTransactionIsolation(Connection.TRANSACTION_REPEATABLE_READ);
                }
                conexion.setAutoCommit(false);
                TRANSACCION.set(conexion);
                T resultado;
                try {
                    resultado = trabajo.ejecutar();
                } catch (RuntimeException | Error error) {
                    revertir(conexion);
                    throw error;
                }
                try {
                    conexion.commit();
                } catch (SQLException error) {
                    revertir(conexion);
                    throw error;
                }
                return resultado;
            } finally {
                TRANSACCION.remove();
                restaurar(conexion, autoCommitOriginal, aislamientoOriginal);
            }
        } catch (SQLException e) {
            throw new RuntimeException(
                    "Error al ejecutar la transacción: " + e.getMessage(), e);
        }
    }

    /** Revierte la transacción; un fallo del rollback no oculta el original. */
    private static void revertir(Connection conexion) {
        try {
            conexion.rollback();
        } catch (SQLException e) {
            LOG.warn("No se pudo revertir la transacción: {}", e.getMessage());
            LOG.debug("Detalle del fallo de rollback", e);
        }
    }

    /** Restaura el estado que tenía la conexión del pool antes de la transacción. */
    private static void restaurar(Connection conexion, boolean autoCommitOriginal,
            int aislamientoOriginal) {
        try {
            if (conexion.getTransactionIsolation() != aislamientoOriginal) {
                conexion.setTransactionIsolation(aislamientoOriginal);
            }
            if (conexion.getAutoCommit() != autoCommitOriginal) {
                conexion.setAutoCommit(autoCommitOriginal);
            }
        } catch (SQLException e) {
            LOG.debug("No se pudo restaurar el estado de la conexión transaccional: {}",
                    e.getMessage());
        }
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

        String url = url();
        String usuario = usuario();
        HikariConfig configuracion = new HikariConfig();
        configuracion.setPoolName(NOMBRE_POOL);
        configuracion.setJdbcUrl(url);
        configuracion.setUsername(usuario);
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
                NOMBRE_POOL, url, TAMANO_MAXIMO_POOL, TIMEOUT_CONEXION_MS,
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

    /**
     * Vista de una conexión transaccional cuyo {@code close()} no hace nada.
     *
     * <p>Los DAO cierran siempre la conexión que reciben; durante una
     * transacción ese cierre debe ser inocuo para no devolver la conexión al
     * pool antes del {@code commit}.</p>
     */
    private static Connection sinCerrar(Connection conexion) {
        return (Connection) Proxy.newProxyInstance(
                Conexion.class.getClassLoader(),
                new Class<?>[] {Connection.class},
                (proxy, metodo, argumentos) -> {
                    if ("close".equals(metodo.getName())) {
                        return null;
                    }
                    return invocar(conexion, metodo, argumentos);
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
