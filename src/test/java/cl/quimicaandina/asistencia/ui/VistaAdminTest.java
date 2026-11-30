package cl.quimicaandina.asistencia.ui;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import cl.quimicaandina.asistencia.servicio.ReporteTabla;
import cl.quimicaandina.asistencia.servicio.ServicioReportes;
import cl.quimicaandina.asistencia.servicio.ServicioUsuarios;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.IntStream;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * Pruebas headless de {@link VistaAdmin}: paneles con datos de demostración y
 * carga de catálogos/tablas fuera del Event Dispatch Thread.
 */
@DisplayName("VistaAdmin: paneles y carga asincrona")
class VistaAdminTest {

    private static final DateTimeFormatter FECHA = DateTimeFormatter.ofPattern("yyyy-MM-dd");

    @BeforeAll
    static void prepararEntorno() {
        UiTestSupport.prepararEntorno();
    }

    @Test
    @DisplayName("El panel de demostracion llena las cinco pestanas sin base de datos")
    void panel_de_demostracion_llena_las_pestanas() throws Exception {
        VistaAdmin vista = (VistaAdmin) UiTestSupport.obtenerEnEdt(() -> VistaAdmin.crearDemo(0));

        assertThat(vista.getPestanas().getTabCount()).isEqualTo(5);
        assertThat(vista.getTablaEmpleados().getRowCount()).isEqualTo(9);
        assertThat(vista.getTablaAreas().getRowCount()).isEqualTo(4);
        assertThat(vista.getTablaTurnos().getRowCount()).isEqualTo(3);
        assertThat(vista.getValorActivos().getText()).isEqualTo("8");
        assertThat(vista.getContadorEmpleados().getText())
                .isEqualTo(Textos.t("admin.empleados.contador", 9));
        assertThat(vista.getPestanas().getSelectedIndex()).isZero();
    }

    @Test
    @DisplayName("La carga inicial usa los servicios fuera del EDT y llena las tablas")
    void carga_inicial_llena_las_tablas_fuera_del_edt() throws Exception {
        ServicioUsuarios servicio = mock(ServicioUsuarios.class);
        ServicioReportes reportes = mock(ServicioReportes.class);
        AtomicBoolean llamadaEnEdt = new AtomicBoolean();

        when(servicio.listarEmpleados()).thenAnswer(invocacion -> {
            registrarHilo(llamadaEnEdt);
            return DatosDemo.empleados();
        });
        when(servicio.listarAreas()).thenAnswer(invocacion -> {
            registrarHilo(llamadaEnEdt);
            return DatosDemo.areas();
        });
        when(servicio.listarTurnos()).thenAnswer(invocacion -> {
            registrarHilo(llamadaEnEdt);
            return DatosDemo.turnos();
        });
        when(reportes.registros(any(), any())).thenAnswer(invocacion -> {
            registrarHilo(llamadaEnEdt);
            return new ReporteTabla<>(
                    new String[] {"Fecha", "RUN", "Empleado", "Entrada", "Salida",
                        "Estado_entrada", "Estado_salida"},
                    registrosDemo());
        });
        when(reportes.atrasos(any(), any())).thenAnswer(invocacion -> {
            registrarHilo(llamadaEnEdt);
            return new ReporteTabla<>(
                    new String[] {"RUN", "Empleado", "Fecha", "Hora_entrada", "Turno",
                        "Hora_turno"},
                    atrasosDemo());
        });

        VistaAdmin vista = UiTestSupport.obtenerEnEdt(() -> new VistaAdmin(
                DatosDemo.administrador(), () -> {
                }, () -> {
                }, false, servicio, reportes));

        UiTestSupport.esperarHasta("tabla de empleados cargada",
                () -> vista.getTablaEmpleados().getRowCount() == 9);
        UiTestSupport.esperarHasta("tabla de areas cargada",
                () -> vista.getTablaAreas().getRowCount() == 4);
        UiTestSupport.esperarHasta("tabla de turnos cargada",
                () -> vista.getTablaTurnos().getRowCount() == 3);
        UiTestSupport.esperarHasta("tabla de registros cargada",
                () -> vista.getTablaRegistros().getRowCount() == 10);
        UiTestSupport.esperarHasta("tabla de reportes cargada",
                () -> vista.getTablaReportes().getRowCount() == 3);

        assertThat(llamadaEnEdt)
                .as("el servicio y el DAO no deben ejecutarse en el EDT")
                .isFalse();
        assertThat(vista.getValorActivos().getText()).isEqualTo("8");
        assertThat(vista.getContadorEmpleados().getText())
                .isEqualTo(Textos.t("admin.empleados.contador", 9));
        verify(servicio).listarEmpleados();
        verify(servicio).listarAreas();
        verify(servicio).listarTurnos();
        verify(reportes).atrasos(any(), any());
    }

    @Test
    @DisplayName("Reportes: combo, fechas y botones quedan bloqueados mientras carga")
    void reportes_bloquean_controles_durante_la_carga() throws Exception {
        ServicioUsuarios servicio = mock(ServicioUsuarios.class);
        ServicioReportes reportes = mock(ServicioReportes.class);
        CountDownLatch consultaIniciada = new CountDownLatch(1);
        CountDownLatch liberarConsulta = new CountDownLatch(1);

        when(servicio.listarEmpleados()).thenReturn(List.of());
        when(servicio.listarAreas()).thenReturn(List.of());
        when(servicio.listarTurnos()).thenReturn(List.of());
        when(reportes.registros(any(), any())).thenReturn(
                new ReporteTabla<ServicioReportes.RegistroDia>(new String[] {"Fecha"},
                        List.of()));
        when(reportes.atrasos(any(), any())).thenAnswer(invocacion -> {
            consultaIniciada.countDown();
            if (!liberarConsulta.await(5, TimeUnit.SECONDS)) {
                throw new IllegalStateException("La prueba no liberó la consulta de reporte.");
            }
            return new ReporteTabla<>(new String[] {"RUN", "Empleado", "Fecha",
                "Hora_entrada", "Turno", "Hora_turno"}, atrasosDemo());
        });

        LocalDate hoy = LocalDate.now();
        VistaAdmin vista = UiTestSupport.obtenerEnEdt(() -> new VistaAdmin(
                DatosDemo.administrador(), () -> {
                }, () -> {
                }, false, servicio, reportes));

        UiTestSupport.esperarHasta("consulta de reporte iniciada",
                () -> consultaIniciada.getCount() == 0);
        UiTestSupport.enEdt(() -> {
            assertThat(vista.getComboReporte().isEnabled())
                    .as("el combo no puede disparar otra consulta mientras carga")
                    .isFalse();
            assertThat(vista.getReporteDesde().isEnabled()).isFalse();
            assertThat(vista.getReporteHasta().isEnabled()).isFalse();
            assertThat(vista.getBotonActualizarReporte().isEnabled()).isFalse();
            assertThat(vista.getBotonExportarReporte().isEnabled()).isFalse();
            assertThat(vista.getReporteDesde().getText())
                    .isEqualTo(hoy.minusDays(30).format(FECHA));
            assertThat(vista.getReporteHasta().getText()).isEqualTo(hoy.format(FECHA));
        });

        liberarConsulta.countDown();

        UiTestSupport.esperarHasta("tabla de reportes cargada",
                () -> vista.getTablaReportes().getRowCount() == 3);
        UiTestSupport.esperarHasta("controles de reporte habilitados",
                () -> vista.getComboReporte().isEnabled()
                        && vista.getBotonActualizarReporte().isEnabled()
                        && vista.getReporteDesde().isEnabled());

        ArgumentCaptor<LocalDate> desde = ArgumentCaptor.forClass(LocalDate.class);
        ArgumentCaptor<LocalDate> hasta = ArgumentCaptor.forClass(LocalDate.class);
        verify(reportes, timeout(2_000)).atrasos(desde.capture(), hasta.capture());
        assertThat(desde.getValue()).isEqualTo(hoy.minusDays(30));
        assertThat(hasta.getValue()).isEqualTo(hoy);
    }

    private static List<ServicioReportes.RegistroDia> registrosDemo() {
        return IntStream.range(0, 10)
                .mapToObj(i -> new ServicioReportes.RegistroDia(
                        LocalDate.of(2026, 10, 5).plusDays(i), "DEMO-" + i,
                        "Empleado " + i, LocalTime.of(9, 0), LocalTime.of(17, 0),
                        "PUNTUAL", "NORMAL"))
                .toList();
    }

    private static List<ServicioReportes.Atraso> atrasosDemo() {
        return List.of(
                new ServicioReportes.Atraso("DEMO-1", "Ana Perez", LocalDate.of(2026, 10, 5),
                        LocalTime.of(9, 40), "Mañana estándar", LocalTime.of(8, 30)),
                new ServicioReportes.Atraso("DEMO-2", "Luis Soto", LocalDate.of(2026, 10, 6),
                        LocalTime.of(9, 45), "Mañana temprano", LocalTime.of(7, 0)),
                new ServicioReportes.Atraso("DEMO-3", "Ana Perez", LocalDate.of(2026, 10, 7),
                        LocalTime.of(9, 50), "Mañana estándar", LocalTime.of(8, 30)));
    }

    private static void registrarHilo(AtomicBoolean llamadaEnEdt) {
        if (SwingUtilities.isEventDispatchThread()) {
            llamadaEnEdt.set(true);
        }
    }
}
