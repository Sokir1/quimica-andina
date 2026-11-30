package cl.quimicaandina.asistencia.servicio;

import cl.quimicaandina.asistencia.dao.FeriadoDao;
import cl.quimicaandina.asistencia.dao.FeriadoDaoJdbc;
import cl.quimicaandina.asistencia.dao.RegistroDao;
import cl.quimicaandina.asistencia.dao.RegistroDaoJdbc;
import cl.quimicaandina.asistencia.dao.TurnoDao;
import cl.quimicaandina.asistencia.dao.TurnoDaoJdbc;
import cl.quimicaandina.asistencia.modelo.Feriado;
import cl.quimicaandina.asistencia.modelo.RegistroAsistencia;
import cl.quimicaandina.asistencia.modelo.Turno;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Objects;

/**
 * Reglas de marcacion de asistencia del caso Quimica Andina:
 * V1 no doble entrada; V2 salida sin entrada; V3 no doble salida;
 * V4 sin marcaciones en fin de semana; V5 atraso si entra despues de la hora
 * de entrada de su turno; V6 salida anticipada si sale antes de la hora de
 * salida de su turno; V7 confirmacion clara.
 *
 * <p>Cuando el empleado no tiene turno asignado (o el turno no informa una de
 * sus horas) se conservan los limites historicos de 09:30:00 y 17:30:00. Si el
 * servicio se construye sin calendario de feriados, no se valida ese calendario;
 * el constructor por defecto usa las implementaciones JDBC reales.</p>
 */
public final class ServicioAsistencia {

    /** Limite por defecto para considerar una entrada atrasada (sin turno). */
    public static final LocalTime HORA_LIMITE_ENTRADA = LocalTime.of(9, 30, 0);
    /** Limite por defecto para considerar una salida anticipada (sin turno). */
    public static final LocalTime HORA_LIMITE_SALIDA = LocalTime.of(17, 30, 0);

    private final RegistroDao registroDao;
    /** Puede ser null en constructores de conveniencia: se usan los limites por defecto. */
    private final TurnoDao turnoDao;
    /** Puede ser null en constructores de conveniencia: no se rechazan feriados. */
    private final FeriadoDao feriadoDao;

    public ServicioAsistencia() {
        this(new RegistroDaoJdbc(), new TurnoDaoJdbc(), new FeriadoDaoJdbc());
    }

    /**
     * Constructor de conveniencia para llamadas que solo necesitan las reglas
     * historicas: sin turno se usan 09:30:00 y 17:30:00, y no hay calendario de
     * feriados. El portal real usa el constructor sin argumentos.
     */
    public ServicioAsistencia(RegistroDao registroDao) {
        this(registroDao, null, null);
    }

    public ServicioAsistencia(RegistroDao registroDao, TurnoDao turnoDao, FeriadoDao feriadoDao) {
        this.registroDao = Objects.requireNonNull(registroDao, "El RegistroDao es obligatorio.");
        this.turnoDao = turnoDao;
        this.feriadoDao = feriadoDao;
    }

    /**
     * Estado de asistencia del dia actual para un empleado, o {@code null} si
     * todavia no tiene un registro. Es la consulta de solo lectura que usa el
     * portal del trabajador; no interviene en las reglas V1 a V6.
     */
    public RegistroAsistencia estadoDelDia(int idEmpleado) {
        return estadoDelDia(idEmpleado, LocalDate.now());
    }

    /** Variante con fecha explicita, para pruebas y consultas de un dia puntual. */
    public RegistroAsistencia estadoDelDia(int idEmpleado, LocalDate fecha) {
        Objects.requireNonNull(fecha, "La fecha del estado del dia es obligatoria.");
        return registroDao.buscarPorEmpleadoYFecha(idEmpleado, fecha);
    }

    /** Marcacion de entrada con fecha y hora actuales del sistema. */
    public String marcarEntrada(int idEmpleado) {
        return marcarEntrada(idEmpleado, LocalDateTime.now());
    }

    /** Marcacion de entrada en un momento dado (permite pruebas repetibles). */
    public String marcarEntrada(int idEmpleado, LocalDateTime momento) {
        Objects.requireNonNull(momento, "El momento de la marcacion es obligatorio.");
        LocalDate fecha = momento.toLocalDate();
        LocalTime hora = momento.toLocalTime().truncatedTo(java.time.temporal.ChronoUnit.SECONDS);

        validarDiaHabil(fecha, "la entrada"); // V4
        validarFeriado(fecha, "la entrada");

        if (registroDao.buscarPorEmpleadoYFecha(idEmpleado, fecha) != null) {
            throw new ExcepcionNegocio("V1: No se puede marcar la entrada porque ya existe un registro "
                    + "de asistencia hoy (" + fecha + ").");
        }

        LocalTime limiteEntrada = limiteEntrada(idEmpleado);
        String estadoEntrada = hora.isAfter(limiteEntrada) ? "ATRASADA" : "PUNTUAL"; // V5
        registroDao.insertarEntrada(idEmpleado, fecha, hora, estadoEntrada);

        return "Entrada registrada el " + fecha + " a las " + hora + ". Estado de entrada: " + estadoEntrada + ".";
    }

    /** Marcacion de salida con fecha y hora actuales del sistema. */
    public String marcarSalida(int idEmpleado) {
        return marcarSalida(idEmpleado, LocalDateTime.now());
    }

    /** Marcacion de salida en un momento dado (permite pruebas repetibles). */
    public String marcarSalida(int idEmpleado, LocalDateTime momento) {
        Objects.requireNonNull(momento, "El momento de la marcacion es obligatorio.");
        LocalDate fecha = momento.toLocalDate();
        LocalTime hora = momento.toLocalTime().truncatedTo(java.time.temporal.ChronoUnit.SECONDS);

        validarDiaHabil(fecha, "la salida"); // V4
        validarFeriado(fecha, "la salida");

        RegistroAsistencia registro = registroDao.buscarPorEmpleadoYFecha(idEmpleado, fecha);
        if (registro == null) {
            throw new ExcepcionNegocio("V2: No se puede marcar la salida porque no existe una entrada "
                    + "registrada hoy (" + fecha + ").");
        }
        if (registro.getHoraSalida() != null) {
            throw new ExcepcionNegocio("V3: No se puede marcar la salida porque ya fue registrada hoy ("
                    + fecha + ") a las " + registro.getHoraSalida() + ".");
        }

        if (!hora.isAfter(registro.getHoraEntrada())) {
            throw new ExcepcionNegocio("La salida debe ser posterior a la entrada registrada.");
        }

        LocalTime limiteSalida = limiteSalida(idEmpleado);
        String estadoSalida = hora.isBefore(limiteSalida) ? "ANTICIPADA" : "NORMAL"; // V6
        registroDao.registrarSalida(idEmpleado, fecha, hora, estadoSalida);

        return "Salida registrada el " + fecha + " a las " + hora + ". Estado de salida: " + estadoSalida + ".";
    }

    /** Hora de entrada del turno asignado, con 09:30:00 como respaldo historico. */
    private LocalTime limiteEntrada(int idEmpleado) {
        Turno turno = turnoDe(idEmpleado);
        return turno != null && turno.getHoraEntrada() != null
                ? turno.getHoraEntrada()
                : HORA_LIMITE_ENTRADA;
    }

    /** Hora de salida del turno asignado, con 17:30:00 como respaldo historico. */
    private LocalTime limiteSalida(int idEmpleado) {
        Turno turno = turnoDe(idEmpleado);
        return turno != null && turno.getHoraSalida() != null
                ? turno.getHoraSalida()
                : HORA_LIMITE_SALIDA;
    }

    private Turno turnoDe(int idEmpleado) {
        return turnoDao == null ? null : turnoDao.buscarPorEmpleado(idEmpleado);
    }

    private void validarDiaHabil(LocalDate fecha, String tipoMarca) {
        DayOfWeek dia = fecha.getDayOfWeek();
        if (dia == DayOfWeek.SATURDAY || dia == DayOfWeek.SUNDAY) {
            throw new ExcepcionNegocio("V4: No se puede marcar " + tipoMarca + " un fin de semana. "
                    + "La jornada es de lunes a viernes.");
        }
    }

    private void validarFeriado(LocalDate fecha, String tipoMarca) {
        if (feriadoDao == null) {
            return;
        }
        Feriado feriado = feriadoDao.buscarPorFecha(fecha);
        if (feriado == null) {
            return;
        }
        String detalle = feriado.getDescripcion() == null || feriado.getDescripcion().isBlank()
                ? ""
                : ": " + feriado.getDescripcion().trim();
        throw new ExcepcionNegocio("No se puede marcar " + tipoMarca + " el " + fecha
                + " porque es feriado" + detalle + ".");
    }
}
