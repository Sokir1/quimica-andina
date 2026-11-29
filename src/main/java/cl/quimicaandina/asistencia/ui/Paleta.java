package cl.quimicaandina.asistencia.ui;

import java.awt.Color;

/**
 * Paleta cromática del sistema de diseño de Química Andina.
 *
 * <p>Centraliza todos los colores visibles de la aplicación y expone una
 * variante clara y otra oscura. Los componentes no deben crear colores
 * literales: piden la paleta activa a {@link Estilo}.</p>
 */
public record Paleta(
        Color primario,
        Color primarioHover,
        Color primarioPresionado,
        Color primarioSuave,
        Color superficie,
        Color superficieAlterna,
        Color fondo,
        Color texto,
        Color textoSecundario,
        Color textoSobrePrimario,
        Color borde,
        Color bordeFuerte,
        Color seleccion,
        Color seleccionTexto,
        ColoresEstado exito,
        ColoresEstado advertencia,
        ColoresEstado naranja,
        ColoresEstado error,
        ColoresEstado info,
        ColoresEstado neutro,
        Color sombra) {

    /** Trío de colores de un estado: fondo de badge, texto y color sólido. */
    public record ColoresEstado(Color fondo, Color texto, Color solido) {
    }

    /** Tema claro, pensado para oficinas con buena iluminación. */
    public static Paleta clara() {
        return new Paleta(
                new Color(0x1D4E89),
                new Color(0x2B64A8),
                new Color(0x163C6A),
                new Color(0xE7F0F9),
                new Color(0xFFFFFF),
                new Color(0xF7FAFD),
                new Color(0xEDF2F8),
                new Color(0x1F2937),
                new Color(0x5F6F82),
                new Color(0xFFFFFF),
                new Color(0xD7E1EB),
                new Color(0xB5C5D6),
                new Color(0xDCEAF8),
                new Color(0x143A5E),
                new ColoresEstado(new Color(0xE5F5EC), new Color(0x12603B), new Color(0x1B7F4B)),
                new ColoresEstado(new Color(0xFEF3C7), new Color(0x7A4300), new Color(0xB45309)),
                new ColoresEstado(new Color(0xFFEDD5), new Color(0x7C2D12), new Color(0xC2410C)),
                new ColoresEstado(new Color(0xFEE2E2), new Color(0x7F1D1D), new Color(0xB91C1C)),
                new ColoresEstado(new Color(0xE7F0F9), new Color(0x12406B), new Color(0x1D4E89)),
                new ColoresEstado(new Color(0xEEF2F6), new Color(0x4B5B6B), new Color(0x64748B)),
                new Color(15, 23, 36, 34));
    }

    /** Tema oscuro, con superficies azuladas y contraste AA sobre fondo. */
    public static Paleta oscura() {
        return new Paleta(
                new Color(0x4C9BE8),
                new Color(0x68B0F0),
                new Color(0x3A82C6),
                new Color(0x17324D),
                new Color(0x1B222C),
                new Color(0x202A36),
                new Color(0x121820),
                new Color(0xE7EDF5),
                new Color(0xA8B5C4),
                new Color(0x0B1520),
                new Color(0x303B49),
                new Color(0x465568),
                new Color(0x23415E),
                new Color(0xEDF6FF),
                new ColoresEstado(new Color(0x123B27), new Color(0xA7F3C7), new Color(0x2F9E64)),
                new ColoresEstado(new Color(0x3F2E0B), new Color(0xFDE68A), new Color(0xD97706)),
                new ColoresEstado(new Color(0x3D220F), new Color(0xFED7AA), new Color(0xEA580C)),
                new ColoresEstado(new Color(0x3F1717), new Color(0xFECACA), new Color(0xDC5A5A)),
                new ColoresEstado(new Color(0x102E3F), new Color(0xBAE6FD), new Color(0x4C9BE8)),
                new ColoresEstado(new Color(0x26313D), new Color(0xB9C5D2), new Color(0x7B8A9B)),
                new Color(0, 0, 0, 120));
    }
}
