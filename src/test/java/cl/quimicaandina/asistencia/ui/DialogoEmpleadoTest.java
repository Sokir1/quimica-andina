package cl.quimicaandina.asistencia.ui;

import static org.assertj.core.api.Assertions.assertThat;

import javax.swing.JCheckBox;
import javax.swing.JLabel;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Pruebas headless de la sección "Activo" de {@link DialogoEmpleado}.
 *
 * <p>La suite fuerza {@code -Djava.awt.headless=true} y un
 * {@link javax.swing.JDialog} no se puede instanciar sin pantalla; por eso las
 * pruebas ejercitan el mismo componente que el diálogo inserta en el
 * formulario, siempre en el Event Dispatch Thread.</p>
 */
@DisplayName("DialogoEmpleado: checkbox Activo en creación y edición")
class DialogoEmpleadoTest {

    @BeforeAll
    static void prepararEntorno() {
        UiTestSupport.prepararEntorno();
    }

    @Test
    @DisplayName("En creación la casilla queda marcada, deshabilitada y con la nota visible")
    void en_creacion_la_casilla_queda_marcada_y_bloqueada() throws Exception {
        DialogoEmpleado.SeccionActivo seccion =
                UiTestSupport.obtenerEnEdt(DialogoEmpleado.SeccionActivo::new);

        UiTestSupport.enEdt(() -> {
            seccion.chequeo().setSelected(true);
            seccion.configurar(true);
        });

        JCheckBox casilla = seccion.chequeo();
        JLabel nota = seccion.nota();
        assertThat(casilla.isEnabled()).isFalse();
        assertThat(casilla.isSelected()).isTrue();
        assertThat(nota.isVisible()).isTrue();
        assertThat(nota.getText()).isEqualTo(Textos.t("dialogo.empleado.activo.nota"));
        assertThat(nota.getText()).isEqualTo("Los trabajadores nuevos se crean activos");
    }

    @Test
    @DisplayName("En edición la casilla sigue habilitada y la nota no se muestra")
    void en_edicion_la_casilla_sigue_editable() throws Exception {
        DialogoEmpleado.SeccionActivo seccion =
                UiTestSupport.obtenerEnEdt(DialogoEmpleado.SeccionActivo::new);

        UiTestSupport.enEdt(() -> {
            seccion.chequeo().setSelected(false);
            seccion.configurar(false);
        });

        assertThat(seccion.chequeo().isEnabled()).isTrue();
        assertThat(seccion.chequeo().isSelected()).isFalse();
        assertThat(seccion.nota().isVisible()).isFalse();
        assertThat(seccion.nota().getText()).isEqualTo(Textos.t("dialogo.empleado.activo.nota"));
    }
}
