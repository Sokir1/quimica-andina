package cl.quimicaandina.asistencia.servicio;

import cl.quimicaandina.asistencia.dao.RegistroDao;
import cl.quimicaandina.asistencia.dao.RegistroDaoJdbc;
import cl.quimicaandina.asistencia.dao.Transaccion;
import cl.quimicaandina.asistencia.dao.TransaccionJdbc;
import cl.quimicaandina.asistencia.modelo.ResultadoTabla;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Reportes de asistencia tipados (deudas 2 y 3 de la arquitectura).
 *
 * <p>La vista Swing ya no arma SQL: este servicio concentra las consultas, los
 * parámetros con {@code PreparedStatement} y la traducción de filas JDBC a
 * registros tipados. Las fechas {@code desde}/{@code hasta} son opcionales; si
 * se omiten las dos, el reporte cubre toda la historia disponible.</p>
 *
 * <p>Los reportes de negocio ({@code atrasos}, {@code salidasAnticipadas},
 * {@code inasistencias} y {@code resumen}) aceptan ventanas de hasta 366 días.
 * Con ambos extremos se valida el tope; con un solo extremo, el lado abierto
 * se acota: un {@code desde} no puede ser más viejo que 366 días y un
 * {@code hasta} sin {@code desde} cubre los 366 días anteriores. El tope vive
 * en {@link #validarVentanaReporte} y no en {@link #validarRango}, porque
 * {@code registros} comparte ese último método y debe poder consultar varios
 * años de historial.</p>
 *
 * <p>La consulta de resumen corrige la semántica del {@code LEFT JOIN}: una
 * salida sin marcar solo se cuenta cuando existe un registro de entrada para
 * ese empleado y falta la salida. Un empleado sin registros ya no se confunde
 * con un olvido de salida.</p>
 *
 * <p>El resumen se calcula en dos consultas (días con registro y métricas por
 * empleado) que ahora comparten una transacción de solo lectura: el
 * denominador y las filas salen del mismo snapshot.</p>
 */
public final class ServicioReportes {

    /** Días máximos de la ventana de los reportes de negocio. */
    public static final int DIAS_MAXIMOS_REPORTE = 366;

    /** Mensaje de negocio cuando la ventana pedida excede el tope. */
    public static final String MENSAJE_PERIODO_EXCEDIDO =
            "El período máximo es de 366 días.";

    private static final String ORDEN_ATRASOS = " ORDER BY fecha DESC, empleado";
    private static final String ORDEN_SALIDAS = " ORDER BY fecha DESC, empleado";
    private static final String ORDEN_INASISTENCIAS = " ORDER BY Empleado, d.fecha";
    private static final String ORDEN_REGISTROS = " ORDER BY r.fecha DESC, e.apellidos, e.nombres";

    private static final String SQL_ATRASOS =
            "SELECT run, empleado, fecha, hora_entrada, nombre_turno, hora_turno "
            + "FROM vw_reporte_atrasos WHERE 1 = 1";

    private static final String SQL_SALIDAS =
            "SELECT run, empleado, fecha, hora_salida, nombre_turno, hora_turno "
            + "FROM vw_reporte_salidas_anticipadas WHERE 1 = 1";

    private static final String SQL_INASISTENCIAS =
            "SELECT e.run AS RUN, CONCAT(CONCAT(e.nombres, ' '), e.apellidos) AS Empleado, "
            + "d.fecha AS Fecha_faltante "
            + "FROM empleado e "
            + "CROSS JOIN (SELECT DISTINCT fecha FROM registro_asistencia) d "
            + "LEFT JOIN registro_asistencia r "
            + "ON r.id_empleado = e.id_empleado AND r.fecha = d.fecha "
            + "WHERE e.activo = 1 AND r.id_registro IS NULL "
            // El fin de semana se descarta en Java con DayOfWeek: DAYOFWEEK
            // cambia de convención entre versiones/modos de H2 (ISO lunes=1
            // frente a domingo=1 en MariaDB).
            // Los feriados de V5 tampoco son días de asistencia esperada.
            + "AND NOT EXISTS (SELECT 1 FROM feriado f WHERE f.fecha = d.fecha) "
            // Nadie puede faltar antes de su fecha de contratación.
            + "AND d.fecha >= e.fecha_contratacion";

    private static final String SQL_REGISTROS =
            "SELECT r.fecha, e.run, CONCAT(CONCAT(e.nombres, ' '), e.apellidos) AS empleado, "
            + "r.hora_entrada, r.hora_salida, r.estado_entrada, r.estado_salida "
            + "FROM registro_asistencia r "
            + "JOIN empleado e ON e.id_empleado = r.id_empleado "
            + "WHERE 1 = 1";

    private static final String SQL_DIAS_CON_REGISTRO =
            "SELECT COUNT(DISTINCT fecha) AS dias FROM registro_asistencia WHERE 1 = 1";

    private static final String SQL_RESUMEN =
            "SELECT e.id_empleado, e.run, "
            + "CONCAT(CONCAT(e.nombres, ' '), e.apellidos) AS empleado, "
            + "a.nombre_area, t.nombre_turno, "
            + "COUNT(r.id_registro) AS dias_registrados, "
            + "COALESCE(SUM(CASE WHEN r.estado_entrada = 'ATRASADA' THEN 1 ELSE 0 END), 0) "
            + "AS entradas_atrasadas, "
            + "COALESCE(SUM(CASE WHEN r.estado_salida = 'ANTICIPADA' THEN 1 ELSE 0 END), 0) "
            + "AS salidas_anticipadas, "
            + "COALESCE(SUM(CASE WHEN r.id_registro IS NOT NULL AND r.hora_salida IS NULL "
            + "THEN 1 ELSE 0 END), 0) AS salidas_sin_marcar, "
            + "ROUND(COUNT(r.id_registro) * 100.0 / NULLIF(?, 0), 1) AS porcentaje_asistencia, "
            + "COALESCE(SUM(CASE WHEN r.estado_entrada = 'ATRASADA' THEN "
            + "(EXTRACT(HOUR FROM r.hora_entrada) * 60 + EXTRACT(MINUTE FROM r.hora_entrada)) "
            + "- (EXTRACT(HOUR FROM t.hora_entrada) * 60 "
            + "+ EXTRACT(MINUTE FROM t.hora_entrada)) "
            + "ELSE 0 END), 0) AS minutos_atraso_acumulados "
            + "FROM empleado e "
            + "JOIN area a ON a.id_area = e.id_area "
            + "JOIN turno t ON t.id_turno = e.id_turno "
            + "LEFT JOIN registro_asistencia r ON r.id_empleado = e.id_empleado";
    private static final String SQL_RESUMEN_CIERRE =
            " WHERE e.activo = 1 "
            + "GROUP BY e.id_empleado, e.run, e.nombres, e.apellidos, "
            + "a.nombre_area, t.nombre_turno, t.hora_entrada "
            + "ORDER BY porcentaje_asistencia ASC, empleado";

    private final RegistroDao registroDao;
    private final Transaccion transaccion;

    /** Constructor de producción; la vista usa este. */
    public ServicioReportes() {
        this(new RegistroDaoJdbc(), new TransaccionJdbc());
    }

    /** Constructor para pruebas; permite reemplazar el DAO por un doble. */
    public ServicioReportes(RegistroDao registroDao) {
        this(registroDao, Transaccion.directa());
    }

    /**
     * Constructor para pruebas de integración que necesitan la transacción real
     * de lectura (misma conexión y mismo snapshot para el resumen).
     */
    public ServicioReportes(RegistroDao registroDao, Transaccion transaccion) {
        this.registroDao = Objects.requireNonNull(registroDao, "registroDao");
        this.transaccion = Objects.requireNonNull(transaccion, "transaccion");
    }

    // ------------------------------------------------------------------
    // Reportes
    // ------------------------------------------------------------------

    /** Atrasos del período; ordenados del más reciente al más antiguo. */
    public ReporteTabla<Atraso> atrasos(LocalDate desde, LocalDate hasta) {
        validarRango(desde, hasta);
        Ventana ventana = validarVentanaReporte(desde, hasta);
        List<Object> parametros = parametrosFecha(ventana.desde(), ventana.hasta());
        ResultadoTabla resultado = registroDao.consultaTabla(
                SQL_ATRASOS + filtroFecha("fecha", ventana.desde(), ventana.hasta())
                        + ORDEN_ATRASOS,
                parametros);
        return new ReporteTabla<>(Atraso.columnas(), mapearAtrasos(resultado));
    }

    /** Salidas anticipadas del período; ordenadas del más reciente al más antiguo. */
    public ReporteTabla<SalidaAnticipada> salidasAnticipadas(LocalDate desde, LocalDate hasta) {
        validarRango(desde, hasta);
        Ventana ventana = validarVentanaReporte(desde, hasta);
        List<Object> parametros = parametrosFecha(ventana.desde(), ventana.hasta());
        ResultadoTabla resultado = registroDao.consultaTabla(
                SQL_SALIDAS + filtroFecha("fecha", ventana.desde(), ventana.hasta())
                        + ORDEN_SALIDAS,
                parametros);
        return new ReporteTabla<>(SalidaAnticipada.columnas(), mapearSalidas(resultado));
    }

    /**
     * Inasistencias: empleados activos sin registro en un día hábil que sí
     * tiene marcas de otras personas.
     *
     * <p>El calendario se limita a lunes a viernes, excluye los feriados
     * registrados en V5 y descarta las fechas anteriores a la
     * {@code fecha_contratacion} de cada empleado. La tabla {@code empleado}
     * no guarda la fecha de desactivación, así que los empleados inactivos se
     * excluyen por completo con {@code activo = 1}. El fin de semana se
     * descarta en Java con {@link DayOfWeek}, no con {@code DAYOFWEEK} de la
     * base, para que el resultado no dependa del modo de H2. El rango pedido
     * limita las fechas consideradas.</p>
     */
    public ReporteTabla<Inasistencia> inasistencias(LocalDate desde, LocalDate hasta) {
        validarRango(desde, hasta);
        Ventana ventana = validarVentanaReporte(desde, hasta);
        List<Object> parametros = parametrosFecha(ventana.desde(), ventana.hasta());
        ResultadoTabla resultado = registroDao.consultaTabla(
                SQL_INASISTENCIAS + filtroFecha("d.fecha", ventana.desde(), ventana.hasta())
                        + ORDEN_INASISTENCIAS,
                parametros);
        List<Inasistencia> filas = new ArrayList<>();
        for (Inasistencia fila : mapearInasistencias(resultado)) {
            if (esDiaHabil(fila.fechaFaltante())) {
                filas.add(fila);
            }
        }
        return new ReporteTabla<>(Inasistencia.columnas(), filas);
    }

    /** Lunes a viernes según {@link DayOfWeek}; independiente de la base. */
    private static boolean esDiaHabil(LocalDate fecha) {
        if (fecha == null) {
            return false;
        }
        DayOfWeek dia = fecha.getDayOfWeek();
        return dia != DayOfWeek.SATURDAY && dia != DayOfWeek.SUNDAY;
    }

    /**
     * Resumen por trabajador activo. El porcentaje usa como denominador los
     * días con algún registro dentro del período, igual que la vista histórica.
     *
     * <p>El conteo de días y las métricas por empleado se leen en una única
     * transacción de solo lectura para que el porcentaje use el mismo snapshot
     * que las filas.</p>
     */
    public ReporteTabla<ResumenEmpleado> resumen(LocalDate desde, LocalDate hasta) {
        validarRango(desde, hasta);
        Ventana ventana = validarVentanaReporte(desde, hasta);
        return transaccion.ejecutarLectura(() -> {
            int diasConRegistro = contarDiasConRegistro(ventana.desde(), ventana.hasta());
            List<Object> parametros = new ArrayList<>();
            parametros.add(diasConRegistro);
            parametros.addAll(parametrosFecha(ventana.desde(), ventana.hasta()));
            ResultadoTabla resultado = registroDao.consultaTabla(
                    SQL_RESUMEN + filtroFecha("r.fecha", ventana.desde(), ventana.hasta())
                            + SQL_RESUMEN_CIERRE,
                    parametros);
            return new ReporteTabla<>(ResumenEmpleado.columnas(), mapearResumen(resultado));
        });
    }

    /** Marcaciones del período; si no hay rango, devuelve toda la historia. */
    public ReporteTabla<RegistroDia> registros(LocalDate desde, LocalDate hasta) {
        validarRango(desde, hasta);
        List<Object> parametros = parametrosFecha(desde, hasta);
        ResultadoTabla resultado = registroDao.consultaTabla(
                SQL_REGISTROS + filtroFecha("r.fecha", desde, hasta) + ORDEN_REGISTROS,
                parametros);
        return new ReporteTabla<>(RegistroDia.columnas(), mapearRegistros(resultado));
    }

    // ------------------------------------------------------------------
    // Filas tipadas
    // ------------------------------------------------------------------

    /** Una entrada atrasada con su turno asignado. */
    public record Atraso(String run, String empleado, LocalDate fecha,
            LocalTime horaEntrada, String turno, LocalTime horaTurno) implements FilaReporte {

        static String[] columnas() {
            return new String[] {"RUN", "Empleado", "Fecha", "Hora_entrada", "Turno", "Hora_turno"};
        }

        @Override
        public Object[] aFila() {
            return new Object[] {run, empleado, fecha, horaEntrada, turno, horaTurno};
        }
    }

    /** Una salida anticipada con su turno asignado. */
    public record SalidaAnticipada(String run, String empleado, LocalDate fecha,
            LocalTime horaSalida, String turno, LocalTime horaTurno) implements FilaReporte {

        static String[] columnas() {
            return new String[] {"RUN", "Empleado", "Fecha", "Hora_salida", "Turno", "Hora_turno"};
        }

        @Override
        public Object[] aFila() {
            return new Object[] {run, empleado, fecha, horaSalida, turno, horaTurno};
        }
    }

    /** Un día con marcas de otras personas en el que un empleado activo faltó. */
    public record Inasistencia(String run, String empleado, LocalDate fechaFaltante)
            implements FilaReporte {

        static String[] columnas() {
            return new String[] {"RUN", "Empleado", "Fecha_faltante"};
        }

        @Override
        public Object[] aFila() {
            return new Object[] {run, empleado, fechaFaltante};
        }
    }

    /** Resumen agregado por empleado para el período consultado. */
    public record ResumenEmpleado(int idEmpleado, String run, String empleado,
            String area, String turno, int diasRegistrados, int entradasAtrasadas,
            int salidasAnticipadas, int salidasSinMarcar, Double porcentajeAsistencia,
            long minutosAtrasoAcumulados) implements FilaReporte {

        static String[] columnas() {
            return new String[] {"RUN", "Empleado", "Area", "Turno", "Dias_registrados",
                "Entradas_atrasadas", "Salidas_anticipadas", "Salidas_sin_marcar",
                "Porcentaje_asistencia", "Minutos_atraso_acumulados"};
        }

        @Override
        public Object[] aFila() {
            return new Object[] {run, empleado, area, turno, diasRegistrados,
                entradasAtrasadas, salidasAnticipadas, salidasSinMarcar,
                porcentajeAsistencia, minutosAtrasoAcumulados};
        }
    }

    /** Una marcación diaria mostrada en la pestaña Registros. */
    public record RegistroDia(LocalDate fecha, String run, String empleado,
            LocalTime entrada, LocalTime salida, String estadoEntrada, String estadoSalida)
            implements FilaReporte {

        static String[] columnas() {
            return new String[] {"Fecha", "RUN", "Empleado", "Entrada", "Salida",
                "Estado_entrada", "Estado_salida"};
        }

        @Override
        public Object[] aFila() {
            return new Object[] {fecha, run, empleado, entrada, salida,
                estadoEntrada, estadoSalida};
        }
    }

    // ------------------------------------------------------------------
    // SQL y mapeo
    // ------------------------------------------------------------------

    private int contarDiasConRegistro(LocalDate desde, LocalDate hasta) {
        ResultadoTabla resultado = registroDao.consultaTabla(
                SQL_DIAS_CON_REGISTRO + filtroFecha("fecha", desde, hasta),
                parametrosFecha(desde, hasta));
        if (resultado.getFilas().isEmpty()) {
            return 0;
        }
        return entero(resultado.getFilas().get(0)[0]);
    }

    private static void validarRango(LocalDate desde, LocalDate hasta) {
        if (desde != null && hasta != null && desde.isAfter(hasta)) {
            throw new ExcepcionNegocio(
                    "La fecha desde no puede ser posterior a la fecha hasta.");
        }
    }

    /**
     * Valida el tope de 366 días de los reportes de negocio y devuelve la
     * ventana efectiva que debe consultarse.
     *
     * <p>Con ambos extremos se exige una diferencia de hasta 366 días. Con un
     * solo extremo se acota el lado abierto: un {@code desde} suelto no puede
     * ser más viejo que 366 días (se rechaza con el mensaje de negocio) y un
     * {@code hasta} suelto se consulta junto con los 366 días anteriores. Sin
     * fechas se mantiene la consulta completa, como en {@code registros}.</p>
     */
    private static Ventana validarVentanaReporte(LocalDate desde, LocalDate hasta) {
        if (desde != null && hasta != null) {
            exigirVentanaDeReporte(desde, hasta);
            return new Ventana(desde, hasta);
        }
        if (desde != null) {
            exigirVentanaDeReporte(desde, LocalDate.now());
            return new Ventana(desde, null);
        }
        if (hasta != null) {
            return new Ventana(hasta.minusDays(DIAS_MAXIMOS_REPORTE), hasta);
        }
        return new Ventana(null, null);
    }

    private static void exigirVentanaDeReporte(LocalDate desde, LocalDate hasta) {
        if (ChronoUnit.DAYS.between(desde, hasta) > DIAS_MAXIMOS_REPORTE) {
            throw new ExcepcionNegocio(MENSAJE_PERIODO_EXCEDIDO);
        }
    }

    /** Ventana efectiva de un reporte; un extremo {@code null} queda abierto. */
    private record Ventana(LocalDate desde, LocalDate hasta) {
    }

    private static String filtroFecha(String columna, LocalDate desde, LocalDate hasta) {
        if (desde != null && hasta != null) {
            return " AND " + columna + " BETWEEN ? AND ?";
        }
        if (desde != null) {
            return " AND " + columna + " >= ?";
        }
        if (hasta != null) {
            return " AND " + columna + " <= ?";
        }
        return "";
    }

    private static List<Object> parametrosFecha(LocalDate desde, LocalDate hasta) {
        List<Object> parametros = new ArrayList<>(2);
        if (desde != null) {
            parametros.add(desde);
        }
        if (hasta != null) {
            parametros.add(hasta);
        }
        return parametros;
    }

    private static List<Atraso> mapearAtrasos(ResultadoTabla resultado) {
        List<Atraso> filas = new ArrayList<>(resultado.getFilas().size());
        for (Object[] fila : resultado.getFilas()) {
            filas.add(new Atraso(texto(fila[0]), texto(fila[1]), fecha(fila[2]),
                    hora(fila[3]), texto(fila[4]), hora(fila[5])));
        }
        return filas;
    }

    private static List<SalidaAnticipada> mapearSalidas(ResultadoTabla resultado) {
        List<SalidaAnticipada> filas = new ArrayList<>(resultado.getFilas().size());
        for (Object[] fila : resultado.getFilas()) {
            filas.add(new SalidaAnticipada(texto(fila[0]), texto(fila[1]), fecha(fila[2]),
                    hora(fila[3]), texto(fila[4]), hora(fila[5])));
        }
        return filas;
    }

    private static List<Inasistencia> mapearInasistencias(ResultadoTabla resultado) {
        List<Inasistencia> filas = new ArrayList<>(resultado.getFilas().size());
        for (Object[] fila : resultado.getFilas()) {
            filas.add(new Inasistencia(texto(fila[0]), texto(fila[1]), fecha(fila[2])));
        }
        return filas;
    }

    private static List<ResumenEmpleado> mapearResumen(ResultadoTabla resultado) {
        List<ResumenEmpleado> filas = new ArrayList<>(resultado.getFilas().size());
        for (Object[] fila : resultado.getFilas()) {
            filas.add(new ResumenEmpleado(entero(fila[0]), texto(fila[1]), texto(fila[2]),
                    texto(fila[3]), texto(fila[4]), entero(fila[5]), entero(fila[6]),
                    entero(fila[7]), entero(fila[8]), decimal(fila[9]), largo(fila[10])));
        }
        return filas;
    }

    private static List<RegistroDia> mapearRegistros(ResultadoTabla resultado) {
        List<RegistroDia> filas = new ArrayList<>(resultado.getFilas().size());
        for (Object[] fila : resultado.getFilas()) {
            filas.add(new RegistroDia(fecha(fila[0]), texto(fila[1]), texto(fila[2]),
                    hora(fila[3]), hora(fila[4]), texto(fila[5]), texto(fila[6])));
        }
        return filas;
    }

    private static String texto(Object valor) {
        return valor == null ? null : valor.toString();
    }

    private static LocalDate fecha(Object valor) {
        if (valor == null) {
            return null;
        }
        if (valor instanceof LocalDate localDate) {
            return localDate;
        }
        if (valor instanceof java.sql.Date sqlDate) {
            return sqlDate.toLocalDate();
        }
        return LocalDate.parse(valor.toString());
    }

    private static LocalTime hora(Object valor) {
        if (valor == null) {
            return null;
        }
        if (valor instanceof LocalTime localTime) {
            return localTime;
        }
        if (valor instanceof java.sql.Time sqlTime) {
            return sqlTime.toLocalTime();
        }
        if (valor instanceof java.time.LocalDateTime localDateTime) {
            return localDateTime.toLocalTime();
        }
        return LocalTime.parse(valor.toString());
    }

    private static int entero(Object valor) {
        return valor == null ? 0 : ((Number) valor).intValue();
    }

    private static long largo(Object valor) {
        return valor == null ? 0L : ((Number) valor).longValue();
    }

    private static Double decimal(Object valor) {
        return valor instanceof Number numero ? numero.doubleValue() : null;
    }
}
