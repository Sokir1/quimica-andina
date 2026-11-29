package cl.quimicaandina.asistencia.ui;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import cl.quimicaandina.asistencia.modelo.Empleado;
import cl.quimicaandina.asistencia.servicio.ExcepcionNegocio;
import cl.quimicaandina.asistencia.servicio.ServicioUsuarios;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Pruebas headless de {@link VistaLogin}: validación local, estado de carga y
 * transición a la ventana siguiente sin construir ninguna ventana real.
 */
@DisplayName("VistaLogin: validacion y autenticacion asincrona")
class VistaLoginTest {

    @BeforeAll
    static void prepararEntorno() {
        UiTestSupport.prepararEntorno();
    }

    @Test
    @DisplayName("Los campos vacios muestran error y no invocan al servicio")
    void campos_vacios_muestran_error_sin_llamar_al_servicio() throws Exception {
        ServicioUsuarios servicio = mock(ServicioUsuarios.class);
        VistaLogin vista = crearVista(empleado -> {
        }, servicio);

        UiTestSupport.enEdt(() -> vista.getBotonEntrar().doClick());

        assertThat(vista.getMensajeError().tieneMensaje()).isTrue();
        assertThat(vista.getMensajeError().getText())
                .isEqualTo(Textos.t("login.error.correo.vacio"));
        assertThat(vista.getBotonEntrar().isEnabled()).isTrue();
        verifyNoInteractions(servicio);
    }

    @Test
    @DisplayName("El login valido corre fuera del EDT, deshabilita el boton y navega")
    void login_valido_corre_fuera_del_edt_y_entrega_el_empleado() throws Exception {
        Empleado esperado = DatosDemo.empleado();
        ServicioUsuarios servicio = mock(ServicioUsuarios.class);
        CountDownLatch tareaIniciada = new CountDownLatch(1);
        CountDownLatch liberarTarea = new CountDownLatch(1);
        CountDownLatch navegacion = new CountDownLatch(1);
        AtomicReference<Thread> hiloAutenticacion = new AtomicReference<>();
        AtomicReference<Empleado> autenticado = new AtomicReference<>();
        when(servicio.autenticar("camila@quimicaandina.cl", "secreta123")).thenAnswer(invocacion -> {
            hiloAutenticacion.set(Thread.currentThread());
            tareaIniciada.countDown();
            if (!liberarTarea.await(5, TimeUnit.SECONDS)) {
                throw new IllegalStateException("La prueba no liberó la tarea a tiempo.");
            }
            return esperado;
        });

        VistaLogin vista = crearVista(empleado -> {
            autenticado.set(empleado);
            navegacion.countDown();
        }, servicio);

        UiTestSupport.enEdt(() -> {
            vista.getCampoCorreo().setText("camila@quimicaandina.cl");
            vista.getCampoClave().setText("secreta123");
            vista.getBotonEntrar().doClick();
            assertThat(vista.getBotonEntrar().isEnabled()).isFalse();
            assertThat(vista.getProgreso().isVisible()).isTrue();
            assertThat(vista.getMensajeError().tieneMensaje()).isFalse();
        });

        assertThat(tareaIniciada.await(5, TimeUnit.SECONDS)).isTrue();
        liberarTarea.countDown();
        assertThat(navegacion.await(5, TimeUnit.SECONDS)).isTrue();

        assertThat(autenticado.get()).isSameAs(esperado);
        assertThat(hiloAutenticacion.get())
                .isNotSameAs(Thread.currentThread())
                .isNotSameAs(UiTestSupport.obtenerEnEdt(Thread::currentThread));
        UiTestSupport.esperarHasta("botón habilitado", vista.getBotonEntrar()::isEnabled);
        assertThat(vista.getBotonEntrar().getText()).isEqualTo(Textos.t("login.boton.entrar"));
        assertThat(vista.getProgreso().isVisible()).isFalse();
        verify(servicio).autenticar("camila@quimicaandina.cl", "secreta123");
    }

    @Test
    @DisplayName("Un login rechazado muestra el mensaje de negocio y restaura el formulario")
    void login_rechazado_muestra_error_y_restaura_el_formulario() throws Exception {
        ServicioUsuarios servicio = mock(ServicioUsuarios.class);
        CountDownLatch intento = new CountDownLatch(1);
        when(servicio.autenticar("camila@quimicaandina.cl", "mala"))
                .thenAnswer(invocacion -> {
                    intento.countDown();
                    throw new ExcepcionNegocio("V7: La clave es incorrecta.");
                });

        VistaLogin vista = crearVista(empleado -> {
        }, servicio);

        UiTestSupport.enEdt(() -> {
            vista.getCampoCorreo().setText("camila@quimicaandina.cl");
            vista.getCampoClave().setText("mala");
            vista.getBotonEntrar().doClick();
        });

        assertThat(intento.await(5, TimeUnit.SECONDS)).isTrue();
        UiTestSupport.esperarHasta("mensaje de error visible", vista.getMensajeError()::tieneMensaje);
        assertThat(vista.getMensajeError().getText())
                .isEqualTo("La clave es incorrecta.");
        UiTestSupport.esperarHasta("botón habilitado", vista.getBotonEntrar()::isEnabled);
        assertThat(vista.getProgreso().isVisible()).isFalse();
    }

    private static VistaLogin crearVista(VistaLogin.AlIngresar alIngresar, ServicioUsuarios servicio)
            throws Exception {
        return UiTestSupport.obtenerEnEdt(
                () -> new VistaLogin(alIngresar, () -> {
                }, servicio));
    }
}
