package cl.quimicaandina.asistencia.dao;

import static org.assertj.core.api.Assertions.assertThat;

import cl.quimicaandina.asistencia.modelo.Turno;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Pruebas de integracion de {@link TurnoDaoJdbc} contra H2 en modo MySQL.
 *
 * <p>Verifican el JOIN empleado-turno que usa el servicio para calcular V5 y V6
 * con el horario asignado a cada trabajador.</p>
 */
@Tag("integration")
@DisplayName("TurnoDaoJdbc contra H2: turno asignado al empleado")
class TurnoDaoJdbcTest {

    private static JdbcDataSource fuente;
    private final TurnoDaoJdbc dao = new TurnoDaoJdbc();

    @BeforeAll
    static void prepararEsquema() throws Exception {
        fuente = H2TestDb.fuente();
        H2TestDb.inicializarEsquema();
    }

    @BeforeEach
    void sembrarDatos() throws SQLException {
        try (Connection conexion = fuente.getConnection();
             Statement sentencia = conexion.createStatement()) {
            sentencia.execute("DELETE FROM registro_asistencia");
            sentencia.execute("DELETE FROM empleado");
            sentencia.execute("DELETE FROM feriado");
            sentencia.execute("DELETE FROM area");
            sentencia.execute("DELETE FROM turno");
            sentencia.execute("INSERT INTO area (id_area, nombre_area) VALUES (1, 'Bodega')");
            sentencia.execute("INSERT INTO turno (id_turno, nombre_turno, hora_entrada, hora_salida) VALUES "
                    + "(1, 'Mañana temprano', '07:00:00', '16:00:00'), "
                    + "(2, 'Tarde', '12:00:00', '20:00:00')");
            sentencia.execute("INSERT INTO empleado (id_empleado, run, nombres, apellidos, id_turno, id_area) "
                    + "VALUES (1, '90.000.001-4', 'Ana', 'Pérez', 2, 1)");
        }
    }

    @Test
    @DisplayName("buscarPorEmpleado devuelve el turno asignado con sus horas")
    void buscar_por_empleado_devuelve_el_turno_asignado() {
        Turno turno = dao.buscarPorEmpleado(1);

        assertThat(turno).isNotNull();
        assertThat(turno.getIdTurno()).isEqualTo(2);
        assertThat(turno.getNombreTurno()).isEqualTo("Tarde");
        assertThat(turno.getHoraEntrada()).isEqualTo(java.time.LocalTime.of(12, 0));
        assertThat(turno.getHoraSalida()).isEqualTo(java.time.LocalTime.of(20, 0));
    }

    @Test
    @DisplayName("buscarPorEmpleado devuelve null si el empleado no existe")
    void buscar_por_empleado_inexistente_devuelve_null() {
        assertThat(dao.buscarPorEmpleado(999)).isNull();
    }

    @Test
    @DisplayName("listarTodos devuelve los turnos ordenados por identificador")
    void listar_todos_devuelve_los_turnos_ordenados() {
        assertThat(dao.listarTodos())
                .extracting(Turno::getIdTurno)
                .containsExactly(1, 2);
    }
}
