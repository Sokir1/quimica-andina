package cl.quimicaandina.asistencia.servicio;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import cl.quimicaandina.asistencia.dao.AuditoriaDao;
import cl.quimicaandina.asistencia.modelo.Empleado;
import cl.quimicaandina.asistencia.modelo.EventoAuditoria;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * Pruebas de {@link ServicioAuditoria}: acciones registradas, recorte de
 * columnas y tolerancia a fallos de persistencia.
 */
@DisplayName("ServicioAuditoria: eventos, recorte y mejor esfuerzo")
class ServicioAuditoriaTest {

    private AuditoriaDao auditoriaDao;
    private ServicioAuditoria servicio;

    @BeforeEach
    void prepararServicio() {
        auditoriaDao = mock(AuditoriaDao.class);
        servicio = new ServicioAuditoria(auditoriaDao);
    }

    @Test
    @DisplayName("Login exitoso registra actor, acción y rol")
    void login_exitoso_registra_el_evento() {
        servicio.loginExitoso("ana@empresa.cl", "ADMINISTRADOR");

        EventoAuditoria evento = capturarEvento();
        assertThat(evento.actor()).isEqualTo("ana@empresa.cl");
        assertThat(evento.accion()).isEqualTo(ServicioAuditoria.ACCION_LOGIN_EXITOSO);
        assertThat(evento.detalle()).contains("ADMINISTRADOR");
    }

    @Test
    @DisplayName("Login fallido registra el motivo en auditoría")
    void login_fallido_registra_el_motivo() {
        servicio.loginFallido("nadie@empresa.cl", "Credenciales invalidas");

        EventoAuditoria evento = capturarEvento();
        assertThat(evento.actor()).isEqualTo("nadie@empresa.cl");
        assertThat(evento.accion()).isEqualTo(ServicioAuditoria.ACCION_LOGIN_FALLIDO);
        assertThat(evento.detalle()).isEqualTo("Credenciales invalidas");
    }

    @Test
    @DisplayName("Alta y modificación guardan el turno y el área en el detalle")
    void mutaciones_de_empleado_incluyen_turno_y_area() {
        Empleado empleado = empleadoValido();

        servicio.empleadoCreado("admin@empresa.cl", empleado);
        servicio.empleadoModificado("admin@empresa.cl", empleado);

        ArgumentCaptor<EventoAuditoria> captor = ArgumentCaptor.forClass(EventoAuditoria.class);
        verify(auditoriaDao, org.mockito.Mockito.times(2)).registrar(captor.capture());

        assertThat(captor.getAllValues())
                .extracting(EventoAuditoria::accion)
                .containsExactly(ServicioAuditoria.ACCION_EMPLEADO_CREADO,
                        ServicioAuditoria.ACCION_EMPLEADO_MODIFICADO);
        assertThat(captor.getAllValues())
                .allSatisfy(evento -> assertThat(evento.detalle())
                        .contains("turno=2")
                        .contains("area=1")
                        .doesNotContain("clave"));
    }

    @Test
    @DisplayName("Una desactivación registra el id y el correo del trabajador")
    void desactivacion_registra_id_y_correo() {
        servicio.empleadoDesactivado("admin@empresa.cl", 7, "persona@empresa.cl");

        EventoAuditoria evento = capturarEvento();
        assertThat(evento.accion()).isEqualTo(ServicioAuditoria.ACCION_EMPLEADO_DESACTIVADO);
        assertThat(evento.detalle()).isEqualTo("id=7; correo=persona@empresa.cl");
    }

    @Test
    @DisplayName("Una reactivación registra el id y el correo del trabajador")
    void reactivacion_registra_id_y_correo() {
        servicio.empleadoReactivado("admin@empresa.cl", 7, "persona@empresa.cl");

        EventoAuditoria evento = capturarEvento();
        assertThat(evento.accion()).isEqualTo(ServicioAuditoria.ACCION_EMPLEADO_REACTIVADO);
        assertThat(evento.detalle()).isEqualTo("id=7; correo=persona@empresa.cl");
    }

    @Test
    @DisplayName("El actor vacío se reemplaza por sistema y los textos se recortan")
    void recorta_actor_accion_y_detalle() {
        servicio.registrar("   ", "A".repeat(80), "D".repeat(600));

        EventoAuditoria evento = capturarEvento();
        assertThat(evento.actor()).isEqualTo("sistema");
        assertThat(evento.accion()).hasSize(60);
        assertThat(evento.detalle()).hasSize(500);
    }

    @Test
    @DisplayName("Un fallo del DAO no rompe la operación de negocio")
    void un_fallo_del_dao_no_se_propaga() {
        doThrow(new RuntimeException("sin tabla de auditoría"))
                .when(auditoriaDao).registrar(any());

        assertThatCode(() -> servicio.loginExitoso("ana@empresa.cl", "EMPLEADO"))
                .doesNotThrowAnyException();
    }

    private EventoAuditoria capturarEvento() {
        ArgumentCaptor<EventoAuditoria> captor = ArgumentCaptor.forClass(EventoAuditoria.class);
        verify(auditoriaDao).registrar(captor.capture());
        return captor.getValue();
    }

    private static Empleado empleadoValido() {
        Empleado empleado = new Empleado();
        empleado.setIdEmpleado(10);
        empleado.setRun("12.345.678-9");
        empleado.setNombres("Ana");
        empleado.setApellidos("Perez");
        empleado.setCorreo("ana@empresa.cl");
        empleado.setIdArea(1);
        empleado.setIdTurno(2);
        empleado.setRol("EMPLEADO");
        return empleado;
    }
}
