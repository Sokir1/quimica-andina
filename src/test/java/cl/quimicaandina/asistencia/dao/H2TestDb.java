package cl.quimicaandina.asistencia.dao;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.stream.Collectors;
import org.h2.jdbcx.JdbcDataSource;

/**
 * Base H2 en memoria compartida por las pruebas de integracion de los DAO.
 *
 * <p>{@link Conexion} resuelve {@code db.url}, {@code db.user} y
 * {@code db.password} al crear el pool, no al cargar la clase. Por eso todas
 * las pruebas de integracion deben apuntar a la misma URL: comparten el pool
 * abierto, y si cada clase usara una base distinta el contenido cambiaria segun
 * el orden de ejecucion. Cada clase que toca {@code Conexion} cierra el pool en
 * su {@code @BeforeAll} para que el siguiente se cree con la configuracion
 * vigente. El esquema se crea con {@code CREATE TABLE IF NOT EXISTS}, de modo
 * que cada clase puede invocar {@link #inicializarEsquema()} sin importar el
 * orden de ejecucion.</p>
 */
final class H2TestDb {

    static final String URL;
    static final String USUARIO = "sa";
    static final String CLAVE = "";

    static {
        URL = "jdbc:h2:mem:asistencia_integracion;MODE=MySQL;"
                + "DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1";
        // Se fijan antes de la primera conexion al pool: Conexion lee db.*
        // cuando crea el pool. H2 acepta el usuario "sa" con clave vacia.
        System.setProperty("db.url", URL);
        System.setProperty("db.user", USUARIO);
        System.setProperty("db.password", CLAVE);
    }

    private H2TestDb() {
    }

    static JdbcDataSource fuente() {
        JdbcDataSource fuente = new JdbcDataSource();
        fuente.setURL(URL);
        fuente.setUser(USUARIO);
        fuente.setPassword(CLAVE);
        return fuente;
    }

    /** Ejecuta schema-h2.sql; las tablas ya creadas se omiten. */
    static void inicializarEsquema() throws IOException, SQLException {
        try (Connection conexion = fuente().getConnection()) {
            ejecutarScript(conexion, "schema-h2.sql");
        }
    }

    /** Ejecuta un script SQL del classpath ignorando lineas de comentario. */
    static void ejecutarScript(Connection conexion, String recurso)
            throws IOException, SQLException {
        String script;
        try (InputStream entrada = H2TestDb.class.getResourceAsStream("/" + recurso)) {
            if (entrada == null) {
                throw new IOException("No se encontro el recurso " + recurso
                        + " en src/test/resources");
            }
            script = new String(entrada.readAllBytes(), StandardCharsets.UTF_8);
        }
        String sinComentarios = script.lines()
                .filter(linea -> !linea.strip().startsWith("--"))
                .collect(Collectors.joining("\n"));
        try (Statement sentencia = conexion.createStatement()) {
            for (String instruccion : sinComentarios.split(";")) {
                if (!instruccion.isBlank()) {
                    sentencia.execute(instruccion);
                }
            }
        }
    }
}
