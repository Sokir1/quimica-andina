package cl.quimicaandina.asistencia.ui;

import java.awt.Component;
import java.awt.GraphicsEnvironment;
import java.io.BufferedWriter;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import javax.swing.JFileChooser;
import javax.swing.JTable;
import javax.swing.filechooser.FileNameExtensionFilter;
import javax.swing.table.TableModel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Exportación de una {@link JTable} a CSV UTF-8.
 *
 * <p>Respeta el orden y el filtro visibles en la tabla, escribe BOM para que
 * Excel reconozca los acentos y aplica el escapado de comillas de RFC 4180.</p>
 */
public final class ExportadorCsv {

    private static final Logger LOG = LoggerFactory.getLogger(ExportadorCsv.class);

    private ExportadorCsv() {
    }

    /**
     * Abre el selector de archivo y exporta la tabla.
     *
     * @return ruta escrita, o {@code null} si se canceló
     */
    public static Path exportarConDialogo(Component padre, JTable tabla, String nombreSugerido) {
        if (GraphicsEnvironment.isHeadless()) {
            return null;
        }
        JFileChooser selector = new JFileChooser();
        selector.setDialogTitle(Textos.t("admin.exportar.titulo"));
        selector.setApproveButtonText(Textos.t("admin.exportar.guardar"));
        selector.setAcceptAllFileFilterUsed(false);
        selector.setFileFilter(new FileNameExtensionFilter(Textos.t("admin.exportar.filtro"), "csv"));
        if (nombreSugerido != null && !nombreSugerido.isBlank()) {
            selector.setSelectedFile(new File(nombreSugerido));
        }
        if (selector.showSaveDialog(padre) != JFileChooser.APPROVE_OPTION) {
            return null;
        }
        Path ruta = selector.getSelectedFile().toPath();
        Path nombreArchivo = ruta.getFileName();
        String nombre = nombreArchivo == null ? "" : nombreArchivo.toString();
        if (!nombre.toLowerCase(Locale.ROOT).endsWith(".csv")) {
            ruta = Path.of(ruta.toString() + ".csv");
        }
        try {
            exportar(tabla, ruta);
            return ruta;
        } catch (IOException e) {
            LOG.error("No se pudo exportar la tabla a {}", ruta, e);
            Dialogos.mensaje(padre, Textos.t("admin.exportar.error.titulo"),
                    Textos.t("admin.exportar.error"), javax.swing.JOptionPane.ERROR_MESSAGE);
            return null;
        }
    }

    /** Escribe encabezados y filas visibles de la tabla. */
    public static void exportar(JTable tabla, Path ruta) throws IOException {
        TableModel modelo = tabla.getModel();
        try (BufferedWriter escritor = Files.newBufferedWriter(ruta, StandardCharsets.UTF_8)) {
            escritor.write('\uFEFF');
            int columnas = tabla.getColumnCount();
            for (int columna = 0; columna < columnas; columna++) {
                if (columna > 0) {
                    escritor.write(',');
                }
                escritor.write(escapar(tabla.getColumnName(columna)));
            }
            escritor.newLine();
            for (int filaVista = 0; filaVista < tabla.getRowCount(); filaVista++) {
                int filaModelo = tabla.convertRowIndexToModel(filaVista);
                for (int columna = 0; columna < columnas; columna++) {
                    if (columna > 0) {
                        escritor.write(',');
                    }
                    Object valor = modelo.getValueAt(filaModelo,
                            tabla.convertColumnIndexToModel(columna));
                    escritor.write(escapar(valor == null ? "" : valor.toString()));
                }
                escritor.newLine();
            }
        }
    }

    private static String escapar(String valor) {
        String texto = valor == null ? "" : valor;
        boolean necesitaComillas = texto.indexOf(',') >= 0
                || texto.indexOf('"') >= 0
                || texto.indexOf('\n') >= 0
                || texto.indexOf('\r') >= 0;
        if (!necesitaComillas) {
            return texto;
        }
        return '"' + texto.replace("\"", "\"\"") + '"';
    }
}
