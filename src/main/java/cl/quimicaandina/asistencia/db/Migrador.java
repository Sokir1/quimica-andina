package cl.quimicaandina.asistencia.db;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.FlywayException;
import org.flywaydb.core.api.output.MigrateResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Aplica el historial de migraciones versionadas de {@code database/migrations}
 * sobre MariaDB mediante Flyway.
 *
 * <p>Ubicación elegida: {@value #UBICACION_MIGRACIONES}. El original vive en
 * {@code database/migrations}; {@code scripts/migrate.ps1} sincroniza esa copia
 * en {@code src/main/resources/db/migration} y Maven la empaqueta en el fat
 * jar. Así el migrador funciona igual desde el IDE, desde {@code target/classes}
 * y desde el jar distribuible. Nunca edites la copia de recursos a mano: se
 * regenera desde {@code database/migrations}.</p>
 *
 * <p>Configuración por variables de entorno:</p>
 * <ul>
 *   <li>{@code DB_URL}: por defecto
 *       {@value #URL_POR_DEFECTO}.</li>
 *   <li>{@code DB_USER}: por defecto {@value #USUARIO_POR_DEFECTO}.</li>
 *   <li>{@code DB_PASSWORD}: obligatoria.</li>
 * </ul>
 *
 * <p>La operación es idempotente: Flyway registra cada versión en
 * {@code flyway_schema_history} y no vuelve a aplicarla. Si la base no
 * responde, falla con un mensaje que indica la URL y el comando de Docker a
 * revisar.</p>
 */
public final class Migrador {

    private static final Logger LOG = LoggerFactory.getLogger(Migrador.class);

    /** Clase de recurso empaquetada en el jar; ver {@code database/migrations}. */
    public static final String UBICACION_MIGRACIONES = "classpath:db/migration";

    /**
     * Puerto 3306, el mismo default que {@code Conexion}. Con el MariaDB de
     * {@code docker compose}, que publica el 3307, hay que definir
     * {@code DB_URL} (igual que para la aplicación).
     */
    public static final String URL_POR_DEFECTO =
            "jdbc:mariadb://localhost:3306/sistema_asistencia";

    public static final String USUARIO_POR_DEFECTO = "asistencia";

    private Migrador() {
    }

    /**
     * Punto de entrada para ejecutar las migraciones desde la consola.
     *
     * @param args no se usan; la configuración es por variables de entorno
     */
    public static void main(String[] args) {
        try {
            int aplicadas = migrar();
            LOG.info("Migrador finalizado: {} migración(es) aplicada(s) en esta ejecución.", aplicadas);
        } catch (IllegalStateException e) {
            LOG.error("{}", e.getMessage());
            LOG.debug("Detalle técnico del fallo del migrador", e);
            System.exit(1);
        }
    }

    /**
     * Aplica todas las migraciones pendientes y devuelve cuántas ejecutó.
     *
     * <p>Se puede invocar desde {@code Principal} al arrancar la aplicación;
     * si no hay migraciones pendientes devuelve {@code 0} sin modificar el
     * esquema (Flyway compara versión y checksum del historial).</p>
     *
     * @return cantidad de migraciones aplicadas en esta llamada
     * @throws IllegalStateException si falta configuración, la base no responde
     *         o alguna migración falla
     */
    public static int migrar() {
        String url = valor("DB_URL", URL_POR_DEFECTO);
        String usuario = valor("DB_USER", USUARIO_POR_DEFECTO);
        String clave = System.getenv("DB_PASSWORD");

        if (clave == null || clave.isBlank()) {
            throw new IllegalStateException(
                    "Falta la variable de entorno DB_PASSWORD. Definila con la clave de "
                    + "MARIADB_USER (por ejemplo, la de tu archivo .env) antes de migrar.");
        }

        verificarConexion(url, usuario, clave);

        try {
            LOG.info("Aplicando migraciones Flyway desde {} en {} ...", UBICACION_MIGRACIONES, url);
            MigrateResult resultado = Flyway.configure()
                    .dataSource(url, usuario, clave)
                    .locations(UBICACION_MIGRACIONES)
                    .baselineOnMigrate(false)
                    .connectRetries(5)
                    .load()
                    .migrate();

            if (resultado.migrationsExecuted == 0) {
                LOG.info("La base ya estaba al día: no había migraciones pendientes.");
            } else {
                LOG.info("Se aplicaron {} migración(es); esquema al día.",
                        resultado.migrationsExecuted);
            }
            return resultado.migrationsExecuted;
        } catch (FlywayException e) {
            throw new IllegalStateException(
                    "Falló la aplicación de migraciones en " + url + ". Revisá "
                    + "database/migrations y el historial flyway_schema_history. Causa: "
                    + e.getMessage(), e);
        }
    }

    /**
     * Comprueba la conexión antes de invocar a Flyway para que el error más
     * frecuente (contenedor apagado o todavía inicializando) se explique solo.
     */
    private static void verificarConexion(String url, String usuario, String clave) {
        DriverManager.setLoginTimeout(5);
        try (Connection conexion = DriverManager.getConnection(url, usuario, clave)) {
            LOG.debug("Conexión verificada con {} como {}.", url, usuario);
        } catch (SQLException e) {
            throw new IllegalStateException(
                    "No se pudo conectar a la base de datos en " + url + " con el usuario "
                    + usuario + ". Verificá que MariaDB esté arriba y healthy: "
                    + "`docker compose up -d db` y `docker compose ps`. Causa: "
                    + e.getMessage(), e);
        }
    }

    private static String valor(String nombre, String porDefecto) {
        String valor = System.getenv(nombre);
        return valor == null || valor.isBlank() ? porDefecto : valor.trim();
    }
}
