package cl.quimicaandina.asistencia.servicio;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import cl.quimicaandina.asistencia.dao.RegistroDao;
import cl.quimicaandina.asistencia.modelo.RegistroAsistencia;
import cl.quimicaandina.asistencia.ui.ErroresUI;
import cl.quimicaandina.asistencia.ui.Textos;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * Pruebas de las reglas de negocio V1 a V6 de {@link ServicioAsistencia}.
 *
 * <p>Todas las pruebas usan un {@link RegistroDao} falso: no tocan la base de
 * datos y fijan el momento de la marcacion para no depender del reloj real.</p>
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("ServicioAsistencia: reglas V1 a V6")
class ServicioAsistenciaTest {

    private static final LocalDate LUNES = LocalDate.of(2026, 10, 5);
    private static final LocalDate MARTES = LocalDate.of(2026, 10, 6);
    private static final LocalDate SABADO = LocalDate.of(2026, 10, 3);
    private static final LocalDate DOMINGO = LocalDate.of(2026, 10, 4);

    @Mock
    private RegistroDao registroDao;

    private ServicioAsistencia servicio;

    @BeforeEach
    void crearServicio() {
        servicio = new ServicioAsistencia(registroDao);
    }

    // ------------------------------------------------------------------
    // Estado del dia: consulta de solo lectura del portal del trabajador
    // ------------------------------------------------------------------

    @Test
    @DisplayName("estadoDelDia devuelve el registro del dia y delega la consulta en el DAO")
    void estado_del_dia_devuelve_el_registro_del_dia() {
        RegistroAsistencia registro = registroConEntrada(LocalTime.of(8, 55));
        when(registroDao.buscarPorEmpleadoYFecha(7, LUNES)).thenReturn(registro);

        assertThat(servicio.estadoDelDia(7, LUNES)).isSameAs(registro);
        verify(registroDao).buscarPorEmpleadoYFecha(7, LUNES);
    }

    @Test
    @DisplayName("estadoDelDia devuelve null cuando el empleado aun no tiene registro")
    void estado_del_dia_sin_registro_devuelve_null() {
        when(registroDao.buscarPorEmpleadoYFecha(7, LUNES)).thenReturn(null);

        assertThat(servicio.estadoDelDia(7, LUNES)).isNull();
    }

    @Test
    @DisplayName("Parametro nulo: estadoDelDia sin fecha falla con NullPointerException")
    void estado_del_dia_con_fecha_nula_falla() {
        assertThatNullPointerException()
                .isThrownBy(() -> servicio.estadoDelDia(7, null));

        verifyNoInteractions(registroDao);
    }

    // ------------------------------------------------------------------
    // V1: doble entrada
    // ------------------------------------------------------------------

    @Test
    @DisplayName("V1: la segunda entrada del mismo dia falla por doble marcacion")
    void entrada_el_mismo_dia_falla_por_doble_marcacion() {
        when(registroDao.buscarPorEmpleadoYFecha(7, LUNES))
                .thenReturn(registroConEntrada(LocalTime.of(8, 55)));

        assertThatThrownBy(() -> servicio.marcarEntrada(7, LUNES.atTime(9, 10)))
                .isInstanceOf(ExcepcionNegocio.class)
                .hasMessageStartingWith("V1");

        verify(registroDao, never())
                .insertarEntrada(anyInt(), any(LocalDate.class), any(LocalTime.class), anyString());
    }

    @Test
    @DisplayName("V1 concurrente: el duplicado detectado por el DAO se muestra como error de negocio")
    void entrada_concurrente_muestra_el_error_de_negocio_y_no_el_de_conexion() {
        when(registroDao.buscarPorEmpleadoYFecha(7, LUNES)).thenReturn(null);
        doThrow(new ExcepcionNegocio("Ya existe un registro de entrada para hoy (" + LUNES
                + "). No se puede registrar una segunda entrada."))
                .when(registroDao).insertarEntrada(7, LUNES, LocalTime.of(9, 5), "PUNTUAL");

        Throwable error = catchThrowable(() -> servicio.marcarEntrada(7, LUNES.atTime(9, 5)));

        assertThat(error).isInstanceOf(ExcepcionNegocio.class);
        String mensaje = ErroresUI.mensaje(error);
        assertThat(mensaje).contains("Ya existe un registro de entrada para hoy");
        assertThat(mensaje).isNotEqualTo(Textos.t("comun.error.conexion"));
    }

    // ------------------------------------------------------------------
    // V2 y V3: salida sin entrada y doble salida
    // ------------------------------------------------------------------

    @Test
    @DisplayName("V2: marcar salida sin entrada registrada falla")
    void salida_sin_entrada_falla_por_falta_de_marcacion() {
        when(registroDao.buscarPorEmpleadoYFecha(7, LUNES)).thenReturn(null);

        assertThatThrownBy(() -> servicio.marcarSalida(7, LUNES.atTime(17, 45)))
                .isInstanceOf(ExcepcionNegocio.class)
                .hasMessageStartingWith("V2");

        verify(registroDao, never())
                .registrarSalida(anyInt(), any(LocalDate.class), any(LocalTime.class), anyString());
    }

    @Test
    @DisplayName("V3: la segunda salida del mismo dia falla por doble marcacion")
    void salida_duplicada_falla_por_doble_marcacion() {
        RegistroAsistencia registro = registroConEntrada(LocalTime.of(8, 30));
        registro.setHoraSalida(LocalTime.of(17, 45));
        registro.setEstadoSalida("NORMAL");
        when(registroDao.buscarPorEmpleadoYFecha(7, LUNES)).thenReturn(registro);

        assertThatThrownBy(() -> servicio.marcarSalida(7, LUNES.atTime(18, 0)))
                .isInstanceOf(ExcepcionNegocio.class)
                .hasMessageStartingWith("V3");

        verify(registroDao, never())
                .registrarSalida(anyInt(), any(LocalDate.class), any(LocalTime.class), anyString());
    }

    // ------------------------------------------------------------------
    // V4: fin de semana
    // ------------------------------------------------------------------

    @Test
    @DisplayName("V4: no se puede marcar entrada un sabado")
    void entrada_un_sabado_falla_por_fin_de_semana() {
        assertThatThrownBy(() -> servicio.marcarEntrada(7, SABADO.atTime(9, 0)))
                .isInstanceOf(ExcepcionNegocio.class)
                .hasMessageStartingWith("V4");

        verifyNoInteractions(registroDao);
    }

    @Test
    @DisplayName("V4: no se puede marcar entrada un domingo")
    void entrada_un_domingo_falla_por_fin_de_semana() {
        assertThatThrownBy(() -> servicio.marcarEntrada(7, DOMINGO.atTime(9, 0)))
                .isInstanceOf(ExcepcionNegocio.class)
                .hasMessageStartingWith("V4");

        verifyNoInteractions(registroDao);
    }

    @Test
    @DisplayName("V4: no se puede marcar salida un sabado")
    void salida_un_sabado_falla_por_fin_de_semana() {
        assertThatThrownBy(() -> servicio.marcarSalida(7, SABADO.atTime(17, 45)))
                .isInstanceOf(ExcepcionNegocio.class)
                .hasMessageStartingWith("V4");

        verifyNoInteractions(registroDao);
    }

    @Test
    @DisplayName("V4: no se puede marcar salida un domingo")
    void salida_un_domingo_falla_por_fin_de_semana() {
        assertThatThrownBy(() -> servicio.marcarSalida(7, DOMINGO.atTime(17, 45)))
                .isInstanceOf(ExcepcionNegocio.class)
                .hasMessageStartingWith("V4");

        verifyNoInteractions(registroDao);
    }

    // ------------------------------------------------------------------
    // V5: atraso si la entrada es posterior a 09:30:00
    // ------------------------------------------------------------------

    @Test
    @DisplayName("V5: entrar exactamente a las 09:30:00 es puntual")
    void entrada_a_las_nueve_y_treinta_en_punto_es_puntual() {
        ArgumentCaptor<LocalTime> hora = ArgumentCaptor.forClass(LocalTime.class);
        ArgumentCaptor<String> estado = ArgumentCaptor.forClass(String.class);

        String mensaje = servicio.marcarEntrada(7, LUNES.atTime(9, 30, 0));

        verify(registroDao).insertarEntrada(eq(7), eq(LUNES), hora.capture(), estado.capture());
        assertThat(hora.getValue()).isEqualTo(LocalTime.of(9, 30, 0));
        assertThat(estado.getValue()).isEqualTo("PUNTUAL");
        assertThat(mensaje).contains("Estado de entrada: PUNTUAL");
    }

    @Test
    @DisplayName("V5: entrar a las 09:30:01 ya es atraso")
    void entrada_a_las_nueve_y_treinta_y_un_segundo_es_atrasada() {
        ArgumentCaptor<LocalTime> hora = ArgumentCaptor.forClass(LocalTime.class);
        ArgumentCaptor<String> estado = ArgumentCaptor.forClass(String.class);

        String mensaje = servicio.marcarEntrada(7, LUNES.atTime(9, 30, 1));

        verify(registroDao).insertarEntrada(eq(7), eq(LUNES), hora.capture(), estado.capture());
        assertThat(hora.getValue()).isEqualTo(LocalTime.of(9, 30, 1));
        assertThat(estado.getValue()).isEqualTo("ATRASADA");
        assertThat(mensaje).contains("Estado de entrada: ATRASADA");
    }

    @Test
    @DisplayName("V5: entrar a las 09:29:59 es puntual")
    void entrada_antes_del_limite_es_puntual() {
        ArgumentCaptor<String> estado = ArgumentCaptor.forClass(String.class);

        servicio.marcarEntrada(7, LUNES.atTime(9, 29, 59));

        verify(registroDao)
                .insertarEntrada(eq(7), eq(LUNES), any(LocalTime.class), estado.capture());
        assertThat(estado.getValue()).isEqualTo("PUNTUAL");
    }

    // ------------------------------------------------------------------
    // V6: salida anticipada si es anterior a 17:30:00
    // ------------------------------------------------------------------

    @Test
    @DisplayName("V6: salir a las 17:29:59 es salida anticipada")
    void salida_antes_del_limite_es_anticipada() {
        when(registroDao.buscarPorEmpleadoYFecha(7, LUNES))
                .thenReturn(registroConEntrada(LocalTime.of(8, 30)));
        ArgumentCaptor<LocalTime> hora = ArgumentCaptor.forClass(LocalTime.class);
        ArgumentCaptor<String> estado = ArgumentCaptor.forClass(String.class);

        String mensaje = servicio.marcarSalida(7, LUNES.atTime(17, 29, 59));

        verify(registroDao).registrarSalida(eq(7), eq(LUNES), hora.capture(), estado.capture());
        assertThat(hora.getValue()).isEqualTo(LocalTime.of(17, 29, 59));
        assertThat(estado.getValue()).isEqualTo("ANTICIPADA");
        assertThat(mensaje).contains("Estado de salida: ANTICIPADA");
    }

    @Test
    @DisplayName("V6: salir exactamente a las 17:30:00 es normal")
    void salida_a_las_diecisiete_y_treinta_en_punto_es_normal() {
        when(registroDao.buscarPorEmpleadoYFecha(7, LUNES))
                .thenReturn(registroConEntrada(LocalTime.of(8, 30)));
        ArgumentCaptor<String> estado = ArgumentCaptor.forClass(String.class);

        String mensaje = servicio.marcarSalida(7, LUNES.atTime(17, 30, 0));

        verify(registroDao)
                .registrarSalida(eq(7), eq(LUNES), any(LocalTime.class), estado.capture());
        assertThat(estado.getValue()).isEqualTo("NORMAL");
        assertThat(mensaje).contains("Estado de salida: NORMAL");
    }

    // ------------------------------------------------------------------
    // Salida anterior (o igual) a la entrada
    // ------------------------------------------------------------------

    @Test
    @DisplayName("Una salida anterior a la entrada registrada falla")
    void salida_anterior_a_la_entrada_falla() {
        when(registroDao.buscarPorEmpleadoYFecha(7, LUNES))
                .thenReturn(registroConEntrada(LocalTime.of(9, 0)));

        assertThatThrownBy(() -> servicio.marcarSalida(7, LUNES.atTime(8, 59, 59)))
                .isInstanceOf(ExcepcionNegocio.class)
                .hasMessageContaining("posterior a la entrada");

        verify(registroDao, never())
                .registrarSalida(anyInt(), any(LocalDate.class), any(LocalTime.class), anyString());
    }

    @Test
    @DisplayName("Una salida a la misma hora que la entrada tambien falla")
    void salida_a_la_misma_hora_que_la_entrada_falla() {
        when(registroDao.buscarPorEmpleadoYFecha(7, LUNES))
                .thenReturn(registroConEntrada(LocalTime.of(9, 0)));

        assertThatThrownBy(() -> servicio.marcarSalida(7, LUNES.atTime(9, 0, 0)))
                .isInstanceOf(ExcepcionNegocio.class)
                .hasMessageContaining("posterior a la entrada");

        verify(registroDao, never())
                .registrarSalida(anyInt(), any(LocalDate.class), any(LocalTime.class), anyString());
    }

    // ------------------------------------------------------------------
    // Camino feliz
    // ------------------------------------------------------------------

    @Test
    @DisplayName("Camino feliz: la entrada habil se inserta como PUNTUAL")
    void entrada_habil_se_registra_como_puntual() {
        String mensaje = servicio.marcarEntrada(7, LUNES.atTime(8, 55, 12));

        verify(registroDao).insertarEntrada(7, LUNES, LocalTime.of(8, 55, 12), "PUNTUAL");
        assertThat(mensaje)
                .contains("Entrada registrada el " + LUNES)
                .contains("08:55:12")
                .contains("PUNTUAL");
    }

    @Test
    @DisplayName("Camino feliz: la salida habil se actualiza como NORMAL")
    void salida_habil_se_registra_como_normal() {
        when(registroDao.buscarPorEmpleadoYFecha(7, LUNES))
                .thenReturn(registroConEntrada(LocalTime.of(8, 30)));

        String mensaje = servicio.marcarSalida(7, LUNES.atTime(17, 45, 0));

        verify(registroDao).registrarSalida(7, LUNES, LocalTime.of(17, 45, 0), "NORMAL");
        assertThat(mensaje)
                .contains("Salida registrada el " + LUNES)
                .contains("17:45")
                .contains("NORMAL");
    }

    // ------------------------------------------------------------------
    // Parametros invalidos y empleado inexistente
    // ------------------------------------------------------------------

    @Test
    @DisplayName("Parametro nulo: marcar entrada sin momento falla con NullPointerException")
    void entrada_con_momento_nulo_falla() {
        assertThatNullPointerException()
                .isThrownBy(() -> servicio.marcarEntrada(7, (LocalDateTime) null));

        verifyNoInteractions(registroDao);
    }

    @Test
    @DisplayName("Parametro nulo: marcar salida sin momento falla con NullPointerException")
    void salida_con_momento_nulo_falla() {
        assertThatNullPointerException()
                .isThrownBy(() -> servicio.marcarSalida(7, (LocalDateTime) null));

        verifyNoInteractions(registroDao);
    }

    @Test
    @DisplayName("Empleado inexistente: el servicio delega la validacion en el DAO y la FK")
    void entrada_de_empleado_inexistente_delega_la_validacion_en_el_dao() {
        // El servicio no verifica que el empleado exista: si el DAO no encuentra
        // registro, inserta igualmente y la FK de la base es la ultima barrera.
        servicio.marcarEntrada(999, MARTES.atTime(9, 0));

        verify(registroDao).insertarEntrada(999, MARTES, LocalTime.of(9, 0), "PUNTUAL");
    }

    /** Registro con entrada cargada y salida aun pendiente. */
    private static RegistroAsistencia registroConEntrada(LocalTime horaEntrada) {
        RegistroAsistencia registro = new RegistroAsistencia();
        registro.setIdEmpleado(7);
        registro.setFecha(LUNES);
        registro.setHoraEntrada(horaEntrada);
        registro.setEstadoEntrada("PUNTUAL");
        return registro;
    }
}
