package cl.quimicaandina.asistencia.ui;

import static org.assertj.core.api.Assertions.assertThat;

import cl.quimicaandina.asistencia.modelo.Empleado;
import javax.swing.JCheckBox;
import javax.swing.JLabel;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Pruebas headless del modo "Activo" de {@link DialogoEmpleado}.
 *
 * <p>La suite fuerza {@code -Djava.awt.headless=true} y un
 * {@link javax.swing.JDialog} no se puede instanciar sin pantalla; por eso las
 * pruebas ejercitan el mismo método de cableado ({@code aplicarModoActivo}) y
 * la misma regla de construcción ({@code activoParaGuardar}) que invoca el
 * diálogo, siempre en el Event Dispatch Thread.</p>
 */
@DisplayName("DialogoEmpleado: checkbox Activo en creación y edición")
class DialogoEmpleadoTest {

    @BeforeAll
    static void prepararEntorno() {
        UiTestSupport.prepararEntorno();
    }

    @Test
    @DisplayName("En creación (original=null) la casilla queda marcada, bloqueada y con nota accesible")
    void en_creacion_la_casilla_queda_marcada_y_bloqueada() throws Exception {
        DialogoEmpleado.SeccionActivo seccion =
                UiTestSupport.obtenerEnEdt(DialogoEmpleado.SeccionActivo::new);

        UiTestSupport.enEdt(() -> {
            DialogoEmpleado.aplicarModoActivo(seccion, null);
            // Simula limpiarErrores() -> configurarAccesibilidad() tras un error de validación.
            seccion.actualizarAccesibilidad();
        });

        JCheckBox casilla = seccion.chequeo();
        JLabel nota = seccion.nota();
        assertThat(casilla.isEnabled()).isFalse();
        assertThat(casilla.isSelected()).isTrue();
        assertThat(nota.isVisible()).isTrue();
        assertThat(nota.getLabelFor()).isSameAs(casilla);
        assertThat(nota.getText()).isEqualTo(Textos.t("dialogo.empleado.activo.nota"));
        assertThat(nota.getText()).isEqualTo("Los trabajadores nuevos se crean activos");
        assertThat(casilla.getAccessibleContext().getAccessibleDescription())
                .contains(Textos.t("dialogo.empleado.activo.nota"));
    }

    @Test
    @DisplayName("En edición (original!=null) la casilla respeta el estado guardado y oculta la nota")
    void en_edicion_la_casilla_sigue_editable() throws Exception {
        DialogoEmpleado.SeccionActivo seccion =
                UiTestSupport.obtenerEnEdt(DialogoEmpleado.SeccionActivo::new);
        Empleado inactivo = new Empleado();
        inactivo.setActivo(false);

        UiTestSupport.enEdt(() -> DialogoEmpleado.aplicarModoActivo(seccion, inactivo));

        assertThat(seccion.chequeo().isEnabled()).isTrue();
        assertThat(seccion.chequeo().isSelected()).isFalse();
        assertThat(seccion.nota().isVisible()).isFalse();
        assertThat(seccion.chequeo().getAccessibleContext().getAccessibleDescription())
                .isEqualTo(Textos.t("dialogo.accesible.activo"));
    }

    @Test
    @DisplayName("El alta conserva activo=true incluso si la casilla llegara desmarcada")
    void el_alta_siempre_conserva_activo_true() {
        assertThat(DialogoEmpleado.activoParaGuardar(true, true)).isTrue();
        assertThat(DialogoEmpleado.activoParaGuardar(true, false)).isTrue();
        assertThat(DialogoEmpleado.activoParaGuardar(false, true)).isTrue();
        assertThat(DialogoEmpleado.activoParaGuardar(false, false)).isFalse();
    }
}
