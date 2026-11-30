package cl.quimicaandina.asistencia.dao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.zaxxer.hikari.HikariDataSource;
import java.io.IOException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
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

    @Test
    @DisplayName("enTransaccion confirma al terminar y revierte si el trabajo falla")
    void en_transaccion_confirma_y_revierte_todas_las_escrituras() throws SQLException {
        borrarEventosDePrueba();

        Conexion.enTransaccion(() -> {
            assertThat(Conexion.transaccionActiva())
                    .as("el trabajo ve la transacción abierta en su hilo")
                    .isTrue();
            insertarEventoDePrueba("UNO");
            return null;
        });

        assertThat(Conexion.transaccionActiva())
                .as("al terminar se libera el enlace del hilo")
                .isFalse();
        assertThat(contarEventosDePrueba()).isEqualTo(1);

        assertThatThrownBy(() -> Conexion.enTransaccion(() -> {
            insertarEventoDePrueba("DOS");
            throw new IllegalStateException("falla simulada en la transacción");
        }))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("falla simulada");

        assertThat(Conexion.transaccionActiva()).isFalse();
        assertThat(contarEventosDePrueba())
                .as("la segunda escritura revierte junto con la primera")
                .isEqualTo(1);
    }

    @Test
    @DisplayName("enTransaccionLectura usa REPEATABLE_READ y comparte la conexión")
    void en_transaccion_lectura_comparte_conexion_y_snapshot() throws SQLException {
        JdbcConnection[] fisicas = new JdbcConnection[2];
        boolean[] autoCommit = new boolean[2];
        int[] aislamiento = new int[2];

        Conexion.enTransaccionLectura(() -> {
            for (int i = 0; i < 2; i++) {
                try (Connection conexion = Conexion.getConnection()) {
                    fisicas[i] = conexion.unwrap(JdbcConnection.class);
                    autoCommit[i] = conexion.getAutoCommit();
                    aislamiento[i] = conexion.getTransactionIsolation();
                } catch (SQLException e) {
                    throw new RuntimeException(e);
                }
            }
            return null;
        });

        assertThat(fisicas[0]).isSameAs(fisicas[1]);
        assertThat(autoCommit).containsOnly(false);
        assertThat(aislamiento)
                .containsOnly(Connection.TRANSACTION_REPEATABLE_READ);
    }

    private static void borrarEventosDePrueba() throws SQLException {
        ejecutarEvento("DELETE FROM auditoria_evento WHERE actor = 'prueba-transaccion'");
    }

    private static void insertarEventoDePrueba(String accion) {
        ejecutarEvento("INSERT INTO auditoria_evento (actor, accion, detalle) VALUES "
                + "('prueba-transaccion', '" + accion + "', NULL)");
    }

    private static int contarEventosDePrueba() throws SQLException {
        try (Connection conexion = Conexion.getConnection();
             Statement sentencia = conexion.createStatement();
             ResultSet rs = sentencia.executeQuery(
                     "SELECT COUNT(*) FROM auditoria_evento WHERE actor = 'prueba-transaccion'")) {
            rs.next();
            return rs.getInt(1);
        }
    }

    private static void ejecutarEvento(String sql) {
        try (Connection conexion = Conexion.getConnection();
             Statement sentencia = conexion.createStatement()) {
            sentencia.executeUpdate(sql);
        } catch (SQLException e) {
            throw new RuntimeException("No se pudo preparar auditoria_evento: " + e.getMessage(), e);
        }
    }
}
