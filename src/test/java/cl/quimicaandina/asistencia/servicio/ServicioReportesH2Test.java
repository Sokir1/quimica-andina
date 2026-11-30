package cl.quimicaandina.asistencia.servicio;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import cl.quimicaandina.asistencia.dao.RegistroDao;
import cl.quimicaandina.asistencia.modelo.RegistroAsistencia;
import cl.quimicaandina.asistencia.modelo.ResultadoTabla;
import cl.quimicaandina.asistencia.servicio.ServicioReportes.Atraso;
import cl.quimicaandina.asistencia.servicio.ServicioReportes.Inasistencia;
import cl.quimicaandina.asistencia.servicio.ServicioReportes.RegistroDia;
import cl.quimicaandina.asistencia.servicio.ServicioReportes.ResumenEmpleado;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Pruebas de integración de {@link ServicioReportes} contra H2.
 *
 * <p>Se ejecutan en el ciclo normal (no requieren Docker ni MariaDB) porque el
 * DAO se reemplaza por un ejecutor H2 aislado. La base de la clase usa H2 en su
 * modo regular, sin {@code MODE=MariaDB}, y una prueba adicional repite el
 * calendario de inasistencias con {@code MODE=MariaDB} para blindar la
 * portabilidad. El caso central es el {@code LEFT JOIN} del resumen: un
 * empleado activo sin ningún registro no debe contarse como “salida sin
 * marcar”. También se cubren los filtros opcionales de fecha y el calendario
 * de inasistencias (días hábiles, feriados y fecha de contratación).</p>
 */
@DisplayName("ServicioReportes contra H2: LEFT JOIN y filtros de fecha")
class ServicioReportesH2Test {

    private static final LocalDate LUNES = LocalDate.of(2026, 10, 5);
    private static final LocalDate MARTES = LocalDate.of(2026, 10, 6);
    private static final LocalDate SABADO = LocalDate.of(2026, 10, 3);
    private static final LocalDate FUERA_DE_RANGO = LocalDate.of(2026, 9, 1);

    private static JdbcDataSource fuente;
    private ServicioReportes servicio;

    @BeforeAll
    static void crearEsquemaEnMemoria() throws IOException, SQLException {
        fuente = crearFuente("");
    }

    @BeforeEach
    void sembrarDatos() throws SQLException {
        sembrar(fuente);
        servicio = new ServicioReportes(new RegistroDaoH2(fuente));
    }

    /**
     * Crea una base H2 aislada y aplica el esquema. El sufijo permite repetir
     * la prueba con {@code ;MODE=MariaDB} además del modo regular.
     */
    private static JdbcDataSource crearFuente(String sufijoModo)
            throws IOException, SQLException {
        JdbcDataSource fuenteNueva = new JdbcDataSource();
        fuenteNueva.setURL("jdbc:h2:mem:reportes_" + UUID.randomUUID() + sufijoModo
                + ";DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1");
        fuenteNueva.setUser("sa");
        fuenteNueva.setPassword("");
        try (Connection conexion = fuenteNueva.getConnection()) {
            ejecutarScript(conexion, "schema-h2.sql");
        }
        return fuenteNueva;
    }

    private static void sembrar(JdbcDataSource fuenteDatos) throws SQLException {
        try (Connection conexion = fuenteDatos.getConnection();
             Statement sentencia = conexion.createStatement()) {
            sentencia.execute("DELETE FROM registro_asistencia");
            sentencia.execute("DELETE FROM empleado");
            sentencia.execute("DELETE FROM turno");
            sentencia.execute("DELETE FROM area");
            sentencia.execute("DELETE FROM feriado");

            sentencia.execute("INSERT INTO area (id_area, nombre_area) VALUES "
                    + "(1, 'Ventas'), (2, 'Bodega')");
            sentencia.execute("INSERT INTO turno (id_turno, nombre_turno, hora_entrada, "
                    + "hora_salida) VALUES (1, 'Manana estandar', '08:30:00', '17:30:00')");
            sentencia.execute("INSERT INTO empleado (id_empleado, run, nombres, apellidos, "
                    + "id_area, id_turno, activo, fecha_contratacion) VALUES "
                    + "(1, 'DEMO-001', 'Ana', 'Perez', 1, 1, 1, DATE '2025-01-01'), "
                    + "(2, 'DEMO-002', 'Luis', 'Soto', 1, 1, 1, DATE '2025-01-01'), "
                    + "(3, 'DEMO-003', 'Carla', 'Diaz', 1, 1, 1, DATE '2025-01-01'), "
                    + "(4, 'DEMO-004', 'Diego', 'Rojas', 1, 1, 1, DATE '2025-01-01'), "
                    + "(5, 'DEMO-005', 'Elena', 'Fuentes', 1, 1, 0, DATE '2025-01-01'), "
                    + "(6, 'DEMO-006', 'Franco', 'Silva', 1, 1, 1, DATE '2025-01-01')");

            sentencia.execute("INSERT INTO registro_asistencia (id_empleado, fecha, "
                    + "hora_entrada, hora_salida, estado_entrada, estado_salida) VALUES "
                    + "(2, DATE '2026-10-05', TIME '08:30:00', TIME '17:30:00', 'PUNTUAL', 'NORMAL'), "
                    + "(3, DATE '2026-10-05', TIME '09:40:00', NULL, 'ATRASADA', NULL), "
                    + "(4, DATE '2026-10-06', TIME '09:50:00', TIME '16:00:00', 'ATRASADA', 'ANTICIPADA'), "
                    + "(5, DATE '2026-10-05', TIME '09:00:00', TIME '17:00:00', 'PUNTUAL', 'NORMAL'), "
                    + "(6, DATE '2026-09-01', TIME '09:45:00', NULL, 'ATRASADA', NULL)");
        }
    }

    @Test
    @DisplayName("Resumen: el empleado sin registros no se cuenta como salida sin marcar")
    void resumen_no_cuenta_como_olvido_a_quien_nunca_registro() {
        List<ResumenEmpleado> filas = servicio.resumen(LUNES, MARTES).filas();

        ResumenEmpleado ana = buscar(filas, "DEMO-001");
        assertThat(ana.diasRegistrados()).isZero();
        assertThat(ana.salidasSinMarcar()).isZero();
        assertThat(ana.porcentajeAsistencia()).isZero();

        ResumenEmpleado carla = buscar(filas, "DEMO-003");
        assertThat(carla.salidasSinMarcar()).isEqualTo(1);
        assertThat(carla.diasRegistrados()).isEqualTo(1);
        assertThat(carla.entradasAtrasadas()).isEqualTo(1);
        assertThat(carla.minutosAtrasoAcumulados()).isEqualTo(70);

        ResumenEmpleado luis = buscar(filas, "DEMO-002");
        assertThat(luis.salidasSinMarcar()).isZero();

        ResumenEmpleado diego = buscar(filas, "DEMO-004");
        assertThat(diego.salidasSinMarcar()).isZero();
        assertThat(diego.salidasAnticipadas()).isEqualTo(1);
        assertThat(diego.minutosAtrasoAcumulados()).isEqualTo(80);

        ResumenEmpleado franco = buscar(filas, "DEMO-006");
        assertThat(franco.diasRegistrados()).isZero();
        assertThat(franco.salidasSinMarcar()).isZero();
        assertThat(franco.minutosAtrasoAcumulados()).isZero();

        assertThat(filas).extracting(ResumenEmpleado::run).doesNotContain("DEMO-005");
    }

    @Test
    @DisplayName("Resumen: sin rango, el registro fuera del período sí cuenta")
    void resumen_sin_rango_incluye_toda_la_historia() {
        List<ResumenEmpleado> filas = servicio.resumen(null, null).filas();

        ResumenEmpleado franco = buscar(filas, "DEMO-006");
        assertThat(franco.diasRegistrados()).isEqualTo(1);
        assertThat(franco.salidasSinMarcar()).isEqualTo(1);
        assertThat(franco.minutosAtrasoAcumulados()).isEqualTo(75);
    }

    @Test
    @DisplayName("Resumen: sin días con registros el porcentaje es nulo y no hay olvidos inventados")
    void resumen_sin_dias_con_registros_deja_porcentaje_nulo() {
        List<ResumenEmpleado> filas = servicio.resumen(
                LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 2)).filas();

        assertThat(filas).hasSize(5);
        assertThat(filas).allSatisfy(fila -> {
            assertThat(fila.diasRegistrados()).isZero();
            assertThat(fila.salidasSinMarcar()).isZero();
            assertThat(fila.porcentajeAsistencia()).isNull();
        });
    }

    @Test
    @DisplayName("Atrasos: el rango excluye las fechas fuera del período")
    void atrasos_filtran_por_rango() {
        assertThat(servicio.atrasos(LUNES, LUNES).filas())
                .extracting(Atraso::run)
                .containsExactly("DEMO-003");

        assertThat(servicio.atrasos(null, null).filas())
                .extracting(Atraso::run)
                .containsExactlyInAnyOrder("DEMO-003", "DEMO-004", "DEMO-006");
    }

    @Test
    @DisplayName("Salidas anticipadas: solo aparecen las que tienen estado ANTICIPADA")
    void salidas_anticipadas_solo_incluyen_anticipadas() {
        assertThat(servicio.salidasAnticipadas(null, null).filas())
                .extracting(ServicioReportes.SalidaAnticipada::run)
                .containsExactly("DEMO-004");
    }

    @Test
    @DisplayName("Inasistencias: respeta el rango, excluye inactivos y no inventa fechas")
    void inasistencias_respeta_rango_y_activos() {
        List<Inasistencia> rango = servicio.inasistencias(LUNES, MARTES).filas();

        assertThat(rango).hasSize(7);
        assertThat(rango).extracting(Inasistencia::run).doesNotContain("DEMO-005");

        List<Inasistencia> soloLunes = servicio.inasistencias(LUNES, LUNES).filas();
        assertThat(soloLunes)
                .extracting(Inasistencia::run)
                .containsExactlyInAnyOrder("DEMO-001", "DEMO-004", "DEMO-006");
    }

    @Test
    @DisplayName("Inasistencias: contratado a mitad del rango no falta antes de su contratación")
    void inasistencias_no_cuentan_antes_de_la_contratacion() throws SQLException {
        try (Connection conexion = fuente.getConnection();
             Statement sentencia = conexion.createStatement()) {
            sentencia.execute("INSERT INTO empleado (id_empleado, run, nombres, apellidos, "
                    + "fecha_contratacion, id_area, id_turno, activo) VALUES "
                    + "(7, 'DEMO-007', 'Gabriela', 'Nunez', DATE '2026-10-06', 1, 1, 1)");
        }

        List<Inasistencia> filas = servicio.inasistencias(LUNES, MARTES).filas();

        assertThat(filas)
                .filteredOn(fila -> "DEMO-007".equals(fila.run()))
                .extracting(Inasistencia::fechaFaltante)
                .containsExactly(MARTES);
    }

    @Test
    @DisplayName("Inasistencias: una marca excepcional de sábado no genera faltas de fin de semana")
    void inasistencias_ignoran_una_marca_excepcional_de_sabado() throws SQLException {
        try (Connection conexion = fuente.getConnection();
             Statement sentencia = conexion.createStatement()) {
            sentencia.execute("INSERT INTO registro_asistencia (id_empleado, fecha, "
                    + "hora_entrada, hora_salida, estado_entrada, estado_salida) VALUES "
                    + "(2, DATE '2026-10-03', TIME '09:00:00', TIME '13:00:00', "
                    + "'PUNTUAL', 'NORMAL')");
        }

        assertThat(servicio.registros(SABADO, SABADO).filas())
                .extracting(RegistroDia::run)
                .containsExactly("DEMO-002");

        List<Inasistencia> filas = servicio.inasistencias(SABADO, LUNES).filas();

        assertThat(filas).extracting(Inasistencia::fechaFaltante).containsOnly(LUNES);
        assertThat(filas)
                .extracting(Inasistencia::run)
                .containsExactlyInAnyOrder("DEMO-001", "DEMO-004", "DEMO-006");
    }

    @Test
    @DisplayName("Inasistencias: un feriado registrado no cuenta como falta")
    void inasistencias_no_cuentan_feriados() throws SQLException {
        try (Connection conexion = fuente.getConnection();
             Statement sentencia = conexion.createStatement()) {
            sentencia.execute("INSERT INTO feriado (fecha, descripcion) VALUES "
                    + "(DATE '2026-10-06', 'Feriado de prueba')");
        }

        List<Inasistencia> filas = servicio.inasistencias(LUNES, MARTES).filas();

        assertThat(filas).extracting(Inasistencia::fechaFaltante).containsOnly(LUNES);
        assertThat(filas)
                .extracting(Inasistencia::run)
                .containsExactlyInAnyOrder("DEMO-001", "DEMO-004", "DEMO-006");
    }

    @Test
    @DisplayName("Inasistencias: mismo calendario con H2 regular y con MODE=MariaDB")
    void inasistencias_son_iguales_con_y_sin_modo_mariadb() throws IOException, SQLException {
        for (String sufijo : List.of("", ";MODE=MariaDB")) {
            JdbcDataSource fuenteModo = crearFuente(sufijo);
            sembrar(fuenteModo);
            try (Connection conexion = fuenteModo.getConnection();
                 Statement sentencia = conexion.createStatement()) {
                sentencia.execute("INSERT INTO registro_asistencia (id_empleado, fecha, "
                        + "hora_entrada, hora_salida, estado_entrada, estado_salida) VALUES "
                        + "(2, DATE '2026-10-03', TIME '09:00:00', TIME '13:00:00', "
                        + "'PUNTUAL', 'NORMAL')");
                sentencia.execute("INSERT INTO feriado (fecha, descripcion) VALUES "
                        + "(DATE '2026-10-06', 'Feriado de prueba')");
            }

            String modo = sufijo.isEmpty() ? "regular" : "MODE=MariaDB";
            List<Inasistencia> filas = new ServicioReportes(new RegistroDaoH2(fuenteModo))
                    .inasistencias(SABADO, MARTES).filas();

            assertThat(filas)
                    .as("calendario con H2 %s", modo)
                    .extracting(Inasistencia::run)
                    .containsExactlyInAnyOrder("DEMO-001", "DEMO-004", "DEMO-006");
            assertThat(filas)
                    .as("sin faltas de fin de semana ni feriados con H2 %s", modo)
                    .extracting(Inasistencia::fechaFaltante)
                    .containsOnly(LUNES);
        }
    }

    @Test
    @DisplayName("Registros: el rango devuelve solo las marcaciones del período")
    void registros_filtran_por_rango() {
        List<RegistroDia> filas = servicio.registros(LUNES, LUNES).filas();

        assertThat(filas).hasSize(3);
        assertThat(filas).extracting(RegistroDia::run)
                .containsExactly("DEMO-003", "DEMO-005", "DEMO-002");
        assertThat(filas).extracting(RegistroDia::fecha).containsOnly(LUNES);
    }

    @Test
    @DisplayName("Reportes: una ventana de más de 366 días se rechaza con mensaje de negocio")
    void reportes_rechazan_ventanas_mayores_a_366_dias() {
        LocalDate desde = LUNES.minusDays(400);

        assertThatThrownBy(() -> servicio.atrasos(desde, MARTES))
                .isInstanceOf(ExcepcionNegocio.class)
                .hasMessage(ServicioReportes.MENSAJE_PERIODO_EXCEDIDO);
        assertThatThrownBy(() -> servicio.salidasAnticipadas(desde, MARTES))
                .isInstanceOf(ExcepcionNegocio.class)
                .hasMessage(ServicioReportes.MENSAJE_PERIODO_EXCEDIDO);
        assertThatThrownBy(() -> servicio.inasistencias(desde, MARTES))
                .isInstanceOf(ExcepcionNegocio.class)
                .hasMessage(ServicioReportes.MENSAJE_PERIODO_EXCEDIDO);
        assertThatThrownBy(() -> servicio.resumen(desde, MARTES))
                .isInstanceOf(ExcepcionNegocio.class)
                .hasMessage(ServicioReportes.MENSAJE_PERIODO_EXCEDIDO);
    }

    @Test
    @DisplayName("Reportes: un solo extremo se acota a 366 días")
    void reportes_acotan_un_extremo_abierto() throws SQLException {
        assertThatThrownBy(() -> servicio.atrasos(LocalDate.now().minusDays(400), null))
                .isInstanceOf(ExcepcionNegocio.class)
                .hasMessage(ServicioReportes.MENSAJE_PERIODO_EXCEDIDO);

        try (Connection conexion = fuente.getConnection();
             Statement sentencia = conexion.createStatement()) {
            sentencia.execute("INSERT INTO registro_asistencia (id_empleado, fecha, "
                    + "hora_entrada, hora_salida, estado_entrada, estado_salida) VALUES "
                    + "(1, DATE '2025-01-01', TIME '09:40:00', NULL, 'ATRASADA', NULL)");
        }

        assertThat(servicio.atrasos(null, LUNES).filas())
                .as("el hasta suelto consulta solo los 366 días anteriores")
                .extracting(Atraso::run)
                .doesNotContain("DEMO-001")
                .containsExactlyInAnyOrder("DEMO-003", "DEMO-006");
        assertThat(servicio.inasistencias(LUNES, MARTES).filas())
                .extracting(Inasistencia::fechaFaltante)
                .allSatisfy(fecha -> assertThat(fecha).isBetween(LUNES, MARTES));
    }

    @Test
    @DisplayName("Registros: un rango de dos años sigue funcionando sin tope")
    void registros_permiten_rangos_largos() {
        assertThat(servicio.registros(LUNES.minusYears(2), MARTES).filas())
                .hasSize(5);
    }

    private static ResumenEmpleado buscar(List<ResumenEmpleado> filas, String run) {
        return filas.stream()
                .filter(fila -> run.equals(fila.run()))
                .findFirst()
                .orElseThrow(() -> new AssertionError("No se encontró el RUN " + run));
    }

    /** Ejecuta un script SQL del classpath ignorando líneas de comentario. */
    private static void ejecutarScript(Connection conexion, String recurso)
            throws IOException, SQLException {
        String script;
        try (InputStream entrada = ServicioReportesH2Test.class.getResourceAsStream(
                "/" + recurso)) {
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

    /**
     * Ejecutor JDBC mínimo que permite probar las consultas de reportes sin
     * configurar {@code Conexion} de forma global.
     */
    private static final class RegistroDaoH2 implements RegistroDao {

        private final JdbcDataSource fuente;

        RegistroDaoH2(JdbcDataSource fuente) {
            this.fuente = fuente;
        }

        @Override
        public RegistroAsistencia buscarPorEmpleadoYFecha(int idEmpleado, LocalDate fecha) {
            throw new UnsupportedOperationException("No usado por los reportes");
        }

        @Override
        public void insertarEntrada(int idEmpleado, LocalDate fecha, LocalTime horaEntrada,
                String estadoEntrada) {
            throw new UnsupportedOperationException("No usado por los reportes");
        }

        @Override
        public void registrarSalida(int idEmpleado, LocalDate fecha, LocalTime horaSalida,
                String estadoSalida) {
            throw new UnsupportedOperationException("No usado por los reportes");
        }

        @Override
        public ResultadoTabla consultaTabla(String sql) {
            return consultaTabla(sql, List.of());
        }

        @Override
        public ResultadoTabla consultaTabla(String sql, List<Object> parametros) {
            try (Connection conexion = fuente.getConnection();
                 PreparedStatement sentencia = conexion.prepareStatement(sql)) {
                for (int i = 0; i < parametros.size(); i++) {
                    Object valor = parametros.get(i);
                    if (valor instanceof LocalDate fecha) {
                        sentencia.setDate(i + 1, java.sql.Date.valueOf(fecha));
                    } else {
                        sentencia.setObject(i + 1, valor);
                    }
                }
                try (ResultSet rs = sentencia.executeQuery()) {
                    int cantidad = rs.getMetaData().getColumnCount();
                    String[] columnas = new String[cantidad];
                    for (int i = 0; i < cantidad; i++) {
                        columnas[i] = rs.getMetaData().getColumnLabel(i + 1);
                    }
                    List<Object[]> filas = new ArrayList<>();
                    while (rs.next()) {
                        Object[] fila = new Object[cantidad];
                        for (int i = 0; i < cantidad; i++) {
                            fila[i] = rs.getObject(i + 1);
                        }
                        filas.add(fila);
                    }
                    return new ResultadoTabla(columnas, filas);
                }
            } catch (SQLException e) {
                throw new RuntimeException("Error en la prueba H2: " + e.getMessage(), e);
            }
        }

        @Override
        public int eliminarPorEmpleadoYFecha(int idEmpleado, LocalDate fecha) {
            throw new UnsupportedOperationException("No usado por los reportes");
        }
    }
}
