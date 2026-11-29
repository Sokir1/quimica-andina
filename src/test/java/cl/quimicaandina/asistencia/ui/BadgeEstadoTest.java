package cl.quimicaandina.asistencia.ui;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.Color;
import java.awt.image.BufferedImage;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Pruebas headless de {@link BadgeEstado}: texto accesible, colores por estado
 * y pintado sobre una imagen sin abrir ventanas.
 */
@DisplayName("BadgeEstado: texto, accesibilidad y colores por estado")
class BadgeEstadoTest {

    @BeforeAll
    static void prepararEntorno() {
        UiTestSupport.prepararEntorno();
    }

    @Test
    @DisplayName("El estado PUNTUAL usa el color de exito y anuncia el estado")
    void estado_puntual_usa_color_de_exito() throws Exception {
        BadgeEstado badge = UiTestSupport.obtenerEnEdt(() -> new BadgeEstado("PUNTUAL"));

        assertThat(badge.getText()).isEqualTo("PUNTUAL");
        assertThat(badge.getAccessibleContext().getAccessibleName())
                .isEqualTo(Textos.t("comun.estado.accesible", "PUNTUAL"));
        assertThat(badge.getAccessibleContext().getAccessibleDescription())
                .isEqualTo(Textos.t("comun.estado.accesible.descripcion", "PUNTUAL"));

        BufferedImage imagen = UiTestSupport.pintar(badge, 120, 28);
        Color esperado = Estilo.coloresEstado("PUNTUAL")[0];
        assertThat(new Color(imagen.getRGB(6, 14))).isEqualTo(esperado);
    }

    @Test
    @DisplayName("Configurar un estado nuevo actualiza texto y color de fondo")
    void configurar_actualiza_texto_y_color() throws Exception {
        BadgeEstado badge = UiTestSupport.obtenerEnEdt(() -> new BadgeEstado("PUNTUAL"));

        UiTestSupport.enEdt(() -> badge.configurar("ATRASADA"));

        assertThat(badge.getText()).isEqualTo("ATRASADA");
        Color esperado = Estilo.coloresEstado("ATRASADA")[0];
        BufferedImage imagen = UiTestSupport.pintar(badge, 120, 28);
        assertThat(new Color(imagen.getRGB(6, 14))).isEqualTo(esperado);
        assertThat(badge.getForeground()).isEqualTo(Estilo.coloresEstado("ATRASADA")[1]);
    }

    @Test
    @DisplayName("Un estado nulo o desconocido se muestra como sin dato con color neutro")
    void estado_nulo_o_desconocido_usa_color_neutro() throws Exception {
        BadgeEstado badge = UiTestSupport.obtenerEnEdt(() -> new BadgeEstado(null));

        assertThat(badge.getText()).isEqualTo(Textos.t("comun.sinDato"));
        assertThat(badge.getForeground()).isEqualTo(Estilo.paleta().neutro().texto());

        UiTestSupport.enEdt(() -> badge.configurar("ESTADO_QUE_NO_EXISTE"));

        assertThat(badge.getText()).isEqualTo("ESTADO_QUE_NO_EXISTE");
        assertThat(badge.getForeground()).isEqualTo(Estilo.paleta().neutro().texto());
    }
}
