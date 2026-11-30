package cl.quimicaandina.asistencia.dao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import cl.quimicaandina.asistencia.modelo.Empleado;
import cl.quimicaandina.asistencia.servicio.ExcepcionNegocio;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.List;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Pruebas de integracion de {@link EmpleadoDaoJdbc} contra H2 en modo MySQL.
 *
 * <p>Cubren la deuda #13: {@code modificar} debe persistir la columna
 * {@code activo}, tanto para desactivar como para reactivar, sin borrar la
 * fila del empleado. Se ejecutan con el perfil {@code integration}.</p>
 */
@Tag("integration")
@DisplayName("EmpleadoDaoJdbc contra H2: activo y modificación")
class EmpleadoDaoJdbcTest {

    private static JdbcDataSource fuente;
    private final EmpleadoDaoJdbc dao = new EmpleadoDaoJdbc();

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
            sentencia.execute("INSERT INTO area (id_area, nombre_area) VALUES (1, 'Ventas')");
            sentencia.execute("INSERT INTO turno (id_turno, nombre_turno, hora_entrada, hora_salida) VALUES "
                    + "(1, 'Mañana estándar', '08:30:00', '17:30:00'), "
                    + "(2, 'Tarde', '12:00:00', '20:00:00')");
            sentencia.execute("INSERT INTO empleado (id_empleado, run, nombres, apellidos, correo, clave, "
                    + "telefono, cargo, fecha_contratacion, id_turno, id_area, rol, activo) VALUES "
                    + "(1, '90.000.001-4', 'Ana', 'Pérez', 'ana@empresa.cl', 'hash-demo', "
                    + "'+56 9 1111 1111', 'Vendedora', '2024-01-15', 1, 1, 'EMPLEADO', 1)");
        }
    }

    @Test
    @DisplayName("modificar persiste activo=false y conserva la fila del empleado")
    void modificar_persiste_la_desactivacion() {
        Empleado empleado = dao.buscarPorCorreo("ana@empresa.cl");
        assertThat(empleado).isNotNull();
        assertThat(empleado.isActivo()).isTrue();

        empleado.setActivo(false);
        dao.modificar(empleado);

        Empleado actualizado = dao.buscarPorCorreo("ana@empresa.cl");
        assertThat(actualizado).isNotNull();
        assertThat(actualizado.isActivo()).isFalse();
        assertThat(actualizado.getRun()).isEqualTo("90.000.001-4");
    }

    @Test
    @DisplayName("modificar persiste activo=true y reactiva al empleado")
    void modificar_persiste_la_reactivacion() {
        dao.cambiarActivo(1, false);
        Empleado empleado = dao.buscarPorCorreo("ana@empresa.cl");
        assertThat(empleado.isActivo()).isFalse();

        empleado.setActivo(true);
        dao.modificar(empleado);

        assertThat(dao.buscarPorCorreo("ana@empresa.cl").isActivo()).isTrue();
    }

    @Test
    @DisplayName("cambiarActivo persiste ambos estados del borrado lógico")
    void cambiar_activo_persiste_ambos_estados() {
        dao.cambiarActivo(1, false);
        assertThat(dao.buscarPorCorreo("ana@empresa.cl").isActivo()).isFalse();

        dao.cambiarActivo(1, true);
        assertThat(dao.buscarPorCorreo("ana@empresa.cl").isActivo()).isTrue();
    }

    @Test
    @DisplayName("modificar actualiza los datos editables además de activo")
    void modificar_actualiza_los_datos_editables() {
        Empleado empleado = dao.buscarPorCorreo("ana@empresa.cl");
        empleado.setNombres("Ana María");
        empleado.setApellidos("Pérez Soto");
        empleado.setTelefono("+56 9 5555 1234");
        empleado.setCargo("Supervisora");
        empleado.setFechaContratacion(LocalDate.of(2023, 5, 1));
        empleado.setIdTurno(2);
        empleado.setIdArea(1);
        empleado.setRol("ADMINISTRADOR");
        empleado.setActivo(false);

        dao.modificar(empleado);

        Empleado actualizado = dao.buscarPorCorreo("ana@empresa.cl");
        assertThat(actualizado.getNombres()).isEqualTo("Ana María");
        assertThat(actualizado.getApellidos()).isEqualTo("Pérez Soto");
        assertThat(actualizado.getTelefono()).isEqualTo("+56 9 5555 1234");
        assertThat(actualizado.getCargo()).isEqualTo("Supervisora");
        assertThat(actualizado.getFechaContratacion()).isEqualTo(LocalDate.of(2023, 5, 1));
        assertThat(actualizado.getIdTurno()).isEqualTo(2);
        assertThat(actualizado.getIdArea()).isEqualTo(1);
        assertThat(actualizado.getRol()).isEqualTo("ADMINISTRADOR");
        assertThat(actualizado.isActivo()).isFalse();
    }

    @Test
    @DisplayName("listarTodos incluye el área y el turno resueltos por JOIN")
    void listar_todos_incluye_area_y_turno() {
        List<Empleado> empleados = dao.listarTodos();

        assertThat(empleados).hasSize(1);
        assertThat(empleados.get(0).getNombreArea()).isEqualTo("Ventas");
        assertThat(empleados.get(0).getNombreTurno()).isEqualTo("Mañana estándar");
    }

    @Test
    @DisplayName("crear con RUN duplicado se traduce a un error de negocio")
    void crear_con_run_duplicado_falla_como_error_de_negocio() {
        Empleado duplicado = new Empleado();
        duplicado.setRun("90.000.001-4");
        duplicado.setNombres("Otra");
        duplicado.setApellidos("Persona");
        duplicado.setCorreo("otra@empresa.cl");
        duplicado.setClave("hash-demo");
        duplicado.setIdArea(1);
        duplicado.setIdTurno(1);
        duplicado.setRol("EMPLEADO");
        duplicado.setActivo(true);

        assertThatThrownBy(() -> dao.crear(duplicado))
                .isInstanceOf(ExcepcionNegocio.class)
                .hasMessageContaining("El correo o RUN ya está registrado")
                .hasCauseInstanceOf(SQLException.class);
    }

    @Test
    @DisplayName("modificar con correo duplicado se traduce a un error de negocio")
    void modificar_con_correo_duplicado_falla_como_error_de_negocio() throws SQLException {
        try (Connection conexion = fuente.getConnection();
             Statement sentencia = conexion.createStatement()) {
            sentencia.execute("INSERT INTO empleado (id_empleado, run, nombres, apellidos, correo) "
                    + "VALUES (2, '90.000.002-2', 'Luis', 'Soto', 'luis@empresa.cl')");
        }
        Empleado empleado = dao.buscarPorCorreo("ana@empresa.cl");
        empleado.setCorreo("luis@empresa.cl");

        assertThatThrownBy(() -> dao.modificar(empleado))
                .isInstanceOf(ExcepcionNegocio.class)
                .hasMessageContaining("El correo o RUN ya está registrado")
                .hasCauseInstanceOf(SQLException.class);
    }
}
