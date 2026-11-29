package cl.quimicaandina.asistencia.dao;

import static org.assertj.core.api.Assertions.assertThat;

import cl.quimicaandina.asistencia.modelo.Feriado;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Pruebas de integracion de {@link FeriadoDaoJdbc} contra H2 en modo MySQL.
 *
 * <p>La tabla feriado la crea la migracion V5 en MariaDB; en las pruebas se
 * replica en {@code schema-h2.sql}.</p>
 */
@Tag("integration")
@DisplayName("FeriadoDaoJdbc contra H2: calendario de feriados")
class FeriadoDaoJdbcTest {

    private static final LocalDate DIA_NUEVO = LocalDate.of(2026, 1, 1);
    private static final LocalDate DIA_TRABAJO = LocalDate.of(2026, 5, 1);

    private static JdbcDataSource fuente;
    private final FeriadoDaoJdbc dao = new FeriadoDaoJdbc();

    @BeforeAll
    static void prepararEsquema() throws Exception {
        fuente = H2TestDb.fuente();
        H2TestDb.inicializarEsquema();
    }

    @BeforeEach
    void sembrarFeriados() throws SQLException {
        try (Connection conexion = fuente.getConnection();
             Statement sentencia = conexion.createStatement()) {
            sentencia.execute("DELETE FROM feriado");
            sentencia.execute("INSERT INTO feriado (fecha, descripcion) VALUES "
                    + "('2026-05-01', 'Día Nacional del Trabajo'), "
                    + "('2026-01-01', 'Año Nuevo')");
        }
    }

    @Test
    @DisplayName("buscarPorFecha devuelve el feriado y su descripción")
    void buscar_por_fecha_devuelve_el_feriado() {
        Feriado feriado = dao.buscarPorFecha(DIA_TRABAJO);

        assertThat(feriado).isNotNull();
        assertThat(feriado.getFecha()).isEqualTo(DIA_TRABAJO);
        assertThat(feriado.getDescripcion()).isEqualTo("Día Nacional del Trabajo");
    }

    @Test
    @DisplayName("buscarPorFecha devuelve null si la fecha no es feriado")
    void buscar_por_fecha_sin_feriado_devuelve_null() {
        assertThat(dao.buscarPorFecha(LocalDate.of(2026, 3, 2))).isNull();
    }

    @Test
    @DisplayName("listarTodos devuelve los feriados ordenados por fecha")
    void listar_todos_devuelve_los_feriados_ordenados() {
        assertThat(dao.listarTodos())
                .extracting(Feriado::getFecha)
                .containsExactly(DIA_NUEVO, DIA_TRABAJO);
    }
}
