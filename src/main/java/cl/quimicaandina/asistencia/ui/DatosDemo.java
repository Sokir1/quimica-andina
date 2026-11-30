package cl.quimicaandina.asistencia.ui;

import cl.quimicaandina.asistencia.modelo.Area;
import cl.quimicaandina.asistencia.modelo.Empleado;
import cl.quimicaandina.asistencia.modelo.ResultadoTabla;
import cl.quimicaandina.asistencia.modelo.Turno;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

/**
 * Datos ficticios para las capturas del README.
 *
 * <p>No se usan en la aplicación real: solo alimentan los paneles cuando se
 * generan las imágenes en modo headless. Mantener estos datos separados evita
 * que las ventanas dependan de una base para poder pintarse.</p>
 */
final class DatosDemo {

    private DatosDemo() {
    }

    static Empleado empleado() {
        return crear(1, "12.345.678-9", "Camila", "Rojas",
                "camila.rojas@quimicaandina.cl", "Operadora de planta", 1, 1, "EMPLEADO", true);
    }

    static Empleado administrador() {
        return crear(3, "14.567.890-1", "Antonia", "Vega",
                "antonia.vega@quimicaandina.cl", "Jefa de Recursos Humanos", 3, 3, "ADMINISTRADOR", true);
    }

    static List<Area> areas() {
        return List.of(
                new Area(1, "Operaciones"),
                new Area(2, "Laboratorio"),
                new Area(3, "Administración"),
                new Area(4, "Bodega"));
    }

    static List<Turno> turnos() {
        return List.of(
                new Turno(1, "Turno día", LocalTime.of(8, 0), LocalTime.of(17, 30)),
                new Turno(2, "Turno tarde", LocalTime.of(14, 0), LocalTime.of(22, 30)),
                new Turno(3, "Turno administrativo", LocalTime.of(9, 0), LocalTime.of(18, 0)));
    }

    static List<Empleado> empleados() {
        return List.of(
                empleado(),
                crear(2, "13.456.789-0", "Mateo", "Fuentes",
                        "mateo.fuentes@quimicaandina.cl", "Analista de laboratorio", 2, 1,
                        "EMPLEADO", true),
                administrador(),
                crear(4, "15.678.901-2", "Josefa", "Morales",
                        "josefa.morales@quimicaandina.cl", "Supervisora de turno", 1, 2,
                        "EMPLEADO", true),
                crear(5, "16.789.012-3", "Benjamín", "Araya",
                        "benjamin.araya@quimicaandina.cl", "Operador de bodega", 4, 1,
                        "EMPLEADO", true),
                crear(6, "17.890.123-4", "Florencia", "Castillo",
                        "florencia.castillo@quimicaandina.cl", "Química analista", 2, 1,
                        "EMPLEADO", true),
                crear(7, "18.901.234-5", "Vicente", "Pérez",
                        "vicente.perez@quimicaandina.cl", "Asistente administrativo", 3, 3,
                        "EMPLEADO", true),
                crear(8, "19.012.345-6", "Martina", "Sepúlveda",
                        "martina.sepulveda@quimicaandina.cl", "Operadora de planta", 1, 2,
                        "EMPLEADO", false),
                crear(9, "20.123.456-7", "Tomás", "Herrera",
                        "tomas.herrera@quimicaandina.cl", "Jefe de bodega", 4, 1,
                        "EMPLEADO", true));
    }

    static ResultadoTabla registros() {
        String[] columnas = {"Fecha", "RUN", "Empleado", "Entrada", "Salida",
            "Estado_entrada", "Estado_salida"};
        return new ResultadoTabla(columnas, List.of(
                fila("2026-11-27", "12.345.678-9", "Camila Rojas", "08:54:12", "17:41:03", "PUNTUAL", "NORMAL"),
                fila("2026-11-27", "13.456.789-0", "Mateo Fuentes", "09:38:44", "17:55:10", "ATRASADA", "NORMAL"),
                fila("2026-11-27", "14.567.890-1", "Antonia Vega", "08:47:59", "18:02:31", "PUNTUAL", "NORMAL"),
                fila("2026-11-27", "15.678.901-2", "Josefa Morales", "08:59:05", "17:12:46", "PUNTUAL", "ANTICIPADA"),
                fila("2026-11-26", "12.345.678-9", "Camila Rojas", "08:51:33", "17:38:20", "PUNTUAL", "NORMAL"),
                fila("2026-11-26", "16.789.012-3", "Benjamín Araya", "09:12:08", "17:44:57", "PUNTUAL", "NORMAL"),
                fila("2026-11-26", "17.890.123-4", "Florencia Castillo", "09:41:19", "17:30:02", "ATRASADA", "NORMAL"),
                fila("2026-11-25", "18.901.234-5", "Vicente Pérez", "08:55:41", "17:36:14", "PUNTUAL", "NORMAL"),
                fila("2026-11-25", "19.012.345-6", "Martina Sepúlveda", "08:58:27", "17:05:53", "PUNTUAL", "ANTICIPADA"),
                fila("2026-11-24", "12.345.678-9", "Camila Rojas", "08:49:10", "17:33:45", "PUNTUAL", "NORMAL")));
    }

    static ResultadoTabla reporteAtrasos() {
        String[] columnas = {"RUN", "Empleado", "Fecha", "Hora_entrada", "Minutos_atraso"};
        return new ResultadoTabla(columnas, List.of(
                fila("13.456.789-0", "Mateo Fuentes", "2026-11-27", "09:38:44", 8),
                fila("17.890.123-4", "Florencia Castillo", "2026-11-26", "09:41:19", 11),
                fila("20.123.456-7", "Tomás Herrera", "2026-11-20", "09:47:02", 17)));
    }

    static ResultadoTabla reporteSalidas() {
        String[] columnas = {"RUN", "Empleado", "Fecha", "Hora_salida", "Minutos_anticipacion"};
        return new ResultadoTabla(columnas, List.of(
                fila("15.678.901-2", "Josefa Morales", "2026-11-27", "17:12:46", 17),
                fila("19.012.345-6", "Martina Sepúlveda", "2026-11-25", "17:05:53", 24)));
    }

    static ResultadoTabla reporteInasistencias() {
        String[] columnas = {"RUN", "Empleado", "Fecha_faltante"};
        return new ResultadoTabla(columnas, List.of(
                fila("16.789.012-3", "Benjamín Araya", "2026-11-24"),
                fila("20.123.456-7", "Tomás Herrera", "2026-11-25")));
    }

    static ResultadoTabla reporteResumen() {
        String[] columnas = {"ID", "Empleado", "Area", "Turno", "Dias_registrados",
            "Porcentaje_asistencia", "Minutos_atraso_acumulados"};
        return new ResultadoTabla(columnas, List.of(
                fila(1, "Camila Rojas", "Operaciones", "Turno día", 4, 100.0, 0),
                fila(2, "Mateo Fuentes", "Laboratorio", "Turno día", 4, 100.0, 8),
                fila(3, "Antonia Vega", "Administración", "Turno administrativo", 4, 100.0, 0),
                fila(4, "Josefa Morales", "Operaciones", "Turno tarde", 3, 75.0, 0),
                fila(5, "Benjamín Araya", "Bodega", "Turno día", 3, 75.0, 0),
                fila(8, "Martina Sepúlveda", "Operaciones", "Turno tarde", 2, 50.0, 0)));
    }

    private static Empleado crear(int id, String run, String nombres, String apellidos,
            String correo, String cargo, int idArea, int idTurno, String rol, boolean activo) {
        Empleado empleado = new Empleado();
        empleado.setIdEmpleado(id);
        empleado.setRun(run);
        empleado.setNombres(nombres);
        empleado.setApellidos(apellidos);
        empleado.setCorreo(correo);
        empleado.setCargo(cargo);
        empleado.setIdArea(idArea);
        empleado.setIdTurno(idTurno);
        empleado.setRol(rol);
        empleado.setActivo(activo);
        empleado.setTelefono("+56 9 5555 " + (1000 + id));
        empleado.setFechaContratacion(LocalDate.of(2023, 3, Math.min(28, id + 2)));
        empleado.setNombreArea(areas().stream()
                .filter(area -> area.getIdArea() == idArea)
                .map(Area::getNombreArea)
                .findFirst().orElse(""));
        empleado.setNombreTurno(turnos().stream()
                .filter(turno -> turno.getIdTurno() == idTurno)
                .map(Turno::getNombreTurno)
                .findFirst().orElse(""));
        return empleado;
    }

    private static Object[] fila(Object... valores) {
        return valores;
    }
}
