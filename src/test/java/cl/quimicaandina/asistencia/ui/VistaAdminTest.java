package cl.quimicaandina.asistencia.ui;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import cl.quimicaandina.asistencia.dao.RegistroDao;
import cl.quimicaandina.asistencia.dao.ResultadoTabla;
import cl.quimicaandina.asistencia.servicio.ServicioUsuarios;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Pruebas headless de {@link VistaAdmin}: paneles con datos de demostración y
 * carga de catálogos/tablas fuera del Event Dispatch Thread.
 */
@DisplayName("VistaAdmin: paneles y carga asincrona")
class VistaAdminTest {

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
    @DisplayName("La carga inicial usa el servicio y el DAO fuera del EDT y llena las tablas")
    void carga_inicial_llena_las_tablas_fuera_del_edt() throws Exception {
        ServicioUsuarios servicio = mock(ServicioUsuarios.class);
        RegistroDao dao = mock(RegistroDao.class);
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
        when(dao.consultaTabla(anyString())).thenAnswer(invocacion -> {
            registrarHilo(llamadaEnEdt);
            String sql = invocacion.getArgument(0);
            if (sql.contains("vw_reporte_atrasos")) {
                return DatosDemo.reporteAtrasos();
            }
            if (sql.contains("BETWEEN")) {
                return DatosDemo.registros();
            }
            return new ResultadoTabla(new String[] {"valor"}, List.of());
        });

        VistaAdmin vista = UiTestSupport.obtenerEnEdt(() -> new VistaAdmin(
                DatosDemo.administrador(), () -> {
                }, () -> {
                }, false, servicio, dao));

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
    }

    private static void registrarHilo(AtomicBoolean llamadaEnEdt) {
        if (SwingUtilities.isEventDispatchThread()) {
            llamadaEnEdt.set(true);
        }
    }
}
