package cl.quimicaandina.asistencia.dao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import cl.quimicaandina.asistencia.modelo.Empleado;
import cl.quimicaandina.asistencia.modelo.RegistroAsistencia;
import cl.quimicaandina.asistencia.modelo.ResultadoTabla;
import cl.quimicaandina.asistencia.servicio.ReporteTabla;
import cl.quimicaandina.asistencia.servicio.ServicioAuditoria;
import cl.quimicaandina.asistencia.servicio.ServicioReportes;
import cl.quimicaandina.asistencia.servicio.ServicioReportes.ResumenEmpleado;
import cl.quimicaandina.asistencia.servicio.ServicioUsuarios;
import cl.quimicaandina.asistencia.util.HashUtil;
import cl.quimicaandina.asistencia.util.PasswordUtil;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import org.h2.jdbc.JdbcConnection;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Pruebas de atomicidad de las operaciones compuestas contra H2.
 *
 * <p>Usan los DAO JDBC reales y la {@link TransaccionJdbc} de producción, con
 * la base en memoria de {@link H2TestDb}: así el {@code rollback} se comprueba
 * sobre filas persistidas y no solo sobre dobles. Se cubren las dos operaciones
 * que antes podían quedar a medias (ficha + clave y hash heredado + evento) y
 * la lectura del resumen en un único snapshot.</p>
 */
@DisplayName("Transacciones: operaciones compuestas atómicas contra H2")
class TransaccionesH2Test {

    private static final LocalDate LUNES = LocalDate.of(2026, 10, 5);
    private static final String CORREO = "ana@empresa.cl";
    private static final String RUN = "90.000.001-4";

    private final EmpleadoDaoJdbc empleadoDao = new EmpleadoDaoJdbc();
    private final AreaDaoJdbc areaDao = new AreaDaoJdbc();
    private final TurnoDaoJdbc turnoDao = new TurnoDaoJdbc();

    @BeforeAll
    static void prepararEsquema() throws Exception {
        H2TestDb.inicializarEsquema();
        Conexion.cerrar();
    }

    @BeforeEach
    void limpiarYSembrarCatalogos() throws SQLException {
        try (Connection conexion = H2TestDb.fuente().getConnection();
             Statement sentencia = conexion.createStatement()) {
            sentencia.execute("DELETE FROM auditoria_evento");
            sentencia.execute("DELETE FROM registro_asistencia");
            sentencia.execute("DELETE FROM empleado");
            sentencia.execute("DELETE FROM feriado");
            sentencia.execute("DELETE FROM area");
            sentencia.execute("DELETE FROM turno");
            sentencia.execute("INSERT INTO area (id_area, nombre_area) VALUES (1, 'Ventas')");
            sentencia.execute("INSERT INTO turno (id_turno, nombre_turno, hora_entrada, "
                    + "hora_salida) VALUES (1, 'Manana estandar', '08:30:00', '17:30:00')");
        }
    }

    // ------------------------------------------------------------------
    // GU-02: ficha + clave nueva
    // ------------------------------------------------------------------

    @Test
    @DisplayName("Modificar con clave: si falla la segunda escritura no queda nada persistido")
    void modificar_con_clave_revierte_la_ficha_si_falla_la_clave() throws SQLException {
        String hashOriginal = PasswordUtil.hash("clave-inicial");
        sembrarEmpleado(hashOriginal);
        EmpleadoDao queFalla = new EmpleadoDaoQueFallaAlActualizarClave(empleadoDao);
        ServicioUsuarios servicio = servicioCon(queFalla, new ServicioAuditoria());

        Empleado editado = empleadoDao.buscarPorCorreo(CORREO);
        editado.setNombres("Ana Modificada");
        editado.setCargo("Supervisora");

        assertThatThrownBy(() ->
                servicio.modificarEmpleado(editado, "clave-nueva-123", "admin@empresa.cl"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("falla simulada en la segunda escritura");

        Empleado guardado = empleadoDao.buscarPorCorreo(CORREO);
        assertThat(guardado.getNombres())
                .as("el UPDATE de la ficha se revierte con la clave que falló")
                .isEqualTo("Ana");
        assertThat(guardado.getCargo()).isEqualTo("Vendedora");
        assertThat(guardado.getClave())
                .as("la clave original tampoco cambia")
                .isEqualTo(hashOriginal);
        assertThat(contar("SELECT COUNT(*) FROM auditoria_evento")).isZero();
    }

    @Test
    @DisplayName("Modificar con clave: cuando las dos escrituras funcionan se confirman juntas")
    void modificar_con_clave_confirma_ficha_y_hash_en_una_sola_transaccion() throws SQLException {
        sembrarEmpleado(PasswordUtil.hash("clave-inicial"));
        ServicioUsuarios servicio = servicioCon(empleadoDao, new ServicioAuditoria());

        Empleado editado = empleadoDao.buscarPorCorreo(CORREO);
        editado.setNombres("Ana Modificada");
        editado.setCargo("Supervisora");

        servicio.modificarEmpleado(editado, "clave-nueva-123", "admin@empresa.cl");

        Empleado guardado = empleadoDao.buscarPorCorreo(CORREO);
        assertThat(guardado.getNombres()).isEqualTo("Ana Modificada");
        assertThat(guardado.getCargo()).isEqualTo("Supervisora");
        assertThat(PasswordUtil.verificar("clave-nueva-123", guardado.getClave())).isTrue();
        assertThat(contar("SELECT COUNT(*) FROM auditoria_evento "
                + "WHERE accion = 'EMPLEADO_MODIFICADO'")).isEqualTo(1);
    }

    // ------------------------------------------------------------------
    // RF-1: migracion del hash heredado
    // ------------------------------------------------------------------

    @Test
    @DisplayName("Migrar el hash: si falla el evento de auditoría, el hash viejo se conserva")
    void migracion_de_hash_se_revierte_si_falla_el_evento_de_auditoria() throws SQLException {
        String hashHeredado = HashUtil.sha256("demo12345");
        sembrarEmpleado(hashHeredado);
        ServicioAuditoria auditoriaQueFalla = new ServicioAuditoria(evento -> {
            throw new IllegalStateException("falla simulada del evento de auditoría");
        });
        ServicioUsuarios servicio = servicioCon(empleadoDao, auditoriaQueFalla);

        Empleado autenticado = servicio.autenticar(CORREO, "demo12345");

        assertThat(autenticado.getClave())
                .as("la instancia de sesión conserva el hash heredado")
                .isEqualTo(hashHeredado);
        assertThat(claveDe(1))
                .as("el UPDATE del hash se revirtió junto con el evento faltante")
                .isEqualTo(hashHeredado);
        assertThat(contar("SELECT COUNT(*) FROM auditoria_evento"))
                .as("no puede quedar un hash migrado sin su evento")
                .isZero();

        // El login sigue disponible con el hash heredado: la migración se
        // reintenta en la próxima sesión sin bloquear al usuario.
        assertThat(servicio.autenticar(CORREO, "demo12345").getIdEmpleado()).isEqualTo(1);
    }

    // ------------------------------------------------------------------
    // Reportes: snapshot unico del resumen
    // ------------------------------------------------------------------

    @Test
    @DisplayName("Resumen: las dos consultas comparten conexión y snapshot de lectura")
    void resumen_lee_los_dos_pasos_en_la_misma_transaccion() throws SQLException {
        sembrarEmpleado(PasswordUtil.hash("clave-inicial"));
        try (Connection conexion = H2TestDb.fuente().getConnection();
             Statement sentencia = conexion.createStatement()) {
            sentencia.execute("INSERT INTO registro_asistencia (id_empleado, fecha, "
                    + "hora_entrada, hora_salida, estado_entrada, estado_salida) VALUES "
                    + "(1, DATE '2026-10-05', TIME '08:30:00', TIME '17:30:00', "
                    + "'PUNTUAL', 'NORMAL')");
        }
        RegistroDaoEspia espia = new RegistroDaoEspia();
        ServicioReportes servicio = new ServicioReportes(espia, new TransaccionJdbc());

        ReporteTabla<ResumenEmpleado> reporte = servicio.resumen(LUNES, LUNES);

        assertThat(reporte.filas()).singleElement()
                .extracting(ResumenEmpleado::diasRegistrados)
                .isEqualTo(1);
        assertThat(espia.fisicas)
                .as("el conteo de días y el resumen usan la misma conexión física")
                .hasSize(2);
        assertThat(espia.fisicas.get(0)).isSameAs(espia.fisicas.get(1));
        assertThat(espia.autoCommit).containsOnly(false);
        assertThat(espia.aislamientos).containsOnly(Connection.TRANSACTION_REPEATABLE_READ);
    }

    // ------------------------------------------------------------------
    // Utilidades
    // ------------------------------------------------------------------

    private ServicioUsuarios servicioCon(EmpleadoDao dao, ServicioAuditoria auditoria) {
        return new ServicioUsuarios(dao, areaDao, turnoDao, auditoria,
                Clock.systemDefaultZone(), new TransaccionJdbc());
    }

    private void sembrarEmpleado(String hash) throws SQLException {
        try (Connection conexion = H2TestDb.fuente().getConnection();
             PreparedStatement sentencia = conexion.prepareStatement(
                     "INSERT INTO empleado (id_empleado, run, nombres, apellidos, correo, clave, "
                     + "telefono, cargo, fecha_contratacion, id_turno, id_area, rol, activo) "
                     + "VALUES (1, ?, 'Ana', 'Perez', ?, ?, '123', 'Vendedora', "
                     + "DATE '2025-01-01', 1, 1, 'EMPLEADO', 1)")) {
            sentencia.setString(1, RUN);
            sentencia.setString(2, CORREO);
            sentencia.setString(3, hash);
            sentencia.executeUpdate();
        }
    }

    private static String claveDe(int idEmpleado) throws SQLException {
        try (Connection conexion = H2TestDb.fuente().getConnection();
             PreparedStatement sentencia = conexion.prepareStatement(
                     "SELECT clave FROM empleado WHERE id_empleado = ?")) {
            sentencia.setInt(1, idEmpleado);
            try (ResultSet rs = sentencia.executeQuery()) {
                assertThat(rs.next()).isTrue();
                return rs.getString("clave");
            }
        }
    }

    private static int contar(String sql) throws SQLException {
        try (Connection conexion = H2TestDb.fuente().getConnection();
             Statement sentencia = conexion.createStatement();
             ResultSet rs = sentencia.executeQuery(sql)) {
            rs.next();
            return rs.getInt(1);
        }
    }

    /** DAO que delega todo salvo la segunda escritura, que siempre falla. */
    private static final class EmpleadoDaoQueFallaAlActualizarClave implements EmpleadoDao {

        private final EmpleadoDao delegado;

        EmpleadoDaoQueFallaAlActualizarClave(EmpleadoDao delegado) {
            this.delegado = delegado;
        }

        @Override
        public Empleado buscarPorCorreo(String correo) {
            return delegado.buscarPorCorreo(correo);
        }

        @Override
        public boolean existeCorreo(String correo, int idExcluir) {
            return delegado.existeCorreo(correo, idExcluir);
        }

        @Override
        public boolean existeRun(String run, int idExcluir) {
            return delegado.existeRun(run, idExcluir);
        }

        @Override
        public void crear(Empleado empleado) {
            delegado.crear(empleado);
        }

        @Override
        public void modificar(Empleado empleado) {
            delegado.modificar(empleado);
        }

        @Override
        public void actualizarClave(int idEmpleado, String claveHash) {
            throw new IllegalStateException("falla simulada en la segunda escritura");
        }

        @Override
        public void cambiarActivo(int idEmpleado, boolean activo) {
            delegado.cambiarActivo(idEmpleado, activo);
        }

        @Override
        public List<Empleado> listarTodos() {
            return delegado.listarTodos();
        }
    }

    /**
     * DAO de reportes que ejecuta las consultas por {@link Conexion} y registra
     * la conexión física, el autocommit y el aislamiento de cada lectura.
     */
    private static final class RegistroDaoEspia implements RegistroDao {

        private final List<JdbcConnection> fisicas = new ArrayList<>();
        private final List<Boolean> autoCommit = new ArrayList<>();
        private final List<Integer> aislamientos = new ArrayList<>();

        @Override
        public ResultadoTabla consultaTabla(String sql, List<Object> parametros) {
            try (Connection conexion = Conexion.getConnection();
                 PreparedStatement sentencia = conexion.prepareStatement(sql)) {
                fisicas.add(conexion.unwrap(JdbcConnection.class));
                autoCommit.add(conexion.getAutoCommit());
                aislamientos.add(conexion.getTransactionIsolation());
                asignarParametros(sentencia, parametros);
                try (ResultSet rs = sentencia.executeQuery()) {
                    return mapear(rs);
                }
            } catch (SQLException e) {
                throw new RuntimeException("Error en la consulta de prueba: " + e.getMessage(), e);
            }
        }

        @Override
        public ResultadoTabla consultaTabla(String sql) {
            return consultaTabla(sql, List.of());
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
        public int eliminarPorEmpleadoYFecha(int idEmpleado, LocalDate fecha) {
            throw new UnsupportedOperationException("No usado por los reportes");
        }

        private static void asignarParametros(PreparedStatement sentencia,
                List<Object> parametros) throws SQLException {
            for (int i = 0; i < parametros.size(); i++) {
                Object valor = parametros.get(i);
                if (valor instanceof LocalDate fecha) {
                    sentencia.setDate(i + 1, java.sql.Date.valueOf(fecha));
                } else if (valor instanceof LocalTime hora) {
                    sentencia.setTime(i + 1, java.sql.Time.valueOf(hora));
                } else {
                    sentencia.setObject(i + 1, valor);
                }
            }
        }

        private static ResultadoTabla mapear(ResultSet rs) throws SQLException {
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
    }
}
