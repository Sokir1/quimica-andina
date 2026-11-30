package cl.quimicaandina.asistencia.dao;

import static org.assertj.core.api.Assertions.assertThat;

import com.zaxxer.hikari.HikariDataSource;
import java.io.IOException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import org.h2.jdbc.JdbcConnection;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Pruebas del pool Hikari de {@link Conexion} contra H2 en memoria.
 *
 * <p>Comparte la base de {@link H2TestDb} porque {@link Conexion} fija su URL
 * al cargar la clase: así esta prueba puede convivir en la misma JVM con las
 * pruebas H2 de los DAO sin cambiar la configuración global. Solo se necesitan
 * conexiones y {@code SELECT 1}; no se modifican datos.</p>
 */
@DisplayName("Conexion: pool Hikari y timeouts")
class ConexionTest {

    @BeforeAll
    static void prepararBaseYConfiguracion() throws IOException, SQLException {
        // H2TestDb fija db.url/db.user/db.password en su bloque estático, antes
        // de que Conexion se cargue (sus constantes se leen una sola vez).
        H2TestDb.inicializarEsquema();
        Conexion.cerrar();
    }

    @AfterEach
    void cerrarPool() {
        Conexion.cerrar();
    }

    @Test
    @DisplayName("Reutiliza conexiones del pool y lo cierra limpio")
    void reutiliza_conexiones_y_cierra_el_pool() throws SQLException {
        JdbcConnection fisica;
        try (Connection primera = Conexion.getConnection()) {
            assertThat(primera.isClosed()).isFalse();
            assertThat(primera.isWrapperFor(JdbcConnection.class)).isTrue();
            fisica = primera.unwrap(JdbcConnection.class);
        }

        try (Connection segunda = Conexion.getConnection()) {
            assertThat(segunda.unwrap(JdbcConnection.class))
                    .as("la conexión física se reutiliza después de cerrar la primera")
                    .isSameAs(fisica);
        }

        HikariDataSource pool = Conexion.fuente();
        assertThat(pool.isRunning()).isTrue();
        assertThat(pool.getMaximumPoolSize()).isEqualTo(Conexion.TAMANO_MAXIMO_POOL);
        assertThat(pool.getConnectionTimeout()).isEqualTo(Conexion.TIMEOUT_CONEXION_MS);

        Conexion.cerrar();

        assertThat(pool.isClosed()).isTrue();
        assertThat(pool.isRunning()).isFalse();
    }

    @Test
    @DisplayName("Cada sentencia nace con el queryTimeout configurado")
    void cada_sentencia_nace_con_el_query_timeout_configurado() throws SQLException {
        try (Connection conexion = Conexion.getConnection();
             Statement sentencia = conexion.createStatement();
             PreparedStatement preparada = conexion.prepareStatement("SELECT 1")) {
            assertThat(sentencia.getQueryTimeout())
                    .isEqualTo(Conexion.TIMEOUT_CONSULTA_SEGUNDOS);
            assertThat(preparada.getQueryTimeout())
                    .isEqualTo(Conexion.TIMEOUT_CONSULTA_SEGUNDOS);
        }
    }
}
