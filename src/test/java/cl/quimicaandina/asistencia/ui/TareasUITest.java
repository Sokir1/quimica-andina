package cl.quimicaandina.asistencia.ui;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.Cursor;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.JButton;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Pruebas del contrato de {@link TareasUI}: el trabajo pesado corre fuera del
 * EDT, los callbacks vuelven al EDT y los controles se restauran siempre.
 */
@DisplayName("TareasUI: trabajo asincrono y restauracion de la interfaz")
class TareasUITest {

    @BeforeAll
    static void prepararEntorno() {
        UiTestSupport.prepararEntorno();
    }

    @Test
    @DisplayName("La tarea corre fuera del EDT y el exito vuelve al EDT")
    void tarea_corre_fuera_del_edt_y_el_exito_vuelve_al_edt() throws Exception {
        JPanel panel = new JPanel();
        JButton boton = new JButton("Guardar");
        AtomicReference<Thread> hiloTarea = new AtomicReference<>();
        AtomicBoolean exitoEnEdt = new AtomicBoolean();
        AtomicReference<Throwable> falloInesperado = new AtomicReference<>();
        CountDownLatch terminado = new CountDownLatch(1);

        UiTestSupport.enEdt(() -> TareasUI.ejecutar(panel,
                () -> {
                    hiloTarea.set(Thread.currentThread());
                    return "resultado";
                },
                resultado -> {
                    exitoEnEdt.set(SwingUtilities.isEventDispatchThread());
                    if (!"resultado".equals(resultado)) {
                        falloInesperado.set(new AssertionError("Resultado inesperado: " + resultado));
                    }
                    terminado.countDown();
                },
                error -> {
                    falloInesperado.set(error);
                    terminado.countDown();
                },
                boton));

        assertThat(UiTestSupport.obtenerEnEdt(boton::isEnabled))
                .as("el botón debe quedar deshabilitado mientras corre la tarea")
                .isFalse();
        assertThat(UiTestSupport.obtenerEnEdt(() -> panel.getCursor().getType()))
                .isEqualTo(Cursor.WAIT_CURSOR);

        assertThat(terminado.await(5, TimeUnit.SECONDS)).isTrue();
        assertThat(falloInesperado.get()).isNull();
        assertThat(hiloTarea.get())
                .as("la tarea no debe ejecutarse en el Event Dispatch Thread")
                .isNotSameAs(Thread.currentThread());
        assertThat(exitoEnEdt).isTrue();
        assertThat(UiTestSupport.obtenerEnEdt(boton::isEnabled)).isTrue();
        assertThat(UiTestSupport.obtenerEnEdt(() -> panel.getCursor().getType()))
                .isNotEqualTo(Cursor.WAIT_CURSOR);
    }

    @Test
    @DisplayName("Dos tareas sobre la misma vista no restauran controles antes de tiempo")
    void dos_tareas_comparten_vista_sin_restaurar_antes_de_tiempo() throws Exception {
        JPanel panel = new JPanel();
        JButton boton = new JButton("Guardar");
        CountDownLatch inicioA = new CountDownLatch(1);
        CountDownLatch inicioB = new CountDownLatch(1);
        CountDownLatch liberarA = new CountDownLatch(1);
        CountDownLatch liberarB = new CountDownLatch(1);
        CountDownLatch exitoA = new CountDownLatch(1);
        CountDownLatch exitoB = new CountDownLatch(1);

        UiTestSupport.enEdt(() -> TareasUI.ejecutar(panel,
                () -> {
                    inicioA.countDown();
                    if (!liberarA.await(5, TimeUnit.SECONDS)) {
                        throw new IllegalStateException("La prueba no liberó la tarea A.");
                    }
                    return "A";
                },
                resultado -> exitoA.countDown(),
                error -> exitoA.countDown(),
                boton));
        assertThat(inicioA.await(5, TimeUnit.SECONDS)).isTrue();

        UiTestSupport.enEdt(() -> TareasUI.ejecutar(panel,
                () -> {
                    inicioB.countDown();
                    if (!liberarB.await(5, TimeUnit.SECONDS)) {
                        throw new IllegalStateException("La prueba no liberó la tarea B.");
                    }
                    return "B";
                },
                resultado -> exitoB.countDown(),
                error -> exitoB.countDown(),
                boton));
        assertThat(inicioB.await(5, TimeUnit.SECONDS)).isTrue();

        liberarB.countDown();
        assertThat(exitoB.await(5, TimeUnit.SECONDS)).isTrue();
        assertThat(UiTestSupport.obtenerEnEdt(boton::isEnabled))
                .as("la tarea A sigue en curso y el botón debe seguir deshabilitado")
                .isFalse();
        assertThat(UiTestSupport.obtenerEnEdt(() -> panel.getCursor().getType()))
                .isEqualTo(Cursor.WAIT_CURSOR);

        liberarA.countDown();
        assertThat(exitoA.await(5, TimeUnit.SECONDS)).isTrue();
        assertThat(UiTestSupport.obtenerEnEdt(boton::isEnabled)).isTrue();
        assertThat(UiTestSupport.obtenerEnEdt(() -> panel.getCursor().getType()))
                .isNotEqualTo(Cursor.WAIT_CURSOR);
    }

    @Test
    @DisplayName("Un fallo deshabilita y restaura el control, y entrega la causa al EDT")
    void fallo_restaura_el_control_y_entrega_la_causa() throws Exception {
        JPanel panel = new JPanel();
        JButton boton = new JButton("Guardar");
        AtomicBoolean errorEnEdt = new AtomicBoolean();
        AtomicReference<Throwable> causa = new AtomicReference<>();
        CountDownLatch terminado = new CountDownLatch(1);

        UiTestSupport.enEdt(() -> TareasUI.ejecutar(panel,
                () -> {
                    throw new IllegalStateException("fallo simulado");
                },
                resultado -> terminado.countDown(),
                error -> {
                    errorEnEdt.set(SwingUtilities.isEventDispatchThread());
                    causa.set(error);
                    terminado.countDown();
                },
                boton));

        assertThat(UiTestSupport.obtenerEnEdt(boton::isEnabled)).isFalse();
        assertThat(terminado.await(5, TimeUnit.SECONDS)).isTrue();
        assertThat(errorEnEdt).isTrue();
        assertThat(causa.get())
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("fallo simulado");
        assertThat(UiTestSupport.obtenerEnEdt(boton::isEnabled)).isTrue();
    }
}
