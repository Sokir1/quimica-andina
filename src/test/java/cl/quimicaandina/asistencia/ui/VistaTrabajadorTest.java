package cl.quimicaandina.asistencia.ui;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import cl.quimicaandina.asistencia.dao.RegistroDao;
import cl.quimicaandina.asistencia.modelo.RegistroAsistencia;
import cl.quimicaandina.asistencia.servicio.ExcepcionNegocio;
import cl.quimicaandina.asistencia.servicio.ServicioAsistencia;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Pruebas headless de {@link VistaTrabajador}: estado del día, marcaciones
 * asincrónicas y retroalimentación en el panel de mensajes.
 */
@DisplayName("VistaTrabajador: estado del dia y marcacion asincrona")
class VistaTrabajadorTest {

    private VistaTrabajador vista;

    @BeforeAll
    static void prepararEntorno() {
        UiTestSupport.prepararEntorno();
    }

    @AfterEach
    void detenerReloj() throws Exception {
        if (vista != null) {
            UiTestSupport.enEdt(vista::removeNotify);
        }
    }

    @Test
    @DisplayName("El panel de demostracion muestra entrada, salida y badges sin base de datos")
    void panel_de_demostracion_muestra_el_estado_completo() throws Exception {
        vista = (VistaTrabajador) UiTestSupport.obtenerEnEdt(VistaTrabajador::crearDemo);

        assertThat(vista.getValorEntrada().getText()).isEqualTo("08:54:12");
        assertThat(vista.getValorSalida().getText()).isEqualTo("17:41:03");
        assertThat(vista.getBadgeEntrada().getText()).isEqualTo("PUNTUAL");
        assertThat(vista.getBadgeSalida().getText()).isEqualTo("NORMAL");
        assertThat(vista.getTextoEstado().getText())
                .isEqualTo(Textos.t("trabajador.estado.jornadaCompleta"));
        assertThat(vista.getPanelMensaje().isVisible()).isFalse();
    }

    @Test
    @DisplayName("La carga inicial del estado consulta el DAO fuera del EDT")
    void carga_inicial_del_estado_corre_fuera_del_edt() throws Exception {
        RegistroDao dao = mock(RegistroDao.class);
        ServicioAsistencia servicio = mock(ServicioAsistencia.class);
        AtomicReference<Thread> hiloConsulta = new AtomicReference<>();
        CountDownLatch consulta = new CountDownLatch(1);
        RegistroAsistencia registro = registroDeEjemplo();
        when(dao.buscarPorEmpleadoYFecha(anyInt(), any(LocalDate.class))).thenAnswer(invocacion -> {
            hiloConsulta.set(Thread.currentThread());
            consulta.countDown();
            return registro;
        });

        vista = crearVista(servicio, dao);

        assertThat(consulta.await(5, TimeUnit.SECONDS)).isTrue();
        UiTestSupport.esperarHasta("hora de entrada visible",
                () -> "08:54:12".equals(vista.getValorEntrada().getText()));
        assertThat(hiloConsulta.get())
                .isNotSameAs(Thread.currentThread())
                .isNotSameAs(UiTestSupport.obtenerEnEdt(Thread::currentThread));
        assertThat(vista.getValorSalida().getText()).isEqualTo("17:41:03");
        assertThat(vista.getBadgeEntrada().getText()).isEqualTo("PUNTUAL");
        assertThat(vista.getBadgeSalida().getText()).isEqualTo("NORMAL");
        assertThat(vista.getTextoEstado().getText())
                .isEqualTo(Textos.t("trabajador.estado.jornadaCompleta"));
    }

    @Test
    @DisplayName("Marcar entrada deshabilita botones, corre fuera del EDT y confirma")
    void marcar_entrada_confirma_y_deshabilita_botones() throws Exception {
        RegistroDao dao = mock(RegistroDao.class);
        ServicioAsistencia servicio = mock(ServicioAsistencia.class);
        when(dao.buscarPorEmpleadoYFecha(anyInt(), any(LocalDate.class))).thenReturn(null);
        AtomicReference<Thread> hiloMarcacion = new AtomicReference<>();
        CountDownLatch marcacionIniciada = new CountDownLatch(1);
        CountDownLatch liberarMarcacion = new CountDownLatch(1);
        when(servicio.marcarEntrada(1)).thenAnswer(invocacion -> {
            hiloMarcacion.set(Thread.currentThread());
            marcacionIniciada.countDown();
            if (!liberarMarcacion.await(5, TimeUnit.SECONDS)) {
                throw new IllegalStateException("La prueba no liberó la marcación a tiempo.");
            }
            return "Entrada registrada el 2026-11-30 a las 08:54:12. Estado de entrada: PUNTUAL.";
        });

        vista = crearVista(servicio, dao);

        UiTestSupport.enEdt(() -> {
            vista.getBotonEntrada().doClick();
            assertThat(vista.getBotonEntrada().isEnabled()).isFalse();
            assertThat(vista.getBotonSalida().isEnabled()).isFalse();
            assertThat(vista.getPanelMensaje().tipoActual()).isEqualTo(PanelMensaje.Tipo.INFO);
        });

        assertThat(marcacionIniciada.await(5, TimeUnit.SECONDS)).isTrue();
        liberarMarcacion.countDown();
        UiTestSupport.esperarHasta("confirmacion visible", () -> vista.getPanelMensaje().isVisible()
                && vista.getPanelMensaje().tipoActual() == PanelMensaje.Tipo.EXITO);

        assertThat(vista.getPanelMensaje().detalleMostrado()).contains("Entrada registrada");
        assertThat(hiloMarcacion.get())
                .isNotSameAs(Thread.currentThread())
                .isNotSameAs(UiTestSupport.obtenerEnEdt(Thread::currentThread));
        assertThat(vista.getBotonEntrada().isEnabled()).isTrue();
        assertThat(vista.getBotonSalida().isEnabled()).isTrue();
        verify(servicio).marcarEntrada(1);
    }

    @Test
    @DisplayName("Una marcacion rechazada muestra el error de negocio y restaura los botones")
    void marcacion_rechazada_muestra_error_y_restaura_botones() throws Exception {
        RegistroDao dao = mock(RegistroDao.class);
        ServicioAsistencia servicio = mock(ServicioAsistencia.class);
        when(dao.buscarPorEmpleadoYFecha(anyInt(), any(LocalDate.class))).thenReturn(null);
        when(servicio.marcarEntrada(1)).thenThrow(new ExcepcionNegocio(
                "V4: No se puede marcar la entrada un fin de semana. La jornada es de lunes a viernes."));

        vista = crearVista(servicio, dao);

        UiTestSupport.enEdt(() -> vista.getBotonEntrada().doClick());

        UiTestSupport.esperarHasta("error visible", () -> vista.getPanelMensaje().isVisible()
                && vista.getPanelMensaje().tipoActual() == PanelMensaje.Tipo.ERROR);
        assertThat(vista.getPanelMensaje().tituloMostrado())
                .isEqualTo(Textos.t("trabajador.error.titulo"));
        assertThat(vista.getPanelMensaje().detalleMostrado())
                .contains("No se puede marcar la entrada un fin de semana");
        assertThat(vista.getBotonEntrada().isEnabled()).isTrue();
        assertThat(vista.getBotonSalida().isEnabled()).isTrue();
    }

    private VistaTrabajador crearVista(ServicioAsistencia servicio, RegistroDao dao) throws Exception {
        return UiTestSupport.obtenerEnEdt(() -> new VistaTrabajador(DatosDemo.empleado(),
                () -> {
                }, () -> {
                }, false, servicio, dao));
    }

    private static RegistroAsistencia registroDeEjemplo() {
        RegistroAsistencia registro = new RegistroAsistencia();
        registro.setIdRegistro(10);
        registro.setIdEmpleado(1);
        registro.setFecha(LocalDate.now());
        registro.setHoraEntrada(LocalTime.of(8, 54, 12));
        registro.setHoraSalida(LocalTime.of(17, 41, 3));
        registro.setEstadoEntrada("PUNTUAL");
        registro.setEstadoSalida("NORMAL");
        return registro;
    }
}
