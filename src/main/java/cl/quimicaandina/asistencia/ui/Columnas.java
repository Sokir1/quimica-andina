package cl.quimicaandina.asistencia.ui;

import java.util.Locale;
import java.util.Map;

/**
 * Traduce los alias de columnas que devuelven las consultas a textos de UI.
 *
 * <p>Los reportes usan SQL con alias técnicos (por ejemplo
 * {@code Estado_entrada}); este mapa los convierte en títulos legibles y
 * centralizados. Las columnas desconocidas se muestran con espacios en lugar
 * de guiones bajos.</p>
 */
public final class Columnas {

    private static final Map<String, String> CLAVES = Map.ofEntries(
            Map.entry("ID", "columna.id"),
            Map.entry("ID_EMPLEADO", "columna.id"),
            Map.entry("ID_AREA", "columna.id"),
            Map.entry("ID_TURNO", "columna.id"),
            Map.entry("RUN", "columna.run"),
            Map.entry("NOMBRE", "columna.nombre"),
            Map.entry("NOMBRES", "columna.nombre"),
            Map.entry("NOMBRE COMPLETO", "columna.empleado"),
            Map.entry("EMPLEADO", "columna.empleado"),
            Map.entry("CORREO", "columna.correo"),
            Map.entry("CARGO", "columna.cargo"),
            Map.entry("AREA", "columna.area"),
            Map.entry("ÁREA", "columna.area"),
            Map.entry("TURNO", "columna.turno"),
            Map.entry("NOMBRE_TURNO", "columna.turno"),
            Map.entry("ROL", "columna.rol"),
            Map.entry("ACTIVO", "columna.activo"),
            Map.entry("FECHA", "columna.fecha"),
            Map.entry("FECHA_FALTANTE", "columna.fechaFaltante"),
            Map.entry("FECHA FALTANTE", "columna.fechaFaltante"),
            Map.entry("ENTRADA", "columna.entrada"),
            Map.entry("HORA_ENTRADA", "columna.horaEntrada"),
            Map.entry("HORA ENTRADA", "columna.horaEntrada"),
            Map.entry("SALIDA", "columna.salida"),
            Map.entry("HORA_SALIDA", "columna.horaSalida"),
            Map.entry("HORA SALIDA", "columna.horaSalida"),
            Map.entry("ESTADO_ENTRADA", "columna.estadoEntrada"),
            Map.entry("ESTADO ENTRADA", "columna.estadoEntrada"),
            Map.entry("ESTADO_SALIDA", "columna.estadoSalida"),
            Map.entry("ESTADO SALIDA", "columna.estadoSalida"),
            Map.entry("DIAS_REGISTRADOS", "columna.diasRegistrados"),
            Map.entry("DÍAS REGISTRADOS", "columna.diasRegistrados"),
            Map.entry("PORCENTAJE_ASISTENCIA", "columna.porcentajeAsistencia"),
            Map.entry("PORCENTAJE ASISTENCIA", "columna.porcentajeAsistencia"),
            Map.entry("MINUTOS_ATRASO_ACUMULADOS", "columna.minutosAtraso"),
            Map.entry("MINUTOS ATRASO ACUMULADOS", "columna.minutosAtraso"));

    private Columnas() {
    }

    public static String titulo(String columna) {
        if (columna == null || columna.isBlank()) {
            return "";
        }
        String clave = CLAVES.get(columna.trim().toUpperCase(Locale.ROOT));
        if (clave != null) {
            return Textos.t(clave);
        }
        return Estilo.capitalizar(columna.replace('_', ' ').trim());
    }

    public static String[] titulos(String[] columnas) {
        if (columnas == null) {
            return new String[0];
        }
        String[] titulos = new String[columnas.length];
        for (int i = 0; i < columnas.length; i++) {
            titulos[i] = titulo(columnas[i]);
        }
        return titulos;
    }
}
