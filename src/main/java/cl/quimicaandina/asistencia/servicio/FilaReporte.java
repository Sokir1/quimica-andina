package cl.quimicaandina.asistencia.servicio;

/**
 * Fila tipada de un reporte.
 *
 * <p>La vista Swing necesita arreglos de objetos para llenar un {@code JTable};
 * esta interfaz mantiene ese detalle de presentación fuera de los servicios y
 * permite que cada reporte tenga un tipo propio en vez de filas genéricas.</p>
 */
public interface FilaReporte {

    /** Valores de la fila en el mismo orden que las columnas del reporte. */
    Object[] aFila();
}
