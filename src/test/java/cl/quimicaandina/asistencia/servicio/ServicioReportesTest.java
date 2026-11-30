package cl.quimicaandina.asistencia.servicio;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import cl.quimicaandina.asistencia.dao.RegistroDao;
import cl.quimicaandina.asistencia.modelo.ResultadoTabla;
import cl.quimicaandina.asistencia.servicio.ServicioReportes.Atraso;
import cl.quimicaandina.asistencia.servicio.ServicioReportes.Inasistencia;
import cl.quimicaandina.asistencia.servicio.ServicioReportes.RegistroDia;
import cl.quimicaandina.asistencia.servicio.ServicioReportes.ResumenEmpleado;
import cl.quimicaandina.asistencia.servicio.ServicioReportes.SalidaAnticipada;
import java.math.BigDecimal;
import java.sql.Time;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * Pruebas de {@link ServicioReportes}: construcción de SQL con fechas
 * opcionales, mapeo de filas JDBC a registros tipados y validación del rango.
 *
 * <p>El DAO se reemplaza con Mockito; la semántica del {@code LEFT JOIN} se
 * verifica en {@link ServicioReportesH2Test} ejecutando las consultas reales
 * contra H2.</p>
 */
@DisplayName("ServicioReportes: SQL tipado, fechas y mapeo")
class ServicioReportesTest {

    private static final LocalDate LUNES = LocalDate.of(2026, 10, 5);
    private static final LocalDate MARTES = LocalDate.of(2026, 10, 6);
    private static final LocalDate VIERNES = LocalDate.of(2026, 10, 2);
    private static final LocalDate SABADO = LocalDate.of(2026, 10, 3);
    private static final LocalDate DOMINGO = LocalDate.of(2026, 10, 4);

    private RegistroDao registroDao;
    private ServicioReportes servicio;

    @BeforeEach
    void prepararServicio() {
        registroDao = mock(RegistroDao.class);
        servicio = new ServicioReportes(registroDao);
    }

    // ------------------------------------------------------------------
    // Atrasos y salidas
    // ------------------------------------------------------------------

    @Test
    @DisplayName("Atrasos: sin rango no agrega filtros y mapea horas JDBC")
    void atrasos_sin_rango_mapea_filas_tipadas() {
        when(registroDao.consultaTabla(anyString(), anyList())).thenReturn(tabla(
                new String[] {"run", "empleado", "fecha", "hora_entrada",
                    "nombre_turno", "hora_turno"},
                new Object[] {"12.345.678-9", "Ana Perez", java.sql.Date.valueOf(LUNES),
                    Time.valueOf(LocalTime.of(9, 40)), "Manana estandar",
                    Time.valueOf(LocalTime.of(8, 30))}));

        ReporteTabla<Atraso> reporte = servicio.atrasos(null, null);

        assertThat(reporte.filas()).containsExactly(new Atraso("12.345.678-9", "Ana Perez",
                LUNES, LocalTime.of(9, 40), "Manana estandar", LocalTime.of(8, 30)));
        assertThat(reporte.columnas()).contains("RUN", "Empleado", "Fecha");

        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<Object>> parametros = ArgumentCaptor.forClass(List.class);
        verify(registroDao).consultaTabla(sql.capture(), parametros.capture());
        assertThat(sql.getValue())
                .contains("FROM vw_reporte_atrasos")
                .doesNotContain("BETWEEN ?")
                .doesNotContain(">= ?")
                .doesNotContain("<= ?");
        assertThat(parametros.getValue()).isEmpty();
    }

    @Test
    @DisplayName("Atrasos: con rango usa BETWEEN y parámetros de fecha")
    void atrasos_con_rango_usa_parametros() {
        when(registroDao.consultaTabla(anyString(), anyList()))
                .thenReturn(tabla(new String[] {"run", "empleado", "fecha",
                    "hora_entrada", "nombre_turno", "hora_turno"}));

        servicio.atrasos(LUNES, MARTES);

        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<Object>> parametros = ArgumentCaptor.forClass(List.class);
        verify(registroDao).consultaTabla(sql.capture(), parametros.capture());
        assertThat(sql.getValue()).contains("fecha BETWEEN ? AND ?");
        assertThat(parametros.getValue()).containsExactly(LUNES, MARTES);
    }

    @Test
    @DisplayName("Atrasos: un solo extremo se acota al tope de 366 días")
    void atrasos_con_un_solo_extremo() {
        when(registroDao.consultaTabla(anyString(), anyList()))
                .thenReturn(tabla(new String[] {"run", "empleado", "fecha",
                    "hora_entrada", "nombre_turno", "hora_turno"}));

        servicio.atrasos(LUNES, null);
        servicio.atrasos(null, MARTES);

        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<Object>> parametros = ArgumentCaptor.forClass(List.class);
        verify(registroDao, org.mockito.Mockito.times(2))
                .consultaTabla(sql.capture(), parametros.capture());
        assertThat(sql.getAllValues().get(0))
                .contains("fecha >= ?")
                .doesNotContain("BETWEEN ?");
        assertThat(sql.getAllValues().get(1)).contains("fecha BETWEEN ? AND ?");
        assertThat(parametros.getAllValues().get(0)).containsExactly(LUNES);
        assertThat(parametros.getAllValues().get(1)).containsExactly(
                MARTES.minusDays(ServicioReportes.DIAS_MAXIMOS_REPORTE), MARTES);
    }

    @Test
    @DisplayName("Salidas anticipadas: mapea la hora de salida y el turno")
    void salidas_anticipadas_mapea_filas() {
        when(registroDao.consultaTabla(anyString(), anyList())).thenReturn(tabla(
                new String[] {"run", "empleado", "fecha", "hora_salida",
                    "nombre_turno", "hora_turno"},
                new Object[] {"1-9", "Luis Soto", java.sql.Date.valueOf(MARTES),
                    Time.valueOf(LocalTime.of(16, 0)), "Manana estandar",
                    Time.valueOf(LocalTime.of(17, 30))}));

        ReporteTabla<SalidaAnticipada> reporte = servicio.salidasAnticipadas(null, null);

        assertThat(reporte.filas()).containsExactly(new SalidaAnticipada("1-9", "Luis Soto",
                MARTES, LocalTime.of(16, 0), "Manana estandar", LocalTime.of(17, 30)));
    }

    // ------------------------------------------------------------------
    // Inasistencias y registros
    // ------------------------------------------------------------------

    @Test
    @DisplayName("Inasistencias: filtra por d.fecha y mapea la fecha faltante")
    void inasistencias_filtra_por_la_fecha_del_calendario() {
        when(registroDao.consultaTabla(anyString(), anyList())).thenReturn(tabla(
                new String[] {"RUN", "Empleado", "Fecha_faltante"},
                new Object[] {"1-9", "Ana Perez", java.sql.Date.valueOf(LUNES)}));

        ReporteTabla<Inasistencia> reporte = servicio.inasistencias(LUNES, LUNES);

        assertThat(reporte.filas()).containsExactly(
                new Inasistencia("1-9", "Ana Perez", LUNES));
        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<Object>> parametros = ArgumentCaptor.forClass(List.class);
        verify(registroDao).consultaTabla(sql.capture(), parametros.capture());
        assertThat(sql.getValue())
                .contains("LEFT JOIN registro_asistencia r")
                .contains("d.fecha BETWEEN ? AND ?")
                .contains("d.fecha >= e.fecha_contratacion")
                .contains("NOT EXISTS (SELECT 1 FROM feriado f WHERE f.fecha = d.fecha)")
                .doesNotContain("DAYOFWEEK");
        assertThat(parametros.getValue()).containsExactly(LUNES, LUNES);
    }

    @Test
    @DisplayName("Inasistencias: descarta sábado y domingo en Java, sin depender del SQL")
    void inasistencias_descartan_fin_de_semana_en_java() {
        when(registroDao.consultaTabla(anyString(), anyList())).thenReturn(tabla(
                new String[] {"RUN", "Empleado", "Fecha_faltante"},
                new Object[] {"1-9", "Ana Perez", java.sql.Date.valueOf(VIERNES)},
                new Object[] {"1-9", "Ana Perez", java.sql.Date.valueOf(SABADO)},
                new Object[] {"1-9", "Ana Perez", java.sql.Date.valueOf(DOMINGO)},
                new Object[] {"1-9", "Ana Perez", java.sql.Date.valueOf(LUNES)}));

        ReporteTabla<Inasistencia> reporte = servicio.inasistencias(VIERNES, LUNES);

        assertThat(reporte.filas()).containsExactly(
                new Inasistencia("1-9", "Ana Perez", VIERNES),
                new Inasistencia("1-9", "Ana Perez", LUNES));
    }

    @Test
    @DisplayName("Registros: sin rango devuelve toda la historia y mapea nulos")
    void registros_mapea_columnas_y_nulos() {
        when(registroDao.consultaTabla(anyString(), anyList())).thenReturn(tabla(
                new String[] {"fecha", "run", "empleado", "hora_entrada", "hora_salida",
                    "estado_entrada", "estado_salida"},
                new Object[] {java.sql.Date.valueOf(LUNES), "1-9", "Ana Perez",
                    Time.valueOf(LocalTime.of(9, 15)), null, "PUNTUAL", null}));

        ReporteTabla<RegistroDia> reporte = servicio.registros(null, null);

        assertThat(reporte.filas()).containsExactly(new RegistroDia(LUNES, "1-9", "Ana Perez",
                LocalTime.of(9, 15), null, "PUNTUAL", null));
    }

    // ------------------------------------------------------------------
    // Resumen
    // ------------------------------------------------------------------

    @Test
    @DisplayName("Resumen: calcula el porcentaje con los días del período y mapea métricas")
    void resumen_consulta_dias_y_mapea_metricas() {
        when(registroDao.consultaTabla(contains("COUNT(DISTINCT fecha)"), anyList()))
                .thenReturn(tabla(new String[] {"dias"}, new Object[] {3}));
        when(registroDao.consultaTabla(contains("AS dias_registrados"), anyList()))
                .thenReturn(tabla(
                        new String[] {"id_empleado", "run", "empleado", "nombre_area",
                            "nombre_turno", "dias_registrados", "entradas_atrasadas",
                            "salidas_anticipadas", "salidas_sin_marcar",
                            "porcentaje_asistencia", "minutos_atraso_acumulados"},
                        new Object[] {2, "1-9", "Luis Soto", "Ventas", "Manana estandar",
                            2, 1, 1, 1, new BigDecimal("66.7"), 70L}));

        ReporteTabla<ResumenEmpleado> reporte = servicio.resumen(LUNES, MARTES);

        assertThat(reporte.filas()).containsExactly(new ResumenEmpleado(2, "1-9", "Luis Soto",
                "Ventas", "Manana estandar", 2, 1, 1, 1, 66.7, 70));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<Object>> parametros = ArgumentCaptor.forClass(List.class);
        verify(registroDao).consultaTabla(contains("AS dias_registrados"), parametros.capture());
        assertThat(parametros.getValue()).containsExactly(3, LUNES, MARTES);
    }

    @Test
    @DisplayName("Resumen: un empleado sin registros conserva salidas sin marcar en cero")
    void resumen_sin_registros_no_inventa_salidas_sin_marcar() {
        when(registroDao.consultaTabla(contains("COUNT(DISTINCT fecha)"), anyList()))
                .thenReturn(tabla(new String[] {"dias"}, new Object[] {2}));
        when(registroDao.consultaTabla(contains("AS dias_registrados"), anyList()))
                .thenReturn(tabla(
                        new String[] {"id_empleado", "run", "empleado", "nombre_area",
                            "nombre_turno", "dias_registrados", "entradas_atrasadas",
                            "salidas_anticipadas", "salidas_sin_marcar",
                            "porcentaje_asistencia", "minutos_atraso_acumulados"},
                        new Object[] {1, "1-9", "Ana Perez", "Ventas", "Manana estandar",
                            0, 0, 0, 0, new BigDecimal("0.0"), 0L}));

        ReporteTabla<ResumenEmpleado> reporte = servicio.resumen(null, null);

        assertThat(reporte.filas()).singleElement()
                .extracting(ResumenEmpleado::salidasSinMarcar)
                .isEqualTo(0);
    }

    @Test
    @DisplayName("Resumen: porcentaje nulo cuando no hay días con registros")
    void resumen_sin_dias_deja_el_porcentaje_nulo() {
        when(registroDao.consultaTabla(contains("COUNT(DISTINCT fecha)"), anyList()))
                .thenReturn(tabla(new String[] {"dias"}, new Object[] {0}));
        when(registroDao.consultaTabla(contains("AS dias_registrados"), anyList()))
                .thenReturn(tabla(
                        new String[] {"id_empleado", "run", "empleado", "nombre_area",
                            "nombre_turno", "dias_registrados", "entradas_atrasadas",
                            "salidas_anticipadas", "salidas_sin_marcar",
                            "porcentaje_asistencia", "minutos_atraso_acumulados"},
                        new Object[] {1, "1-9", "Ana Perez", "Ventas", "Manana estandar",
                            0, 0, 0, 0, null, 0L}));

        ReporteTabla<ResumenEmpleado> reporte = servicio.resumen(null, null);

        assertThat(reporte.filas()).singleElement()
                .extracting(ResumenEmpleado::porcentajeAsistencia)
                .isNull();
    }

    // ------------------------------------------------------------------
    // Borde y adaptador de tabla
    // ------------------------------------------------------------------

    @Test
    @DisplayName("Un rango invertido se rechaza sin consultar el DAO")
    void rango_invertido_falla() {
        assertThatThrownBy(() -> servicio.atrasos(MARTES, LUNES))
                .isInstanceOf(ExcepcionNegocio.class)
                .hasMessageContaining("no puede ser posterior");

        verifyNoInteractions(registroDao);
    }

    @Test
    @DisplayName("Un reporte vacío conserva sus columnas y no consulta dos veces")
    void reporte_vacio_conserva_columnas() {
        when(registroDao.consultaTabla(anyString(), anyList()))
                .thenReturn(tabla(new String[] {"run", "empleado", "fecha",
                    "hora_entrada", "nombre_turno", "hora_turno"}));

        ReporteTabla<Atraso> reporte = servicio.atrasos(null, null);

        assertThat(reporte.filas()).isEmpty();
        assertThat(reporte.columnas()).containsExactly(
                "RUN", "Empleado", "Fecha", "Hora_entrada", "Turno", "Hora_turno");
        assertThat(reporte.aResultadoTabla().getFilas()).isEmpty();
        verify(registroDao, org.mockito.Mockito.times(1))
                .consultaTabla(anyString(), anyList());
    }

    private static ResultadoTabla tabla(String[] columnas, Object[]... filas) {
        return new ResultadoTabla(columnas, List.of(filas));
    }
}
