package cl.quimicaandina.asistencia.servicio;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import cl.quimicaandina.asistencia.dao.FeriadoDao;
import cl.quimicaandina.asistencia.dao.RegistroDao;
import cl.quimicaandina.asistencia.dao.TurnoDao;
import cl.quimicaandina.asistencia.modelo.Feriado;
import cl.quimicaandina.asistencia.modelo.RegistroAsistencia;
import cl.quimicaandina.asistencia.modelo.Turno;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * Pruebas de las reglas V5 y V6 con horario del turno asignado y del rechazo
 * de marcaciones en feriados.
 *
 * <p>El {@link TurnoDao} y el {@link FeriadoDao} son dobles: no se toca la base
 * de datos. Los turnos cubren los tres horarios del caso (07:00-16:00,
 * 08:30-17:30 y 12:00-20:00) y los bordes se prueban segundo a segundo.</p>
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("ServicioAsistencia: V5/V6 por turno y feriados")
class ServicioAsistenciaTurnosTest {

    private static final LocalDate LUNES = LocalDate.of(2026, 10, 5);
    private static final LocalDate SABADO = LocalDate.of(2026, 10, 3);
    private static final int ID_EMPLEADO = 7;

    @Mock
    private RegistroDao registroDao;

    @Mock
    private TurnoDao turnoDao;

    @Mock
    private FeriadoDao feriadoDao;

    private ServicioAsistencia servicio;

    @BeforeEach
    void crearServicio() {
        servicio = new ServicioAsistencia(registroDao, turnoDao, feriadoDao);
    }

    /** Los tres turnos de demostración: temprano, estándar y tarde. */
    static Stream<Arguments> turnos() {
        return Stream.of(
                Arguments.of("Mañana temprano", LocalTime.of(7, 0), LocalTime.of(16, 0)),
                Arguments.of("Mañana estándar", LocalTime.of(8, 30), LocalTime.of(17, 30)),
                Arguments.of("Tarde", LocalTime.of(12, 0), LocalTime.of(20, 0)));
    }

    // ------------------------------------------------------------------
    // V5 con turno asignado
    // ------------------------------------------------------------------

    @ParameterizedTest(name = "{0}: entrar exactamente a las {1} es puntual")
    @MethodSource("turnos")
    @DisplayName("V5: entrar exactamente a la hora de entrada del turno es puntual")
    void entrada_exacta_en_la_hora_del_turno_es_puntual(
            String nombreTurno, LocalTime horaEntrada, LocalTime horaSalida) {
        when(turnoDao.buscarPorEmpleado(ID_EMPLEADO))
                .thenReturn(turno(nombreTurno, horaEntrada, horaSalida));
        ArgumentCaptor<LocalTime> hora = ArgumentCaptor.forClass(LocalTime.class);
        ArgumentCaptor<String> estado = ArgumentCaptor.forClass(String.class);

        servicio.marcarEntrada(ID_EMPLEADO, LUNES.atTime(horaEntrada));

        verify(registroDao).insertarEntrada(eq(ID_EMPLEADO), eq(LUNES), hora.capture(), estado.capture());
        assertThat(hora.getValue()).isEqualTo(horaEntrada);
        assertThat(estado.getValue()).isEqualTo("PUNTUAL");
    }

    @ParameterizedTest(name = "{0}: entrar un segundo después de las {1} es atraso")
    @MethodSource("turnos")
    @DisplayName("V5: un segundo después de la hora de entrada del turno es atraso")
    void entrada_un_segundo_despues_del_turno_es_atrasada(
            String nombreTurno, LocalTime horaEntrada, LocalTime horaSalida) {
        when(turnoDao.buscarPorEmpleado(ID_EMPLEADO))
                .thenReturn(turno(nombreTurno, horaEntrada, horaSalida));
        LocalTime marcada = horaEntrada.plusSeconds(1);
        ArgumentCaptor<String> estado = ArgumentCaptor.forClass(String.class);

        servicio.marcarEntrada(ID_EMPLEADO, LUNES.atTime(marcada));

        verify(registroDao).insertarEntrada(eq(ID_EMPLEADO), eq(LUNES), eq(marcada), estado.capture());
        assertThat(estado.getValue()).isEqualTo("ATRASADA");
    }

    @ParameterizedTest(name = "{0}: entrar un segundo antes de las {1} es puntual")
    @MethodSource("turnos")
    @DisplayName("V5: un segundo antes de la hora de entrada del turno es puntual")
    void entrada_un_segundo_antes_del_turno_es_puntual(
            String nombreTurno, LocalTime horaEntrada, LocalTime horaSalida) {
        when(turnoDao.buscarPorEmpleado(ID_EMPLEADO))
                .thenReturn(turno(nombreTurno, horaEntrada, horaSalida));
        LocalTime marcada = horaEntrada.minusSeconds(1);
        ArgumentCaptor<String> estado = ArgumentCaptor.forClass(String.class);

        servicio.marcarEntrada(ID_EMPLEADO, LUNES.atTime(marcada));

        verify(registroDao).insertarEntrada(eq(ID_EMPLEADO), eq(LUNES), eq(marcada), estado.capture());
        assertThat(estado.getValue()).isEqualTo("PUNTUAL");
    }

    // ------------------------------------------------------------------
    // V6 con turno asignado
    // ------------------------------------------------------------------

    @ParameterizedTest(name = "{0}: salir exactamente a las {2} es normal")
    @MethodSource("turnos")
    @DisplayName("V6: salir exactamente a la hora de salida del turno es normal")
    void salida_exacta_en_la_hora_del_turno_es_normal(
            String nombreTurno, LocalTime horaEntrada, LocalTime horaSalida) {
        when(turnoDao.buscarPorEmpleado(ID_EMPLEADO))
                .thenReturn(turno(nombreTurno, horaEntrada, horaSalida));
        when(registroDao.buscarPorEmpleadoYFecha(ID_EMPLEADO, LUNES))
                .thenReturn(registroConEntrada(LocalTime.of(6, 0)));
        ArgumentCaptor<LocalTime> hora = ArgumentCaptor.forClass(LocalTime.class);
        ArgumentCaptor<String> estado = ArgumentCaptor.forClass(String.class);

        servicio.marcarSalida(ID_EMPLEADO, LUNES.atTime(horaSalida));

        verify(registroDao).registrarSalida(eq(ID_EMPLEADO), eq(LUNES), hora.capture(), estado.capture());
        assertThat(hora.getValue()).isEqualTo(horaSalida);
        assertThat(estado.getValue()).isEqualTo("NORMAL");
    }

    @ParameterizedTest(name = "{0}: salir un segundo antes de las {2} es anticipada")
    @MethodSource("turnos")
    @DisplayName("V6: un segundo antes de la hora de salida del turno es anticipada")
    void salida_un_segundo_antes_del_turno_es_anticipada(
            String nombreTurno, LocalTime horaEntrada, LocalTime horaSalida) {
        when(turnoDao.buscarPorEmpleado(ID_EMPLEADO))
                .thenReturn(turno(nombreTurno, horaEntrada, horaSalida));
        when(registroDao.buscarPorEmpleadoYFecha(ID_EMPLEADO, LUNES))
                .thenReturn(registroConEntrada(LocalTime.of(6, 0)));
        LocalTime marcada = horaSalida.minusSeconds(1);
        ArgumentCaptor<String> estado = ArgumentCaptor.forClass(String.class);

        servicio.marcarSalida(ID_EMPLEADO, LUNES.atTime(marcada));

        verify(registroDao).registrarSalida(eq(ID_EMPLEADO), eq(LUNES), eq(marcada), estado.capture());
        assertThat(estado.getValue()).isEqualTo("ANTICIPADA");
    }

    @ParameterizedTest(name = "{0}: salir un segundo después de las {2} es normal")
    @MethodSource("turnos")
    @DisplayName("V6: un segundo después de la hora de salida del turno es normal")
    void salida_un_segundo_despues_del_turno_es_normal(
            String nombreTurno, LocalTime horaEntrada, LocalTime horaSalida) {
        when(turnoDao.buscarPorEmpleado(ID_EMPLEADO))
                .thenReturn(turno(nombreTurno, horaEntrada, horaSalida));
        when(registroDao.buscarPorEmpleadoYFecha(ID_EMPLEADO, LUNES))
                .thenReturn(registroConEntrada(LocalTime.of(6, 0)));
        LocalTime marcada = horaSalida.plusSeconds(1);
        ArgumentCaptor<String> estado = ArgumentCaptor.forClass(String.class);

        servicio.marcarSalida(ID_EMPLEADO, LUNES.atTime(marcada));

        verify(registroDao).registrarSalida(eq(ID_EMPLEADO), eq(LUNES), eq(marcada), estado.capture());
        assertThat(estado.getValue()).isEqualTo("NORMAL");
    }

    // ------------------------------------------------------------------
    // Sin turno o con turno incompleto: respaldo historico
    // ------------------------------------------------------------------

    @Test
    @DisplayName("Sin turno asignado, V5 usa el límite histórico de 09:30:00")
    void sin_turno_v5_usa_el_limite_historico() {
        when(turnoDao.buscarPorEmpleado(ID_EMPLEADO)).thenReturn(null);
        ArgumentCaptor<String> estado = ArgumentCaptor.forClass(String.class);

        servicio.marcarEntrada(ID_EMPLEADO, LUNES.atTime(9, 30, 1));

        verify(registroDao).insertarEntrada(
                eq(ID_EMPLEADO), eq(LUNES), eq(LocalTime.of(9, 30, 1)), estado.capture());
        assertThat(estado.getValue()).isEqualTo("ATRASADA");
    }

    @Test
    @DisplayName("Sin turno asignado, V6 usa el límite histórico de 17:30:00")
    void sin_turno_v6_usa_el_limite_historico() {
        when(turnoDao.buscarPorEmpleado(ID_EMPLEADO)).thenReturn(null);
        when(registroDao.buscarPorEmpleadoYFecha(ID_EMPLEADO, LUNES))
                .thenReturn(registroConEntrada(LocalTime.of(8, 0)));
        ArgumentCaptor<String> estado = ArgumentCaptor.forClass(String.class);

        servicio.marcarSalida(ID_EMPLEADO, LUNES.atTime(17, 29, 59));

        verify(registroDao).registrarSalida(
                eq(ID_EMPLEADO), eq(LUNES), eq(LocalTime.of(17, 29, 59)), estado.capture());
        assertThat(estado.getValue()).isEqualTo("ANTICIPADA");
    }

    @Test
    @DisplayName("Un turno con horas nulas también usa los límites históricos")
    void turno_incompleto_usa_los_limites_historicos() {
        when(turnoDao.buscarPorEmpleado(ID_EMPLEADO)).thenReturn(turno("Sin horas", null, null));
        ArgumentCaptor<String> estadoEntrada = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> estadoSalida = ArgumentCaptor.forClass(String.class);

        servicio.marcarEntrada(ID_EMPLEADO, LUNES.atTime(9, 30, 1));
        when(registroDao.buscarPorEmpleadoYFecha(ID_EMPLEADO, LUNES))
                .thenReturn(registroConEntrada(LocalTime.of(8, 0)));
        servicio.marcarSalida(ID_EMPLEADO, LUNES.atTime(17, 29, 59));

        verify(registroDao).insertarEntrada(
                eq(ID_EMPLEADO), eq(LUNES), eq(LocalTime.of(9, 30, 1)), estadoEntrada.capture());
        verify(registroDao).registrarSalida(
                eq(ID_EMPLEADO), eq(LUNES), eq(LocalTime.of(17, 29, 59)), estadoSalida.capture());
        assertThat(estadoEntrada.getValue()).isEqualTo("ATRASADA");
        assertThat(estadoSalida.getValue()).isEqualTo("ANTICIPADA");
    }

    @Test
    @DisplayName("El turno puede definir solo la entrada y conservar la salida histórica")
    void turno_parcial_combina_hora_propia_y_respaldo() {
        when(turnoDao.buscarPorEmpleado(ID_EMPLEADO))
                .thenReturn(turno("Parcial", LocalTime.of(7, 0), null));
        ArgumentCaptor<String> estadoEntrada = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> estadoSalida = ArgumentCaptor.forClass(String.class);

        servicio.marcarEntrada(ID_EMPLEADO, LUNES.atTime(7, 0));
        when(registroDao.buscarPorEmpleadoYFecha(ID_EMPLEADO, LUNES))
                .thenReturn(registroConEntrada(LocalTime.of(6, 0)));
        servicio.marcarSalida(ID_EMPLEADO, LUNES.atTime(17, 30));

        verify(registroDao).insertarEntrada(
                eq(ID_EMPLEADO), eq(LUNES), eq(LocalTime.of(7, 0)), estadoEntrada.capture());
        verify(registroDao).registrarSalida(
                eq(ID_EMPLEADO), eq(LUNES), eq(LocalTime.of(17, 30)), estadoSalida.capture());
        assertThat(estadoEntrada.getValue()).isEqualTo("PUNTUAL");
        assertThat(estadoSalida.getValue()).isEqualTo("NORMAL");
    }

    // ------------------------------------------------------------------
    // Feriados
    // ------------------------------------------------------------------

    @Test
    @DisplayName("Un feriado rechaza la entrada con un mensaje de negocio explícito")
    void entrada_en_feriado_se_rechaza() {
        when(feriadoDao.buscarPorFecha(LUNES))
                .thenReturn(new Feriado(1, LUNES, "Día de prueba"));

        assertThatThrownBy(() -> servicio.marcarEntrada(ID_EMPLEADO, LUNES.atTime(8, 0)))
                .isInstanceOf(ExcepcionNegocio.class)
                .hasMessageContaining("No se puede marcar la entrada")
                .hasMessageContaining("porque es feriado")
                .hasMessageContaining("Día de prueba");

        verifyNoInteractions(registroDao);
        verifyNoInteractions(turnoDao);
    }

    @Test
    @DisplayName("Un feriado rechaza la salida con un mensaje de negocio explícito")
    void salida_en_feriado_se_rechaza() {
        when(feriadoDao.buscarPorFecha(LUNES))
                .thenReturn(new Feriado(1, LUNES, "Día de prueba"));

        assertThatThrownBy(() -> servicio.marcarSalida(ID_EMPLEADO, LUNES.atTime(17, 45)))
                .isInstanceOf(ExcepcionNegocio.class)
                .hasMessageContaining("No se puede marcar la salida")
                .hasMessageContaining("porque es feriado")
                .hasMessageContaining("Día de prueba");

        verifyNoInteractions(registroDao);
        verifyNoInteractions(turnoDao);
    }

    @Test
    @DisplayName("Un fin de semana feriado se rechaza primero por V4")
    void sabado_feriado_prevalece_la_regla_de_fin_de_semana() {
        assertThatThrownBy(() -> servicio.marcarEntrada(ID_EMPLEADO, SABADO.atTime(8, 0)))
                .isInstanceOf(ExcepcionNegocio.class)
                .hasMessageStartingWith("V4");

        verifyNoInteractions(registroDao, turnoDao, feriadoDao);
    }

    @Test
    @DisplayName("Un día sin feriado registrado no bloquea la marcación")
    void dia_sin_feriado_no_bloquea_la_marcacion() {
        servicio.marcarEntrada(ID_EMPLEADO, LUNES.atTime(8, 0));

        verify(feriadoDao).buscarPorFecha(LUNES);
        verify(registroDao).insertarEntrada(
                eq(ID_EMPLEADO), eq(LUNES), eq(LocalTime.of(8, 0)), eq("PUNTUAL"));
    }

    private static Turno turno(String nombre, LocalTime horaEntrada, LocalTime horaSalida) {
        return new Turno(1, nombre, horaEntrada, horaSalida);
    }

    private static RegistroAsistencia registroConEntrada(LocalTime horaEntrada) {
        RegistroAsistencia registro = new RegistroAsistencia();
        registro.setIdEmpleado(ID_EMPLEADO);
        registro.setFecha(LUNES);
        registro.setHoraEntrada(horaEntrada);
        registro.setEstadoEntrada("PUNTUAL");
        return registro;
    }
}
