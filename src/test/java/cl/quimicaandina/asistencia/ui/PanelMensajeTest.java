package cl.quimicaandina.asistencia.ui;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.Color;
import java.awt.image.BufferedImage;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Pruebas headless de {@link PanelMensaje}: visibilidad, tipo semántico,
 * escapado del HTML y pintado del banner.
 */
@DisplayName("PanelMensaje: visibilidad, escapado y pintado")
class PanelMensajeTest {

    @BeforeAll
    static void prepararEntorno() {
        UiTestSupport.prepararEntorno();
    }

    @Test
    @DisplayName("El panel arranca oculto y mostrar/ocultar cambia su visibilidad")
    void mostrar_y_ocultar_cambian_la_visibilidad() throws Exception {
        PanelMensaje panel = UiTestSupport.obtenerEnEdt(PanelMensaje::new);

        assertThat(panel.isVisible()).isFalse();

        UiTestSupport.enEdt(() -> panel.mostrar(PanelMensaje.Tipo.EXITO, "Listo", "Todo salió bien."));

        assertThat(panel.isVisible()).isTrue();
        assertThat(panel.tipoActual()).isEqualTo(PanelMensaje.Tipo.EXITO);
        assertThat(panel.tituloMostrado()).isEqualTo("Listo");
        assertThat(panel.getAccessibleContext().getAccessibleName()).isEqualTo("Listo");
        assertThat(panel.getAccessibleContext().getAccessibleDescription())
                .isEqualTo("Todo salió bien.");

        UiTestSupport.enEdt(panel::ocultar);

        assertThat(panel.isVisible()).isFalse();
    }

    @Test
    @DisplayName("El detalle se escapa como HTML para no inyectar marcado")
    void el_detalle_se_escapa_como_html() throws Exception {
        PanelMensaje panel = UiTestSupport.obtenerEnEdt(PanelMensaje::new);

        UiTestSupport.enEdt(() -> panel.mostrar(PanelMensaje.Tipo.ERROR,
                "Error <grave>", "Revisá <b>esto</b> & \"aquello\"\nsegunda línea"));

        assertThat(panel.detalleMostrado())
                .contains("&lt;b&gt;esto&lt;/b&gt;")
                .contains("&amp;")
                .contains("<br>")
                .doesNotContain("<b>esto</b>");
        assertThat(panel.tituloMostrado()).isEqualTo("Error <grave>");
    }

    @Test
    @DisplayName("El banner se pinta con el color de fondo del tipo de mensaje")
    void el_banner_se_pinta_con_el_color_del_tipo() throws Exception {
        PanelMensaje panel = UiTestSupport.obtenerEnEdt(PanelMensaje::new);
        UiTestSupport.enEdt(() -> panel.mostrar(PanelMensaje.Tipo.ADVERTENCIA,
                "Aviso", "Revisá los datos."));

        BufferedImage imagen = UiTestSupport.pintar(panel, 420, 74);

        Color esperado = Estilo.paleta().advertencia().fondo();
        assertThat(new Color(imagen.getRGB(6, 36))).isEqualTo(esperado);
    }
}
