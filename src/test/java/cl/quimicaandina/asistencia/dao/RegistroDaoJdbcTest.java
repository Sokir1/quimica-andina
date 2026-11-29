package cl.quimicaandina.asistencia.dao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import cl.quimicaandina.asistencia.modelo.RegistroAsistencia;
import cl.quimicaandina.asistencia.servicio.ExcepcionNegocio;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Pruebas de integracion de {@link RegistroDaoJdbc} contra H2 en modo MySQL.
 *
 * <p>Se ejecutan con el perfil {@code integration} porque quedan excluidas del
 * ciclo corto: {@code .\mvnw.cmd test -Pintegration}. No necesitan MariaDB ni
 * Docker. {@link Conexion} se configura con propiedades del sistema que se
 * fijan antes de que la clase se cargue, de modo que el DAO real abre
 * conexiones contra la misma base H2 en memoria.</p>
 */
@Tag("integration")
@DisplayName("RegistroDaoJdbc contra H2 en modo MySQL")
class RegistroDaoJdbcTest {

    private static final LocalDate LUNES = LocalDate.of(2026, 10, 5);
    private static final LocalDate MARTES = LocalDate.of(2026, 10, 6);

    private static final String URL_H2 = "jdbc:h2:mem:asistencia_" + UUID.randomUUID()
            + ";MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1";

    static {
        // Se fijan antes de que Conexion se inicialice (sus constantes se leen
        // al cargar la clase). H2 acepta usuario "sa" con clave vacia.
        System.setProperty("db.url", URL_H2);
        System.setProperty("db.user", "sa");
        System.setProperty("db.password", "");
    }

    private static JdbcDataSource fuente;
    private final RegistroDaoJdbc dao = new RegistroDaoJdbc();

    @BeforeAll
    static void crearEsquemaEnMemoria() throws IOException, SQLException {
        fuente = new JdbcDataSource();
        fuente.setURL(URL_H2);
        fuente.setUser("sa");
        fuente.setPassword("");
        try (Connection conexion = fuente.getConnection()) {
            ejecutarScript(conexion, "schema-h2.sql");
        }
    }

    @BeforeEach
    void limpiarDatos() throws SQLException {
        try (Connection conexion = fuente.getConnection();
             Statement sentencia = conexion.createStatement()) {
            sentencia.execute("DELETE FROM registro_asistencia");
            sentencia.execute("DELETE FROM empleado");
            sentencia.execute("INSERT INTO empleado (id_empleado, run, nombres, apellidos) VALUES "
                    + "(1, 'DEMO-001', 'Ana', 'Perez'), (2, 'DEMO-002', 'Luis', 'Soto')");
        }
    }

    @Test
    @DisplayName("La conexion del DAO apunta a la base H2 de prueba")
    void conexion_apunta_a_la_base_h2() {
        assertThat(Conexion.URL).isEqualTo(URL_H2);
        assertThat(Conexion.USUARIO).isEqualTo("sa");
    }

    @Test
    @DisplayName("Insertar entrada y buscar por empleado y fecha conserva tipos y nulos")
    void insertar_entrada_y_buscar_devuelve_tipos_y_nulos_correctos() {
        dao.insertarEntrada(1, LUNES, LocalTime.of(9, 15, 30), "PUNTUAL");

        RegistroAsistencia registro = dao.buscarPorEmpleadoYFecha(1, LUNES);

        assertThat(registro).isNotNull();
        assertThat(registro.getIdRegistro()).isPositive();
        assertThat(registro.getIdEmpleado()).isEqualTo(1);
        assertThat(registro.getFecha()).isEqualTo(LUNES);
        assertThat(registro.getHoraEntrada()).isEqualTo(LocalTime.of(9, 15, 30));
        assertThat(registro.getEstadoEntrada()).isEqualTo("PUNTUAL");
        assertThat(registro.getHoraSalida()).isNull();
        assertThat(registro.getEstadoSalida()).isNull();
    }

    @Test
    @DisplayName("Registrar la salida completa el registro sin alterar la entrada")
    void registrar_salida_completa_el_registro_sin_alterar_la_entrada() {
        dao.insertarEntrada(1, LUNES, LocalTime.of(8, 55, 0), "PUNTUAL");

        dao.registrarSalida(1, LUNES, LocalTime.of(17, 45, 0), "NORMAL");

        RegistroAsistencia registro = dao.buscarPorEmpleadoYFecha(1, LUNES);
        assertThat(registro.getHoraEntrada()).isEqualTo(LocalTime.of(8, 55, 0));
        assertThat(registro.getHoraSalida()).isEqualTo(LocalTime.of(17, 45, 0));
        assertThat(registro.getEstadoSalida()).isEqualTo("NORMAL");
        assertThat(registro.getEstadoEntrada()).isEqualTo("PUNTUAL");
    }

    @Test
    @DisplayName("Buscar con otro empleado u otra fecha devuelve null")
    void buscar_con_otro_empleado_u_otra_fecha_devuelve_null() {
        dao.insertarEntrada(1, LUNES, LocalTime.of(9, 0, 0), "PUNTUAL");

        assertThat(dao.buscarPorEmpleadoYFecha(2, LUNES)).isNull();
        assertThat(dao.buscarPorEmpleadoYFecha(1, MARTES)).isNull();
    }

    @Test
    @DisplayName("El DAO rechaza una salida anterior a la entrada y no modifica el registro")
    void registrar_salida_anterior_a_la_entrada_es_rechazada() {
        dao.insertarEntrada(1, LUNES, LocalTime.of(9, 0, 0), "PUNTUAL");

        assertThatThrownBy(() -> dao.registrarSalida(1, LUNES, LocalTime.of(8, 59, 59), "ANTICIPADA"))
                .isInstanceOf(ExcepcionNegocio.class)
                .hasMessageContaining("no se registró");

        assertThat(dao.buscarPorEmpleadoYFecha(1, LUNES).getHoraSalida()).isNull();
    }

    @Test
    @DisplayName("El DAO rechaza una segunda salida y conserva la primera")
    void registrar_salida_duplicada_es_rechazada() {
        dao.insertarEntrada(1, LUNES, LocalTime.of(8, 30, 0), "PUNTUAL");
        dao.registrarSalida(1, LUNES, LocalTime.of(17, 30, 0), "NORMAL");

        assertThatThrownBy(() -> dao.registrarSalida(1, LUNES, LocalTime.of(18, 0, 0), "NORMAL"))
                .isInstanceOf(ExcepcionNegocio.class)
                .hasMessageContaining("no se registró");

        assertThat(dao.buscarPorEmpleadoYFecha(1, LUNES).getHoraSalida())
                .isEqualTo(LocalTime.of(17, 30, 0));
    }

    @Test
    @DisplayName("Dos entradas el mismo dia violan la restriccion UNIQUE de la base")
    void insertar_dos_entradas_el_mismo_dia_falla() {
        dao.insertarEntrada(1, LUNES, LocalTime.of(9, 0, 0), "PUNTUAL");

        assertThatThrownBy(() -> dao.insertarEntrada(1, LUNES, LocalTime.of(9, 5, 0), "PUNTUAL"))
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("Error al registrar la entrada");
    }

    @Test
    @DisplayName("consultaTabla devuelve los nombres de columna y las filas")
    void consulta_tabla_devuelve_columnas_y_filas() {
        dao.insertarEntrada(2, LUNES, LocalTime.of(9, 5, 0), "PUNTUAL");

        ResultadoTabla resultado = dao.consultaTabla(
                "SELECT id_empleado, fecha, hora_entrada, estado_entrada, hora_salida "
                        + "FROM registro_asistencia");

        assertThat(resultado.getColumnas()).hasSize(5);
        assertThat(resultado.getFilas()).hasSize(1);
        Object[] fila = resultado.getFilas().get(0);
        assertThat(fila[0]).isEqualTo(2);
        assertThat(fila[1]).isEqualTo(java.sql.Date.valueOf(LUNES));
        assertThat(fila[2]).isInstanceOf(java.sql.Time.class);
        assertThat((java.sql.Time) fila[2]).isEqualTo(java.sql.Time.valueOf(LocalTime.of(9, 5, 0)));
        assertThat(fila[3]).isEqualTo("PUNTUAL");
        assertThat(fila[4]).isNull();
    }

    @Test
    @DisplayName("consultaTabla con parametros enlaza las fechas con PreparedStatement")
    void consulta_tabla_con_parametros_enlaza_las_fechas() {
        dao.insertarEntrada(2, LUNES, LocalTime.of(9, 5, 0), "PUNTUAL");

        ResultadoTabla resultado = dao.consultaTabla(
                "SELECT id_empleado FROM registro_asistencia "
                        + "WHERE fecha = ? AND estado_entrada = ?",
                List.of(LUNES, "PUNTUAL"));

        assertThat(resultado.getFilas()).hasSize(1);
        assertThat(resultado.getFilas().get(0)[0]).isEqualTo(2);
    }

    @Test
    @DisplayName("eliminarPorEmpleadoYFecha borra el registro y devuelve filas afectadas")
    void eliminar_por_empleado_y_fecha_borra_el_registro() {
        dao.insertarEntrada(1, LUNES, LocalTime.of(9, 0, 0), "PUNTUAL");

        assertThat(dao.eliminarPorEmpleadoYFecha(1, LUNES)).isEqualTo(1);
        assertThat(dao.buscarPorEmpleadoYFecha(1, LUNES)).isNull();
        assertThat(dao.eliminarPorEmpleadoYFecha(1, LUNES)).isZero();
    }

    /** Ejecuta un script SQL del classpath ignorando lineas de comentario. */
    private static void ejecutarScript(Connection conexion, String recurso)
            throws IOException, SQLException {
        String script;
        try (InputStream entrada = RegistroDaoJdbcTest.class.getResourceAsStream("/" + recurso)) {
            assertThat(entrada)
                    .as("el recurso %s debe existir en src/test/resources", recurso)
                    .isNotNull();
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
