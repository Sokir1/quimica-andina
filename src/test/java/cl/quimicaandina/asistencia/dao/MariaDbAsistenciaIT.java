package cl.quimicaandina.asistencia.dao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import cl.quimicaandina.asistencia.modelo.Area;
import cl.quimicaandina.asistencia.modelo.Empleado;
import cl.quimicaandina.asistencia.modelo.RegistroAsistencia;
import cl.quimicaandina.asistencia.modelo.ResultadoTabla;
import cl.quimicaandina.asistencia.modelo.Turno;
import cl.quimicaandina.asistencia.servicio.ExcepcionNegocio;
import cl.quimicaandina.asistencia.servicio.ServicioAsistencia;
import cl.quimicaandina.asistencia.servicio.ServicioUsuarios;
import cl.quimicaandina.asistencia.util.PasswordUtil;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.output.MigrateResult;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.MariaDBContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Pruebas de integración reales contra MariaDB 11.4 levantado por Testcontainers.
 *
 * <p>A diferencia de {@code RegistroDaoJdbcTest}, que usa H2 en modo MySQL,
 * esta clase aplica las migraciones Flyway V1..V6 sobre un servidor MariaDB
 * 11.4 auténtico y ejercita los DAO y servicios JDBC sin dobles: cada conexión
 * sale de {@link Conexion} y llega al contenedor. Así se validan las decisiones
 * específicas del motor (ENUM, CHECK, UNIQUE, vistas y TIME).</p>
 *
 * <p>Está etiquetada como {@code integration} y queda excluida del ciclo corto;
 * el perfil {@code integration} la ejecuta con Failsafe en una JVM aparte
 * ({@code ./mvnw verify -Pintegration}), para aislar el contenedor del pool
 * estático que comparten las pruebas H2. Si no hay Docker disponible,
 * Testcontainers omite la clase en lugar de fallar. Las propiedades {@code db.*}
 * se fijan antes de la primera conexión: {@link Conexion} las resuelve al crear
 * el pool, no al cargar la clase.</p>
 */
@Tag("integration")
@Testcontainers(disabledWithoutDocker = true)
@DisplayName("MariaDB 11.4 real: Flyway, DAO JDBC y servicios de asistencia")
class MariaDbAsistenciaIT {

    /** Regla del caso: fecha hábil fija para que las pruebas sean repetibles. */
    private static final LocalDate LUNES = LocalDate.of(2026, 10, 5);
    private static final LocalDate MARTES = LocalDate.of(2026, 10, 6);

    private static final String CORREO_ADMIN = "admin@example.com";
    private static final String CLAVE_DEMO = "demo12345";
    /** Hash SHA-256 histórico sembrado por V4 para todas las cuentas demo. */
    private static final String HASH_SHA256_DEMO =
            "51459c23ca91ebce271449dd8b5c26751c99039c2ae4c628067898ca0e104039";

    private static final String CORREO_NUEVO = "it.nuevo@example.com";
    private static final String RUN_NUEVO = "99.999.999-9";

    @Container
    private static final MariaDBContainer<?> MARIADB =
            new MariaDBContainer<>("mariadb:11.4")
                    .withDatabaseName("sistema_asistencia")
                    .withUsername("asistencia")
                    .withPassword("asistencia");

    private static AreaDaoJdbc areaDao;
    private static TurnoDaoJdbc turnoDao;
    private static EmpleadoDaoJdbc empleadoDao;
    private static RegistroDaoJdbc registroDao;
    private static ServicioUsuarios servicioUsuarios;
    private static ServicioAsistencia servicioAsistencia;
    private static int migracionesAplicadas;

    @BeforeAll
    static void migrarContenedorYConfigurarConexion() {
        // Se fijan antes de la primera conexión: el pool resuelve db.* al
        // crearse, no al cargar la clase, y apunta al contenedor recién
        // arrancado.
        System.setProperty("db.url", MARIADB.getJdbcUrl());
        System.setProperty("db.user", MARIADB.getUsername());
        System.setProperty("db.password", MARIADB.getPassword());
        Conexion.cerrar();

        MigrateResult resultado = flyway().migrate();
        migracionesAplicadas = resultado.migrationsExecuted;

        areaDao = new AreaDaoJdbc();
        turnoDao = new TurnoDaoJdbc();
        empleadoDao = new EmpleadoDaoJdbc();
        registroDao = new RegistroDaoJdbc();
        servicioUsuarios = new ServicioUsuarios();
        servicioAsistencia = new ServicioAsistencia(registroDao);
    }

    @BeforeEach
    void limpiarEstadoDeLasPruebas() throws SQLException {
        ejecutar("DELETE FROM registro_asistencia");
        ejecutar("DELETE FROM empleado WHERE correo = '" + CORREO_NUEVO + "'");
        // V4 siembra el hash SHA-256 histórico; cada prueba de login lo restaura
        // para comprobar la migración a PBKDF2 sobre MariaDB.
        ejecutar("UPDATE empleado SET clave = '" + HASH_SHA256_DEMO + "', activo = 1 "
                + "WHERE id_empleado = 1");
    }

    @AfterEach
    void borrarEmpleadoDePrueba() throws SQLException {
        ejecutar("DELETE FROM empleado WHERE correo = '" + CORREO_NUEVO + "'");
    }

    // ------------------------------------------------------------------
    // Migraciones y esquema
    // ------------------------------------------------------------------

    @Test
    @DisplayName("Flyway aplica V1..V6 sobre MariaDB 11.4 y siembra los datos demo")
    void flyway_aplica_v1_a_v6_y_siembra_los_datos_demo() throws SQLException {
        assertThat(MARIADB.isRunning()).isTrue();
        assertThat(Conexion.url()).isEqualTo(MARIADB.getJdbcUrl());
        assertThat(Conexion.usuario()).isEqualTo("asistencia");

        assertThat(migracionesAplicadas).isEqualTo(6);
        assertThat(versionesAplicadas()).containsExactly("1", "2", "3", "4", "5", "6");
        assertThat(contar("SELECT COUNT(*) FROM flyway_schema_history WHERE success = 1"))
                .isEqualTo(6);

        // Una segunda ejecución es idempotente y no duplica el historial.
        MigrateResult repetida = flyway().migrate();
        assertThat(repetida.migrationsExecuted).isZero();
        assertThat(versionesAplicadas()).hasSize(6);

        assertThat(contar("SELECT COUNT(*) FROM area")).isEqualTo(3);
        assertThat(contar("SELECT COUNT(*) FROM turno")).isEqualTo(4);
        assertThat(contar("SELECT COUNT(*) FROM empleado")).isEqualTo(25);
        assertThat(contar("SELECT COUNT(*) FROM feriado")).isEqualTo(16);
        assertThat(contar("SELECT COUNT(*) FROM auditoria_evento")).isZero();
        assertThat(contar("SELECT COUNT(*) FROM information_schema.views "
                + "WHERE table_schema = DATABASE()")).isEqualTo(3);
        assertThat(contar("SELECT COUNT(*) FROM information_schema.table_constraints "
                + "WHERE table_schema = DATABASE() AND constraint_type = 'FOREIGN KEY'"))
                .isEqualTo(3);
    }

    // ------------------------------------------------------------------
    // DAO de catálogos y empleados
    // ------------------------------------------------------------------

    @Test
    @DisplayName("AreaDao, TurnoDao y EmpleadoDao leen los datos demo reales")
    void losDaoLeenAreasTurnosYEmpleadosDemo() {
        List<Area> areas = areaDao.listarTodos();
        assertThat(areas).extracting(Area::getNombreArea)
                .containsExactly("Administración", "Bodega", "Ventas");

        List<Turno> turnos = turnoDao.listarTodos();
        assertThat(turnos).hasSize(4);
        Turno mananaEstandar = turnos.stream()
                .filter(turno -> turno.getIdTurno() == 2)
                .findFirst()
                .orElseThrow();
        assertThat(mananaEstandar.getNombreTurno()).isEqualTo("Mañana estándar");
        assertThat(mananaEstandar.getHoraEntrada()).isEqualTo(LocalTime.of(8, 30));
        assertThat(mananaEstandar.getHoraSalida()).isEqualTo(LocalTime.of(17, 30));

        List<Empleado> empleados = empleadoDao.listarTodos();
        assertThat(empleados).hasSize(25);
        assertThat(empleados).allSatisfy(empleado -> {
            assertThat(empleado.getNombreArea()).isNotBlank();
            assertThat(empleado.getNombreTurno()).isNotBlank();
            assertThat(empleado.getClave()).isNotBlank();
        });
        // El listado ordena por apellidos y luego nombres.
        assertThat(empleados.get(0).getApellidos()).isEqualTo("Araya");

        Empleado admin = empleadoDao.buscarPorCorreo(CORREO_ADMIN);
        assertThat(admin).isNotNull();
        assertThat(admin.getIdEmpleado()).isEqualTo(1);
        assertThat(admin.getRun()).isEqualTo("90.000.001-4");
        assertThat(admin.getRol()).isEqualTo("ADMINISTRADOR");
        assertThat(admin.isActivo()).isTrue();
        assertThat(empleadoDao.buscarPorCorreo("no.existe@example.com")).isNull();
    }

    // ------------------------------------------------------------------
    // Autenticación PBKDF2
    // ------------------------------------------------------------------

    @Test
    @DisplayName("El login demo migra el SHA-256 de V4 a PBKDF2 y persiste el nuevo hash")
    void elLoginDemoMigraElHashSha256APbkdf2EnMariaDb() throws SQLException {
        assertThat(claveDe(1)).isEqualTo(HASH_SHA256_DEMO);

        Empleado autenticado = servicioUsuarios.autenticar("  " + CORREO_ADMIN + "  ", CLAVE_DEMO);

        assertThat(autenticado.getIdEmpleado()).isEqualTo(1);
        assertThat(autenticado.getRol()).isEqualTo("ADMINISTRADOR");
        String claveMigrada = claveDe(1);
        assertThat(claveMigrada)
                .startsWith("pbkdf2$")
                .isNotEqualTo(HASH_SHA256_DEMO);
        assertThat(PasswordUtil.verificar(CLAVE_DEMO, claveMigrada)).isTrue();
        // El DAO guardó exactamente el hash que devolvió el servicio.
        assertThat(autenticado.getClave()).isEqualTo(claveMigrada);

        // Segundo login: ya no hay migración, se verifica PBKDF2 contra MariaDB.
        Empleado segundaSesion = servicioUsuarios.autenticar(CORREO_ADMIN, CLAVE_DEMO);
        assertThat(segundaSesion.getClave()).isEqualTo(claveMigrada);

        // Endurecimiento v3: clave incorrecta y correo inexistente devuelven el
        // mismo mensaje genérico, de modo que la respuesta no permite enumerar
        // cuentas.
        assertThatThrownBy(() -> servicioUsuarios.autenticar(CORREO_ADMIN, "clave-incorrecta"))
                .isInstanceOf(ExcepcionNegocio.class)
                .hasMessage(ServicioUsuarios.MENSAJE_AUTENTICACION_GENERICO);
        assertThatThrownBy(() -> servicioUsuarios.autenticar("nadie@example.com", CLAVE_DEMO))
                .isInstanceOf(ExcepcionNegocio.class)
                .hasMessage(ServicioUsuarios.MENSAJE_AUTENTICACION_GENERICO);
    }

    @Test
    @DisplayName("ServicioUsuarios crea, autentica, actualiza clave y da de baja lógica")
    void elServicioDeUsuariosPersisteAltasLoginsYReglasDeNegocio() {
        Empleado nuevo = empleadoNuevo();
        servicioUsuarios.crearEmpleado(nuevo, "clave-it-123");

        Empleado guardado = empleadoDao.buscarPorCorreo(CORREO_NUEVO);
        assertThat(guardado).isNotNull();
        int id = guardado.getIdEmpleado();
        assertThat(guardado.isActivo()).isTrue();
        assertThat(guardado.getClave()).startsWith("pbkdf2$");
        assertThat(PasswordUtil.verificar("clave-it-123", guardado.getClave())).isTrue();
        assertThat(servicioUsuarios.listarEmpleados()).hasSize(26);

        Empleado autenticado = servicioUsuarios.autenticar(CORREO_NUEVO, "clave-it-123");
        assertThat(autenticado.getIdEmpleado()).isEqualTo(id);
        assertThat(autenticado.getRol()).isEqualTo("EMPLEADO");

        // Actualización de clave del DAO: el nuevo PBKDF2 debe persistir y
        // permitir un login posterior sin volver a migrar el hash.
        String nuevaClave = PasswordUtil.hash("clave-it-456");
        empleadoDao.actualizarClave(id, nuevaClave);
        assertThat(empleadoDao.buscarPorCorreo(CORREO_NUEVO).getClave()).isEqualTo(nuevaClave);
        assertThat(servicioUsuarios.autenticar(CORREO_NUEVO, "clave-it-456").getIdEmpleado())
                .isEqualTo(id);
        assertThat(empleadoDao.existeCorreo(CORREO_NUEVO, 0)).isTrue();
        assertThat(empleadoDao.existeRun(RUN_NUEVO, id)).isFalse();

        Empleado duplicado = empleadoNuevo();
        duplicado.setRun("88.888.888-8");
        assertThatThrownBy(() -> servicioUsuarios.crearEmpleado(duplicado, "clave-it-456"))
                .isInstanceOf(ExcepcionNegocio.class)
                .hasMessageContaining("correo ya esta registrado");

        servicioUsuarios.eliminarEmpleado(id);
        assertThat(empleadoDao.buscarPorCorreo(CORREO_NUEVO).isActivo()).isFalse();
        // El usuario desactivado tampoco revela su estado: mismo mensaje genérico.
        assertThatThrownBy(() -> servicioUsuarios.autenticar(CORREO_NUEVO, "clave-it-123"))
                .isInstanceOf(ExcepcionNegocio.class)
                .hasMessage(ServicioUsuarios.MENSAJE_AUTENTICACION_GENERICO);
    }

    // ------------------------------------------------------------------
    // Asistencia: reglas V1/V3 y persistencia real
    // ------------------------------------------------------------------

    @Test
    @DisplayName("marcarEntrada y marcarSalida se persisten y se consultan con RegistroDao")
    void lasMarcacionesSePersistenYSeConsultConElDao() throws SQLException {
        String mensajeEntrada = servicioAsistencia.marcarEntrada(2, LUNES.atTime(9, 45, 0));
        assertThat(mensajeEntrada)
                .contains("Entrada registrada el " + LUNES)
                .contains("09:45")
                .contains("ATRASADA");

        RegistroAsistencia registro = registroDao.buscarPorEmpleadoYFecha(2, LUNES);
        assertThat(registro).isNotNull();
        assertThat(registro.getIdRegistro()).isPositive();
        assertThat(registro.getIdEmpleado()).isEqualTo(2);
        assertThat(registro.getFecha()).isEqualTo(LUNES);
        assertThat(registro.getHoraEntrada()).isEqualTo(LocalTime.of(9, 45));
        assertThat(registro.getEstadoEntrada()).isEqualTo("ATRASADA");
        assertThat(registro.getHoraSalida()).isNull();
        assertThat(registro.getEstadoSalida()).isNull();

        String mensajeSalida = servicioAsistencia.marcarSalida(2, LUNES.atTime(17, 45, 0));
        assertThat(mensajeSalida)
                .contains("Salida registrada el " + LUNES)
                .contains("17:45")
                .contains("NORMAL");

        RegistroAsistencia actualizado = registroDao.buscarPorEmpleadoYFecha(2, LUNES);
        assertThat(actualizado.getHoraEntrada()).isEqualTo(LocalTime.of(9, 45));
        assertThat(actualizado.getEstadoEntrada()).isEqualTo("ATRASADA");
        assertThat(actualizado.getHoraSalida()).isEqualTo(LocalTime.of(17, 45));
        assertThat(actualizado.getEstadoSalida()).isEqualTo("NORMAL");
        assertThat(contarRegistros(2, LUNES)).isEqualTo(1);

        // Otra jornada hábil: entrada puntual y salida anticipada.
        servicioAsistencia.marcarEntrada(3, MARTES.atTime(8, 55, 0));
        servicioAsistencia.marcarSalida(3, MARTES.atTime(17, 0, 0));
        RegistroAsistencia martes = registroDao.buscarPorEmpleadoYFecha(3, MARTES);
        assertThat(martes.getEstadoEntrada()).isEqualTo("PUNTUAL");
        assertThat(martes.getEstadoSalida()).isEqualTo("ANTICIPADA");

        // Las vistas de reporte se calculan con los datos persistidos.
        ResultadoTabla atrasos = registroDao.consultaTabla(
                "SELECT empleado, hora_entrada FROM vw_reporte_atrasos");
        assertThat(atrasos.getFilas()).hasSize(1);
        ResultadoTabla anticipadas = registroDao.consultaTabla(
                "SELECT empleado, hora_salida FROM vw_reporte_salidas_anticipadas");
        assertThat(anticipadas.getFilas()).hasSize(1);
    }

    @Test
    @DisplayName("V1 y V3 rechazan la doble marcación sin duplicar ni alterar la fila")
    void lasReglasV1yV3RechazanLaDobleMarcacionContraMariaDb() throws SQLException {
        servicioAsistencia.marcarEntrada(2, LUNES.atTime(8, 55, 0));

        assertThatThrownBy(() -> servicioAsistencia.marcarEntrada(2, LUNES.atTime(9, 10, 0)))
                .isInstanceOf(ExcepcionNegocio.class)
                .hasMessageStartingWith("V1");
        assertThat(contarRegistros(2, LUNES)).isEqualTo(1);
        assertThat(registroDao.buscarPorEmpleadoYFecha(2, LUNES).getHoraEntrada())
                .isEqualTo(LocalTime.of(8, 55));

        servicioAsistencia.marcarSalida(2, LUNES.atTime(17, 35, 0));

        assertThatThrownBy(() -> servicioAsistencia.marcarSalida(2, LUNES.atTime(18, 0, 0)))
                .isInstanceOf(ExcepcionNegocio.class)
                .hasMessageStartingWith("V3");
        RegistroAsistencia registro = registroDao.buscarPorEmpleadoYFecha(2, LUNES);
        assertThat(registro.getHoraSalida()).isEqualTo(LocalTime.of(17, 35));
        assertThat(registro.getEstadoSalida()).isEqualTo("NORMAL");
        assertThat(contarRegistros(2, LUNES)).isEqualTo(1);
    }

    @Test
    @DisplayName("El UNIQUE de V3 impide dos filas del mismo empleado y fecha en MariaDB")
    void elIndiceUniqueDeV3ImpideDuplicadosEnLaBase() throws SQLException {
        registroDao.insertarEntrada(2, LUNES, LocalTime.of(9, 0), "PUNTUAL");

        assertThatThrownBy(() ->
                registroDao.insertarEntrada(2, LUNES, LocalTime.of(9, 5), "PUNTUAL"))
                .isInstanceOf(ExcepcionNegocio.class)
                .hasMessageContaining("Ya existe un registro de entrada para hoy")
                .hasRootCauseInstanceOf(SQLException.class)
                .rootCause()
                .hasMessageContaining("Duplicate entry");

        assertThat(contarRegistros(2, LUNES)).isEqualTo(1);
    }

    // ------------------------------------------------------------------
    // Utilidades
    // ------------------------------------------------------------------

    private static Flyway flyway() {
        return Flyway.configure()
                .dataSource(MARIADB.getJdbcUrl(), MARIADB.getUsername(), MARIADB.getPassword())
                .locations("classpath:db/migration")
                .baselineOnMigrate(false)
                .connectRetries(5)
                .load();
    }

    private static Connection conexion() throws SQLException {
        return DriverManager.getConnection(
                MARIADB.getJdbcUrl(), MARIADB.getUsername(), MARIADB.getPassword());
    }

    private static List<String> versionesAplicadas() throws SQLException {
        List<String> versiones = new ArrayList<>();
        try (Connection conexion = conexion();
             Statement sentencia = conexion.createStatement();
             ResultSet rs = sentencia.executeQuery(
                     "SELECT version FROM flyway_schema_history WHERE success = 1 "
                             + "ORDER BY installed_rank")) {
            while (rs.next()) {
                versiones.add(rs.getString("version"));
            }
        }
        return versiones;
    }

    private static int contar(String sql) throws SQLException {
        try (Connection conexion = conexion();
             Statement sentencia = conexion.createStatement();
             ResultSet rs = sentencia.executeQuery(sql)) {
            rs.next();
            return rs.getInt(1);
        }
    }

    private static int contarRegistros(int idEmpleado, LocalDate fecha) throws SQLException {
        String sql = "SELECT COUNT(*) FROM registro_asistencia WHERE id_empleado = ? AND fecha = ?";
        try (Connection conexion = conexion();
             PreparedStatement sentencia = conexion.prepareStatement(sql)) {
            sentencia.setInt(1, idEmpleado);
            sentencia.setDate(2, java.sql.Date.valueOf(fecha));
            try (ResultSet rs = sentencia.executeQuery()) {
                rs.next();
                return rs.getInt(1);
            }
        }
    }

    private static String claveDe(int idEmpleado) throws SQLException {
        try (Connection conexion = conexion();
             PreparedStatement sentencia = conexion.prepareStatement(
                     "SELECT clave FROM empleado WHERE id_empleado = ?")) {
            sentencia.setInt(1, idEmpleado);
            try (ResultSet rs = sentencia.executeQuery()) {
                assertThat(rs.next()).isTrue();
                return rs.getString("clave");
            }
        }
    }

    private static void ejecutar(String sql) throws SQLException {
        try (Connection conexion = conexion();
             Statement sentencia = conexion.createStatement()) {
            sentencia.executeUpdate(sql);
        }
    }

    /** Empleado de prueba con datos completos y claves únicas en los catálogos demo. */
    private static Empleado empleadoNuevo() {
        Empleado empleado = new Empleado();
        empleado.setRun(RUN_NUEVO);
        empleado.setNombres("Iván");
        empleado.setApellidos("Tester");
        empleado.setCorreo(CORREO_NUEVO);
        empleado.setTelefono("+56 9 0000 0000");
        empleado.setCargo("Analista de Pruebas");
        empleado.setFechaContratacion(LocalDate.of(2025, 1, 15));
        empleado.setIdArea(1);
        empleado.setIdTurno(2);
        empleado.setRol("EMPLEADO");
        return empleado;
    }
}
