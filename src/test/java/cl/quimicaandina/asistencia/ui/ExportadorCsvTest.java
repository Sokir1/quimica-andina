package cl.quimicaandina.asistencia.ui;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import javax.swing.JTable;
import javax.swing.RowFilter;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.TableRowSorter;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Pruebas de {@link ExportadorCsv}: escapado RFC 4180, BOM UTF-8 y respeto del
 * orden y filtro visibles de la tabla.
 */
@DisplayName("ExportadorCsv: escapado, BOM y orden visible")
class ExportadorCsvTest {

    @TempDir
    Path directorioTemporal;

    @BeforeAll
    static void prepararEntorno() {
        UiTestSupport.prepararEntorno();
    }

    @Test
    @DisplayName("Las comillas, comas y saltos de línea se escapan segun RFC 4180")
    void escapa_comillas_comas_y_saltos_de_linea() throws Exception {
        JTable tabla = UiTestSupport.obtenerEnEdt(() -> {
            DefaultTableModel modelo = new DefaultTableModel(
                    new Object[] {"Nombre", "Detalle", "Monto"}, 0);
            modelo.addRow(new Object[] {"Ana", "Química, Andina", "1"});
            modelo.addRow(new Object[] {"Luis \"Lucho\"", "linea1\nlinea2", "2"});
            modelo.addRow(new Object[] {"Sin comillas", "texto plano", "3"});
            return new JTable(modelo);
        });
        Path destino = directorioTemporal.resolve("reporte.csv");

        ExportadorCsv.exportar(tabla, destino);

        String texto = Files.readString(destino, StandardCharsets.UTF_8);
        String salto = System.lineSeparator();
        String esperado = "\uFEFFNombre,Detalle,Monto" + salto
                + "Ana,\"Química, Andina\",1" + salto
                + "\"Luis \"\"Lucho\"\"\",\"linea1\nlinea2\",2" + salto
                + "Sin comillas,texto plano,3" + salto;
        assertThat(texto).isEqualTo(esperado);
        assertThat(texto).startsWith("\uFEFF");
    }

    @Test
    @DisplayName("El CSV respeta el orden de la vista y omite las filas filtradas")
    void respeta_orden_y_filtro_visibles() throws Exception {
        JTable tabla = UiTestSupport.obtenerEnEdt(() -> {
            DefaultTableModel modelo = new DefaultTableModel(
                    new Object[] {"Empleado", "Cargo"}, 0);
            modelo.addRow(new Object[] {"Ana", "Operaria"});
            modelo.addRow(new Object[] {"Bruno", "Analista"});
            modelo.addRow(new Object[] {"Carla", "Supervisora"});
            JTable jtable = new JTable(modelo);
            TableRowSorter<DefaultTableModel> sorter = new TableRowSorter<>(modelo);
            sorter.setRowFilter(RowFilter.regexFilter("^(Ana|Carla)$", 0));
            jtable.setRowSorter(sorter);
            return jtable;
        });
        Path destino = directorioTemporal.resolve("orden.csv");

        ExportadorCsv.exportar(tabla, destino);

        List<String> lineas = Files.readAllLines(destino, StandardCharsets.UTF_8);
        assertThat(lineas).hasSize(3);
        assertThat(lineas.get(0)).isEqualTo("\uFEFFEmpleado,Cargo");
        assertThat(lineas.get(1)).isEqualTo("Ana,Operaria");
        assertThat(lineas.get(2)).isEqualTo("Carla,Supervisora");
    }

    @Test
    @DisplayName("Una tabla vacia exporta solo los encabezados")
    void tabla_vacia_exporta_encabezados() throws Exception {
        JTable tabla = UiTestSupport.obtenerEnEdt(() -> new JTable(
                new DefaultTableModel(new Object[] {"RUN", "Nombre"}, 0)));
        Path destino = directorioTemporal.resolve("vacio.csv");

        ExportadorCsv.exportar(tabla, destino);

        assertThat(Files.readString(destino, StandardCharsets.UTF_8))
                .isEqualTo("\uFEFFRUN,Nombre" + System.lineSeparator());
    }
}
