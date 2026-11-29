package cl.quimicaandina.asistencia.servicio;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import cl.quimicaandina.asistencia.dao.EmpleadoDaoJdbc;
import cl.quimicaandina.asistencia.modelo.Empleado;
import cl.quimicaandina.asistencia.util.HashUtil;
import cl.quimicaandina.asistencia.util.PasswordUtil;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedConstruction;

/**
 * Pruebas de {@link ServicioUsuarios}: alta (GU-01), duplicados, login (RF-1),
 * migracion de claves heredadas, roles y borrado logico (GU-03).
 *
 * <p>El servicio instancia sus DAO JDBC en campos privados, sin inyeccion por
 * constructor. Para no tocar la base se intercepta la construccion de
 * {@link EmpleadoDaoJdbc} con Mockito y se usa ese doble. Los DAO de area y
 * turno se construyen de verdad, pero no abren conexion mientras no se usen.</p>
 */
@DisplayName("ServicioUsuarios: alta, duplicados, login y roles")
class ServicioUsuariosTest {

    private MockedConstruction<EmpleadoDaoJdbc> construccionDao;
    private EmpleadoDaoJdbc empleadoDao;
    private ServicioUsuarios servicio;

    @BeforeEach
    void prepararServicioConDaoFalso() {
        construccionDao = mockConstruction(EmpleadoDaoJdbc.class);
        servicio = new ServicioUsuarios();
        empleadoDao = construccionDao.constructed().get(0);
    }

    @AfterEach
    void cerrarDobles() {
        construccionDao.close();
    }

    // ------------------------------------------------------------------
    // Alta (GU-01)
    // ------------------------------------------------------------------

    @Test
    @DisplayName("Alta: un empleado valido se guarda con hash PBKDF2 y activo")
    void alta_de_empleado_valido_guarda_hash_y_lo_deja_activo() {
        Empleado nuevo = empleadoValido();

        servicio.crearEmpleado(nuevo, "secreta123");

        verify(empleadoDao).crear(nuevo);
        assertThat(nuevo.isActivo()).isTrue();
        assertThat(nuevo.getClave()).startsWith("pbkdf2$");
        assertThat(PasswordUtil.verificar("secreta123", nuevo.getClave())).isTrue();
    }

    @Test
    @DisplayName("Alta: un correo ya registrado se rechaza")
    void alta_con_correo_duplicado_falla() {
        when(empleadoDao.existeCorreo("ana@empresa.cl", 10)).thenReturn(true);

        assertThatThrownBy(() -> servicio.crearEmpleado(empleadoValido(), "secreta123"))
                .isInstanceOf(ExcepcionNegocio.class)
                .hasMessageContaining("correo ya esta registrado");

        verify(empleadoDao, never()).crear(any());
    }

    @Test
    @DisplayName("Alta: un RUN ya registrado se rechaza")
    void alta_con_run_duplicado_falla() {
        when(empleadoDao.existeRun("12.345.678-9", 10)).thenReturn(true);

        assertThatThrownBy(() -> servicio.crearEmpleado(empleadoValido(), "secreta123"))
                .isInstanceOf(ExcepcionNegocio.class)
                .hasMessageContaining("RUN ya esta registrado");

        verify(empleadoDao, never()).crear(any());
    }

    @Test
    @DisplayName("Alta: una clave de cinco caracteres se rechaza por longitud minima")
    void alta_con_clave_de_cinco_caracteres_falla() {
        assertThatThrownBy(() -> servicio.crearEmpleado(empleadoValido(), "12345"))
                .isInstanceOf(ExcepcionNegocio.class)
                .hasMessageContaining("al menos 6 caracteres");

        verify(empleadoDao, never()).crear(any());
    }

    @Test
    @DisplayName("Alta: un empleado sin area se rechaza")
    void alta_sin_area_falla() {
        Empleado nuevo = empleadoValido();
        nuevo.setIdArea(0);

        assertThatThrownBy(() -> servicio.crearEmpleado(nuevo, "secreta123"))
                .isInstanceOf(ExcepcionNegocio.class)
                .hasMessageContaining("seleccionar un area");

        verify(empleadoDao, never()).crear(any());
    }

    // ------------------------------------------------------------------
    // Login (RF-1) y roles
    // ------------------------------------------------------------------

    @Test
    @DisplayName("Login: credenciales validas devuelven el empleado con su rol")
    void login_con_credenciales_validas_devuelve_el_empleado() {
        Empleado existente = empleadoValido();
        existente.setClave(PasswordUtil.hash("secreta123"));
        when(empleadoDao.buscarPorCorreo("ana@empresa.cl")).thenReturn(existente);

        Empleado autenticado = servicio.autenticar("  ana@empresa.cl  ", "secreta123");

        assertThat(autenticado).isSameAs(existente);
        assertThat(autenticado.getRol()).isEqualTo("EMPLEADO");
        verify(empleadoDao, never()).actualizarClave(anyInt(), anyString());
    }

    @Test
    @DisplayName("Login: el rol ADMINISTRADOR se conserva al autenticar")
    void login_de_administrador_conserva_su_rol() {
        Empleado existente = empleadoValido();
        existente.setRol("ADMINISTRADOR");
        existente.setClave(PasswordUtil.hash("admin12345"));
        when(empleadoDao.buscarPorCorreo("ana@empresa.cl")).thenReturn(existente);

        Empleado autenticado = servicio.autenticar("ana@empresa.cl", "admin12345");

        assertThat(autenticado.getRol()).isEqualTo("ADMINISTRADOR");
    }

    @Test
    @DisplayName("Login: un correo no registrado se rechaza")
    void login_con_correo_desconocido_falla() {
        when(empleadoDao.buscarPorCorreo("nadie@empresa.cl")).thenReturn(null);

        assertThatThrownBy(() -> servicio.autenticar("nadie@empresa.cl", "secreta123"))
                .isInstanceOf(ExcepcionNegocio.class)
                .hasMessageContaining("no esta registrado");
    }

    @Test
    @DisplayName("Login: un usuario desactivado se rechaza aunque la clave sea correcta")
    void login_de_usuario_desactivado_falla() {
        Empleado existente = empleadoValido();
        existente.setActivo(false);
        existente.setClave(PasswordUtil.hash("secreta123"));
        when(empleadoDao.buscarPorCorreo("ana@empresa.cl")).thenReturn(existente);

        assertThatThrownBy(() -> servicio.autenticar("ana@empresa.cl", "secreta123"))
                .isInstanceOf(ExcepcionNegocio.class)
                .hasMessageContaining("desactivado");
    }

    @Test
    @DisplayName("Login: una clave incorrecta se rechaza")
    void login_con_clave_incorrecta_falla() {
        Empleado existente = empleadoValido();
        existente.setClave(PasswordUtil.hash("secreta123"));
        when(empleadoDao.buscarPorCorreo("ana@empresa.cl")).thenReturn(existente);

        assertThatThrownBy(() -> servicio.autenticar("ana@empresa.cl", "clave-equivocada"))
                .isInstanceOf(ExcepcionNegocio.class)
                .hasMessageContaining("clave es incorrecta");
    }

    @Test
    @DisplayName("Login: un hash SHA-256 heredado se migra a PBKDF2")
    void login_con_hash_heredado_migra_a_pbkdf2() {
        Empleado existente = empleadoValido();
        existente.setClave(HashUtil.sha256("demo12345"));
        when(empleadoDao.buscarPorCorreo("ana@empresa.cl")).thenReturn(existente);

        servicio.autenticar("ana@empresa.cl", "demo12345");

        ArgumentCaptor<String> nuevoHash = ArgumentCaptor.forClass(String.class);
        verify(empleadoDao).actualizarClave(eq(10), nuevoHash.capture());
        assertThat(nuevoHash.getValue()).startsWith("pbkdf2$");
        assertThat(existente.getClave()).isEqualTo(nuevoHash.getValue());
        assertThat(PasswordUtil.verificar("demo12345", existente.getClave())).isTrue();
    }

    // ------------------------------------------------------------------
    // Modificacion (GU-02) y borrado logico (GU-03)
    // ------------------------------------------------------------------

    @Test
    @DisplayName("Modificacion: sin clave nueva no se toca el hash guardado")
    void modificacion_sin_clave_no_actualiza_el_hash() {
        Empleado existente = empleadoValido();

        servicio.modificarEmpleado(existente, "   ");

        verify(empleadoDao).modificar(existente);
        verify(empleadoDao, never()).actualizarClave(anyInt(), anyString());
    }

    @Test
    @DisplayName("Modificacion: con clave nueva se guarda un hash PBKDF2")
    void modificacion_con_clave_nueva_actualiza_el_hash() {
        Empleado existente = empleadoValido();

        servicio.modificarEmpleado(existente, "nueva-clave");

        ArgumentCaptor<String> nuevoHash = ArgumentCaptor.forClass(String.class);
        verify(empleadoDao).actualizarClave(eq(10), nuevoHash.capture());
        assertThat(nuevoHash.getValue()).startsWith("pbkdf2$");
        assertThat(PasswordUtil.verificar("nueva-clave", nuevoHash.getValue())).isTrue();
    }

    @Test
    @DisplayName("Modificacion: sin trabajador seleccionado se rechaza")
    void modificacion_sin_id_falla() {
        Empleado sinId = empleadoValido();
        sinId.setIdEmpleado(0);

        assertThatThrownBy(() -> servicio.modificarEmpleado(sinId, "secreta123"))
                .isInstanceOf(ExcepcionNegocio.class)
                .hasMessageContaining("seleccionar un trabajador");

        verify(empleadoDao, never()).modificar(any());
    }

    @Test
    @DisplayName("Eliminacion: el borrado es logico y no fisico")
    void eliminacion_cambia_activo_sin_borrar_la_fila() {
        servicio.eliminarEmpleado(10);

        verify(empleadoDao).cambiarActivo(10, false);
        verifyNoMoreInteractions(empleadoDao);
    }

    @Test
    @DisplayName("Reactivacion: activarEmpleado cambia activo a verdadero")
    void activacion_cambia_activo_a_verdadero() {
        servicio.activarEmpleado(10);

        verify(empleadoDao).cambiarActivo(10, true);
        verifyNoMoreInteractions(empleadoDao);
    }

    /** Empleado valido para alta o modificacion (id 10, datos completos). */
    private static Empleado empleadoValido() {
        Empleado empleado = new Empleado();
        empleado.setIdEmpleado(10);
        empleado.setRun("12.345.678-9");
        empleado.setNombres("Ana");
        empleado.setApellidos("Perez");
        empleado.setCorreo("ana@empresa.cl");
        empleado.setIdArea(1);
        empleado.setIdTurno(1);
        empleado.setRol("EMPLEADO");
        empleado.setActivo(true);
        return empleado;
    }
}
