package cl.quimicaandina.asistencia.servicio;

import cl.quimicaandina.asistencia.modelo.ResultadoTabla;
import java.util.List;

/**
 * Resultado de un reporte con columnas visibles y filas de un tipo concreto.
 *
 * @param columnas encabezados que se muestran en la tabla
 * @param filas filas tipadas del reporte; puede estar vacía
 * @param <T> tipo de fila del reporte
 */
public record ReporteTabla<T extends FilaReporte>(String[] columnas, List<T> filas) {

    public ReporteTabla {
        columnas = columnas.clone();
        filas = List.copyOf(filas);
    }

    @Override
    public String[] columnas() {
        return columnas.clone();
    }

    /** Adapta el resultado tipado al formato genérico que consume la vista. */
    public ResultadoTabla aResultadoTabla() {
        List<Object[]> crudas = filas.stream().map(FilaReporte::aFila).toList();
        return new ResultadoTabla(columnas.clone(), crudas);
    }
}
