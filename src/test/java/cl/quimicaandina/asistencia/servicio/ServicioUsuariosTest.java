package cl.quimicaandina.asistencia.servicio;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import cl.quimicaandina.asistencia.dao.AreaDao;
import cl.quimicaandina.asistencia.dao.EmpleadoDao;
import cl.quimicaandina.asistencia.dao.TurnoDao;
import cl.quimicaandina.asistencia.modelo.Empleado;
import cl.quimicaandina.asistencia.util.HashUtil;
import cl.quimicaandina.asistencia.util.PasswordUtil;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * Pruebas de {@link ServicioUsuarios}: alta (GU-01), duplicados, login (RF-1),
 * bloqueo temporal, mensaje genérico, política de clave, migración de hashes
 * heredados, roles, borrado lógico (GU-03) y auditoría.
 *
 * <p>Las dependencias se inyectan por constructor y el {@link Clock} es fijo,
 * de modo que el bloqueo de quince minutos se prueba sin esperar y sin tocar
 * la base. También se cubren las guardas de administración (último
 * administrador activo y autodesactivación/autodegradación).</p>
 */
@DisplayName("ServicioUsuarios: alta, login, bloqueo, política y auditoría")
class ServicioUsuariosTest {

    private static final Instant AHORA = Instant.parse("2026-11-29T12:00:00Z");

    private EmpleadoDao empleadoDao;
    private ServicioAuditoria auditoria;
    private RelojMutable reloj;
    private ServicioUsuarios servicio;

    @BeforeEach
    void prepararServicioConDobles() {
        empleadoDao = mock(EmpleadoDao.class);
        AreaDao areaDao = mock(AreaDao.class);
        TurnoDao turnoDao = mock(TurnoDao.class);
        auditoria = mock(ServicioAuditoria.class);
        reloj = new RelojMutable(AHORA);
        servicio = new ServicioUsuarios(empleadoDao, areaDao, turnoDao, auditoria, reloj);
    }

    // ------------------------------------------------------------------
    // Alta (GU-01)
    // ------------------------------------------------------------------

    @Test
    @DisplayName("Alta: un empleado valido se guarda con hash PBKDF2, activo y auditado")
    void alta_de_empleado_valido_guarda_hash_y_lo_deja_activo() {
        Empleado nuevo = empleadoValido();

        servicio.crearEmpleado(nuevo, "secreta123", "admin@empresa.cl");

        verify(empleadoDao).crear(nuevo);
        assertThat(nuevo.isActivo()).isTrue();
        assertThat(nuevo.getClave()).startsWith("pbkdf2$");
        assertThat(PasswordUtil.verificar("secreta123", nuevo.getClave())).isTrue();
        verify(auditoria).empleadoCreado("admin@empresa.cl", nuevo);
    }

    @Test
    @DisplayName("Alta: un correo ya registrado se rechaza")
    void alta_con_correo_duplicado_falla() {
        when(empleadoDao.existeCorreo("ana@empresa.cl", 10)).thenReturn(true);

        assertThatThrownBy(() -> servicio.crearEmpleado(empleadoValido(), "secreta123"))
                .isInstanceOf(ExcepcionNegocio.class)
                .hasMessageContaining("correo ya esta registrado");

        verify(empleadoDao, never()).crear(any());
        verifyNoInteractions(auditoria);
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
    @DisplayName("Alta: una clave de siete caracteres se rechaza por la política de ocho")
    void alta_con_clave_de_siete_caracteres_falla() {
        assertThatThrownBy(() -> servicio.crearEmpleado(empleadoValido(), "1234567"))
                .isInstanceOf(ExcepcionNegocio.class)
                .hasMessageContaining("al menos 8 caracteres");

        verify(empleadoDao, never()).crear(any());
    }

    @Test
    @DisplayName("Alta: una clave de ocho caracteres se acepta")
    void alta_con_clave_de_ocho_caracteres_funciona() {
        servicio.crearEmpleado(empleadoValido(), "12345678");

        verify(empleadoDao).crear(any(Empleado.class));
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
    @DisplayName("Login: credenciales validas devuelven el empleado con su rol y se auditan")
    void login_con_credenciales_validas_devuelve_el_empleado() {
        Empleado existente = empleadoValido();
        existente.setClave(PasswordUtil.hash("secreta123"));
        when(empleadoDao.buscarPorCorreo("ana@empresa.cl")).thenReturn(existente);

        Empleado autenticado = servicio.autenticar("  ANA@empresa.cl  ", "secreta123");

        assertThat(autenticado).isSameAs(existente);
        assertThat(autenticado.getRol()).isEqualTo("EMPLEADO");
        verify(empleadoDao, never()).actualizarClave(anyInt(), anyString());
        verify(auditoria).loginExitoso("ana@empresa.cl", "EMPLEADO");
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
    @DisplayName("Login: correo desconocido usa el mismo mensaje genérico y se audita")
    void login_con_correo_desconocido_falla() {
        when(empleadoDao.buscarPorCorreo("nadie@empresa.cl")).thenReturn(null);

        assertThatThrownBy(() -> servicio.autenticar("nadie@empresa.cl", "secreta123"))
                .isInstanceOf(ExcepcionNegocio.class)
                .hasMessage(ServicioUsuarios.MENSAJE_AUTENTICACION_GENERICO);

        verify(auditoria).loginFallido("nadie@empresa.cl", "Credenciales invalidas");
    }

    @Test
    @DisplayName("Login: usuario desactivado usa el mismo mensaje genérico")
    void login_de_usuario_desactivado_falla() {
        Empleado existente = empleadoValido();
        existente.setActivo(false);
        existente.setClave(PasswordUtil.hash("secreta123"));
        when(empleadoDao.buscarPorCorreo("ana@empresa.cl")).thenReturn(existente);

        assertThatThrownBy(() -> servicio.autenticar("ana@empresa.cl", "secreta123"))
                .isInstanceOf(ExcepcionNegocio.class)
                .hasMessage(ServicioUsuarios.MENSAJE_AUTENTICACION_GENERICO);

        verify(auditoria).loginFallido("ana@empresa.cl", "Usuario desactivado");
    }

    @Test
    @DisplayName("Login: una clave incorrecta usa el mismo mensaje genérico")
    void login_con_clave_incorrecta_falla() {
        Empleado existente = empleadoValido();
        existente.setClave(HashUtil.sha256("secreta123"));
        when(empleadoDao.buscarPorCorreo("ana@empresa.cl")).thenReturn(existente);

        assertThatThrownBy(() -> servicio.autenticar("ana@empresa.cl", "clave-equivocada"))
                .isInstanceOf(ExcepcionNegocio.class)
                .hasMessage(ServicioUsuarios.MENSAJE_AUTENTICACION_GENERICO);

        verify(auditoria).loginFallido("ana@empresa.cl", "Clave incorrecta");
    }

    @Test
    @DisplayName("Login: un hash SHA-256 heredado se migra a PBKDF2 y se audita")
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
        verify(auditoria).loginExitoso("ana@empresa.cl", "EMPLEADO");
    }

    // ------------------------------------------------------------------
    // Bloqueo temporal (deuda 7)
    // ------------------------------------------------------------------

    @Test
    @DisplayName("Bloqueo: cinco fallos bloquean incluso la clave correcta durante quince minutos")
    void cinco_fallos_bloquean_el_login_temporalmente() {
        Empleado existente = empleadoValido();
        existente.setClave(HashUtil.sha256("clave-correcta"));
        when(empleadoDao.buscarPorCorreo("ana@empresa.cl")).thenReturn(existente);

        for (int intento = 1; intento <= 5; intento++) {
            assertThatThrownBy(() -> servicio.autenticar("ana@empresa.cl", "incorrecta"))
                    .isInstanceOf(ExcepcionNegocio.class)
                    .hasMessage(ServicioUsuarios.MENSAJE_AUTENTICACION_GENERICO);
        }

        assertThatThrownBy(() -> servicio.autenticar("ana@empresa.cl", "clave-correcta"))
                .isInstanceOf(ExcepcionNegocio.class)
                .hasMessage(ServicioUsuarios.MENSAJE_BLOQUEO);

        verify(empleadoDao, times(5)).buscarPorCorreo("ana@empresa.cl");

        reloj.avanzar(ControlIntentosLogin.DURACION_BLOQUEO.plusSeconds(1));
        when(empleadoDao.buscarPorCorreo("ana@empresa.cl")).thenReturn(existente);

        assertThat(servicio.autenticar("ana@empresa.cl", "clave-correcta")).isSameAs(existente);
    }

    @Test
    @DisplayName("Bloqueo: un login correcto limpia los fallos anteriores")
    void un_login_correcto_limpia_los_fallos() {
        Empleado existente = empleadoValido();
        existente.setClave(HashUtil.sha256("clave-correcta"));
        when(empleadoDao.buscarPorCorreo("ana@empresa.cl")).thenReturn(existente);

        for (int intento = 1; intento <= 4; intento++) {
            assertThatThrownBy(() -> servicio.autenticar("ana@empresa.cl", "incorrecta"))
                    .isInstanceOf(ExcepcionNegocio.class);
        }
        servicio.autenticar("ana@empresa.cl", "clave-correcta");

        for (int intento = 1; intento <= 4; intento++) {
            assertThatThrownBy(() -> servicio.autenticar("ana@empresa.cl", "incorrecta"))
                    .isInstanceOf(ExcepcionNegocio.class)
                    .hasMessage(ServicioUsuarios.MENSAJE_AUTENTICACION_GENERICO);
        }
        assertThat(servicio.autenticar("ana@empresa.cl", "clave-correcta")).isSameAs(existente);
    }

    @Test
    @DisplayName("Bloqueo: también aplica a correos inexistentes, sin filtrar cuentas")
    void el_bloqueo_tambien_aplica_a_correos_inexistentes() {
        when(empleadoDao.buscarPorCorreo("nadie@empresa.cl")).thenReturn(null);

        for (int intento = 1; intento <= 5; intento++) {
            assertThatThrownBy(() -> servicio.autenticar("nadie@empresa.cl", "x"))
                    .isInstanceOf(ExcepcionNegocio.class)
                    .hasMessage(ServicioUsuarios.MENSAJE_AUTENTICACION_GENERICO);
        }

        assertThatThrownBy(() -> servicio.autenticar("nadie@empresa.cl", "x"))
                .isInstanceOf(ExcepcionNegocio.class)
                .hasMessage(ServicioUsuarios.MENSAJE_BLOQUEO);
        verify(empleadoDao, times(5)).buscarPorCorreo("nadie@empresa.cl");
    }

    // ------------------------------------------------------------------
    // Modificacion (GU-02) y borrado logico (GU-03)
    // ------------------------------------------------------------------

    @Test
    @DisplayName("Modificación: sin clave nueva no se toca el hash guardado y se audita")
    void modificacion_sin_clave_no_actualiza_el_hash() {
        Empleado existente = empleadoValido();
        when(empleadoDao.listarTodos()).thenReturn(List.of(existente));

        servicio.modificarEmpleado(existente, "   ", "admin@empresa.cl");

        verify(empleadoDao).modificar(existente);
        verify(empleadoDao, never()).actualizarClave(anyInt(), anyString());
        verify(auditoria).empleadoModificado("admin@empresa.cl", existente);
    }

    @Test
    @DisplayName("Modificación: con clave nueva se guarda un hash PBKDF2")
    void modificacion_con_clave_nueva_actualiza_el_hash() {
        Empleado existente = empleadoValido();
        when(empleadoDao.listarTodos()).thenReturn(List.of(existente));

        servicio.modificarEmpleado(existente, "nueva-clave");

        ArgumentCaptor<String> nuevoHash = ArgumentCaptor.forClass(String.class);
        verify(empleadoDao).actualizarClave(eq(10), nuevoHash.capture());
        assertThat(nuevoHash.getValue()).startsWith("pbkdf2$");
        assertThat(PasswordUtil.verificar("nueva-clave", nuevoHash.getValue())).isTrue();
    }

    @Test
    @DisplayName("Modificación: una clave nueva de siete caracteres se rechaza")
    void modificacion_con_clave_corta_falla() {
        assertThatThrownBy(() -> servicio.modificarEmpleado(empleadoValido(), "1234567"))
                .isInstanceOf(ExcepcionNegocio.class)
                .hasMessageContaining("nueva clave debe tener al menos 8 caracteres");

        verify(empleadoDao, never()).modificar(any());
    }

    @Test
    @DisplayName("Modificación: sin trabajador seleccionado se rechaza")
    void modificacion_sin_id_falla() {
        Empleado sinId = empleadoValido();
        sinId.setIdEmpleado(0);

        assertThatThrownBy(() -> servicio.modificarEmpleado(sinId, "secreta123"))
                .isInstanceOf(ExcepcionNegocio.class)
                .hasMessageContaining("seleccionar un trabajador");

        verify(empleadoDao, never()).modificar(any());
    }

    @Test
    @DisplayName("Modificación: un id que no existe se rechaza sin escribir ni auditar")
    void modificacion_con_id_inexistente_falla() {
        Empleado fantasma = empleadoValido();
        fantasma.setIdEmpleado(99);
        when(empleadoDao.listarTodos()).thenReturn(List.of(empleadoValido()));

        assertThatThrownBy(() -> servicio.modificarEmpleado(fantasma, "   ", "admin@empresa.cl"))
                .isInstanceOf(ExcepcionNegocio.class)
                .hasMessage("El trabajador indicado no existe.");

        verify(empleadoDao, never()).modificar(any());
        verify(empleadoDao, never()).actualizarClave(anyInt(), anyString());
        verifyNoInteractions(auditoria);
    }

    @Test
    @DisplayName("Eliminación: el borrado es lógico, no físico, y se audita con su actor")
    void eliminacion_cambia_activo_sin_borrar_la_fila() {
        Empleado existente = empleadoValido();
        when(empleadoDao.listarTodos()).thenReturn(List.of(existente));

        servicio.eliminarEmpleado(10, "admin@empresa.cl");

        verify(empleadoDao).cambiarActivo(10, false);
        verify(empleadoDao, never()).cambiarActivo(10, true);
        verify(auditoria).empleadoDesactivado("admin@empresa.cl", 10, "ana@empresa.cl");
        verify(empleadoDao).listarTodos();
        verifyNoMoreInteractions(empleadoDao);
    }

    @Test
    @DisplayName("Eliminación: un id que no existe se rechaza sin desactivar ni auditar")
    void eliminacion_con_id_inexistente_falla() {
        when(empleadoDao.listarTodos()).thenReturn(List.of(empleadoValido()));

        assertThatThrownBy(() -> servicio.eliminarEmpleado(99, "admin@empresa.cl"))
                .isInstanceOf(ExcepcionNegocio.class)
                .hasMessage("El trabajador indicado no existe.");

        verify(empleadoDao, never()).cambiarActivo(anyInt(), anyBoolean());
        verifyNoInteractions(auditoria);
    }

    @Test
    @DisplayName("Reactivación: un id que no existe se rechaza sin activar ni auditar")
    void activacion_con_id_inexistente_falla() {
        when(empleadoDao.listarTodos()).thenReturn(List.of(empleadoValido()));

        assertThatThrownBy(() -> servicio.activarEmpleado(99, "admin@empresa.cl"))
                .isInstanceOf(ExcepcionNegocio.class)
                .hasMessage("El trabajador indicado no existe.");

        verify(empleadoDao, never()).cambiarActivo(anyInt(), anyBoolean());
        verifyNoInteractions(auditoria);
    }

    @Test
    @DisplayName("Reactivacion: activarEmpleado cambia activo a verdadero y audita")
    void activacion_cambia_activo_a_verdadero() {
        Empleado existente = empleadoValido();
        when(empleadoDao.listarTodos()).thenReturn(List.of(existente));

        servicio.activarEmpleado(10);

        verify(empleadoDao).cambiarActivo(10, true);
        verify(empleadoDao).listarTodos();
        verify(auditoria).empleadoReactivado("sistema", 10, "ana@empresa.cl");
        verifyNoMoreInteractions(empleadoDao);
    }

    @Test
    @DisplayName("Auditoría: el actor vacío se reemplaza por sistema")
    void auditoria_usa_sistema_cuando_no_hay_actor() {
        Empleado existente = empleadoValido();
        when(empleadoDao.listarTodos()).thenReturn(List.of(existente));

        servicio.eliminarEmpleado(10, "   ");

        verify(auditoria).empleadoDesactivado("sistema", 10, "ana@empresa.cl");
    }

    // ------------------------------------------------------------------
    // Guardas de administracion (oportunidad 5)
    // ------------------------------------------------------------------

    @Test
    @DisplayName("Guarda: no se puede desactivar al último administrador activo")
    void no_permite_desactivar_al_ultimo_administrador() {
        Empleado unicoAdmin = administrador(10, "admin@empresa.cl");
        Empleado adminInactivo = administrador(11, "otro@empresa.cl");
        adminInactivo.setActivo(false);
        when(empleadoDao.listarTodos()).thenReturn(List.of(unicoAdmin, adminInactivo));

        assertThatThrownBy(() -> servicio.eliminarEmpleado(10, "admin2@empresa.cl"))
                .isInstanceOf(ExcepcionNegocio.class)
                .hasMessage(ServicioUsuarios.MENSAJE_ULTIMO_ADMINISTRADOR);

        verify(empleadoDao, never()).cambiarActivo(anyInt(), anyBoolean());
        verifyNoInteractions(auditoria);
    }

    @Test
    @DisplayName("Guarda: no se puede degradar al último administrador activo")
    void no_permite_degradar_al_ultimo_administrador() {
        Empleado unicoAdmin = administrador(10, "admin@empresa.cl");
        when(empleadoDao.listarTodos()).thenReturn(List.of(unicoAdmin));
        Empleado editado = copia(unicoAdmin);
        editado.setRol("EMPLEADO");

        assertThatThrownBy(() -> servicio.modificarEmpleado(editado, "   ", "admin2@empresa.cl"))
                .isInstanceOf(ExcepcionNegocio.class)
                .hasMessage(ServicioUsuarios.MENSAJE_ULTIMO_ADMINISTRADOR);

        verify(empleadoDao, never()).modificar(any());
        verifyNoInteractions(auditoria);
    }

    @Test
    @DisplayName("Guarda: un administrador no puede quitarse su propio rol")
    void no_permite_quitarse_el_rol() {
        Empleado actual = administrador(10, "admin@empresa.cl");
        when(empleadoDao.listarTodos()).thenReturn(List.of(actual));
        Empleado editado = copia(actual);
        editado.setRol("EMPLEADO");

        assertThatThrownBy(() -> servicio.modificarEmpleado(editado, "   ", "admin@empresa.cl"))
                .isInstanceOf(ExcepcionNegocio.class)
                .hasMessage(ServicioUsuarios.MENSAJE_AUTO_DEGRADACION);

        verify(empleadoDao, never()).modificar(any());
        verifyNoInteractions(auditoria);
    }

    @Test
    @DisplayName("Guarda: un administrador no puede desactivar su propia cuenta")
    void no_permite_desactivarse_a_si_mismo() {
        Empleado actual = administrador(10, "admin@empresa.cl");
        when(empleadoDao.listarTodos()).thenReturn(List.of(actual));
        Empleado editado = copia(actual);
        editado.setActivo(false);

        assertThatThrownBy(() -> servicio.modificarEmpleado(editado, "   ", "admin@empresa.cl"))
                .isInstanceOf(ExcepcionNegocio.class)
                .hasMessage(ServicioUsuarios.MENSAJE_AUTO_DESACTIVACION);

        verify(empleadoDao, never()).modificar(any());
        verifyNoInteractions(auditoria);
    }

    @Test
    @DisplayName("Guarda: tampoco se puede eliminar la propia cuenta")
    void no_permite_eliminar_la_propia_cuenta() {
        Empleado actual = administrador(10, "admin@empresa.cl");
        when(empleadoDao.listarTodos()).thenReturn(List.of(actual));

        assertThatThrownBy(() -> servicio.eliminarEmpleado(10, "admin@empresa.cl"))
                .isInstanceOf(ExcepcionNegocio.class)
                .hasMessage(ServicioUsuarios.MENSAJE_AUTO_DESACTIVACION);

        verify(empleadoDao, never()).cambiarActivo(anyInt(), anyBoolean());
        verifyNoInteractions(auditoria);
    }

    @Test
    @DisplayName("Guarda: se puede desactivar un administrador si queda otro activo")
    void permite_desactivar_administrador_si_queda_otro_activo() {
        Empleado objetivo = administrador(10, "admin1@empresa.cl");
        Empleado otro = administrador(11, "admin2@empresa.cl");
        when(empleadoDao.listarTodos()).thenReturn(List.of(objetivo, otro));

        servicio.eliminarEmpleado(10, "admin2@empresa.cl");

        verify(empleadoDao).cambiarActivo(10, false);
        verify(auditoria).empleadoDesactivado("admin2@empresa.cl", 10, "admin1@empresa.cl");
    }

    @Test
    @DisplayName("Guarda: editar los datos propios sin degradarse sigue permitido")
    void permite_editar_el_perfil_sin_cambiar_rol_ni_estado() {
        Empleado actual = administrador(10, "admin@empresa.cl");
        when(empleadoDao.listarTodos()).thenReturn(List.of(actual));
        Empleado editado = copia(actual);
        editado.setCargo("Jefa de RR. HH.");

        servicio.modificarEmpleado(editado, "   ", "admin@empresa.cl");

        verify(empleadoDao).modificar(editado);
        verify(auditoria).empleadoModificado("admin@empresa.cl", editado);
    }

    // ------------------------------------------------------------------
    // Auditoria de reactivacion y desactivacion desde el formulario
    // ------------------------------------------------------------------

    @Test
    @DisplayName("Reactivación: activarEmpleado registra el evento con su actor")
    void reactivacion_registra_evento() {
        Empleado existente = empleadoValido();
        when(empleadoDao.listarTodos()).thenReturn(List.of(existente));

        servicio.activarEmpleado(10, "admin@empresa.cl");

        verify(empleadoDao).cambiarActivo(10, true);
        verify(auditoria).empleadoReactivado("admin@empresa.cl", 10, "ana@empresa.cl");
    }

    @Test
    @DisplayName("Desactivación desde el formulario: registra EMPLEADO_DESACTIVADO")
    void desactivacion_registra_evento() {
        Empleado actual = empleadoValido();
        when(empleadoDao.listarTodos()).thenReturn(List.of(actual));
        Empleado editado = empleadoValido();
        editado.setActivo(false);

        servicio.modificarEmpleado(editado, "   ", "admin@empresa.cl");

        verify(auditoria).empleadoModificado("admin@empresa.cl", editado);
        verify(auditoria).empleadoDesactivado("admin@empresa.cl", 10, "ana@empresa.cl");
    }

    @Test
    @DisplayName("Reactivación desde el formulario: registra EMPLEADO_REACTIVADO")
    void reactivacion_desde_el_formulario_registra_evento() {
        Empleado actual = empleadoValido();
        actual.setActivo(false);
        when(empleadoDao.listarTodos()).thenReturn(List.of(actual));
        Empleado editado = empleadoValido();
        editado.setActivo(true);

        servicio.modificarEmpleado(editado, "   ", "admin@empresa.cl");

        verify(auditoria).empleadoModificado("admin@empresa.cl", editado);
        verify(auditoria).empleadoReactivado("admin@empresa.cl", 10, "ana@empresa.cl");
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

    /** Administrador activo con id y correo explicitos para las guardas. */
    private static Empleado administrador(int id, String correo) {
        Empleado empleado = empleadoValido();
        empleado.setIdEmpleado(id);
        empleado.setCorreo(correo);
        empleado.setRun("RUN-" + id);
        empleado.setRol(ServicioUsuarios.ROL_ADMINISTRADOR);
        return empleado;
    }

    /** Copia independiente para simular el formulario de edicion. */
    private static Empleado copia(Empleado origen) {
        Empleado copia = new Empleado();
        copia.setIdEmpleado(origen.getIdEmpleado());
        copia.setRun(origen.getRun());
        copia.setNombres(origen.getNombres());
        copia.setApellidos(origen.getApellidos());
        copia.setCorreo(origen.getCorreo());
        copia.setClave(origen.getClave());
        copia.setTelefono(origen.getTelefono());
        copia.setCargo(origen.getCargo());
        copia.setFechaContratacion(origen.getFechaContratacion());
        copia.setIdTurno(origen.getIdTurno());
        copia.setIdArea(origen.getIdArea());
        copia.setRol(origen.getRol());
        copia.setActivo(origen.isActivo());
        return copia;
    }

    /** Reloj de prueba que permite avanzar el tiempo sin dormir. */
    private static final class RelojMutable extends Clock {

        private Instant instante;

        RelojMutable(Instant instante) {
            this.instante = instante;
        }

        void avanzar(Duration duracion) {
            instante = instante.plus(duracion);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zona) {
            return this;
        }

        @Override
        public Instant instant() {
            return instante;
        }
    }
}
