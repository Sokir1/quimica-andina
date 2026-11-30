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
import java.util.regex.Pattern;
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
 * Excel reconozca los acentos, aplica el escapado de comillas de RFC 4180 y
 * neutraliza las celdas que una hoja de cálculo interpretaría como fórmula.</p>
 */
public final class ExportadorCsv {

    /**
     * Convención anti fórmula (CSV injection): a toda celda cuyo primer carácter
     * no blanco sea {@code =}, {@code +}, {@code -} o {@code @} se le antepone un
     * apóstrofo ({@code '}). Excel y LibreOffice lo tratan como prefijo de texto,
     * así que el contenido se muestra tal cual y nunca se evalúa como fórmula.
     * Se elige el apóstrofo y no un espacio porque los importadores suelen
     * recortar los espacios iniciales y volver a exponer el carácter peligroso.
     *
     * <p>La comprobación ignora los espacios, tabuladores y saltos de línea
     * iniciales, ya que un importador puede recortarlos antes de evaluar la
     * celda. La neutralización se aplica por igual a encabezados y datos, y se
     * hace antes del escapado RFC 4180, de modo que la comilla simple queda
     * dentro de las comillas dobles cuando la celda también las necesita.</p>
     */
    private static final char PREFIJO_TEXTO = '\'';

    /** Caracteres con los que una hoja de cálculo inicia una fórmula. */
    private static final String PREFIJOS_FORMULA = "=+-@";

    /**
     * Excepción documentada para los falsos positivos legítimos: un número
     * negativo escrito como texto ({@code -1500}, {@code -12.50},
     * {@code -1.234,56}) es un dato numérico, no una fórmula, y se exporta sin
     * apóstrofo para no romper sumas ni tablas dinámicas. Solo se aceptan
     * dígitos, un separador decimal y separadores de miles; cualquier otra cosa
     * que empiece con {@code -} (por ejemplo {@code -2+3}) sí se neutraliza.
     *
     * <p>No hay excepción para {@code +}: un valor que empieza con {@code +} se
     * neutraliza siempre, porque el formato habitual de los datos de la
     * aplicación no usa el signo más y en una hoja de cálculo sí puede iniciar
     * una fórmula. Las fechas con guion ({@code 2026-11-29}, {@code 29-11-2026})
     * empiezan con un dígito, por lo que nunca pasan por esta rama y se exportan
     * intactas; una fecha invertida que empezara con {@code -} se neutraliza
     * como cualquier otro texto.</p>
     */
    private static final Pattern NUMERO_NEGATIVO = Pattern.compile(
            "-\\d+(?:[.,]\\d+)?|-\\d{1,3}(?:[.,]\\d{3})+(?:[.,]\\d+)?");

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

    /**
     * Escapa una celda: primero neutraliza fórmulas y después aplica RFC 4180.
     *
     * <p>El orden importa: se neutraliza antes de escapar para que el apóstrofo
     * sea el primer carácter de la celda, y quede dentro de las comillas dobles
     * cuando esta también las necesite.</p>
     */
    private static String escapar(String valor) {
        String texto = neutralizarFormula(valor == null ? "" : valor);
        boolean necesitaComillas = texto.indexOf(',') >= 0
                || texto.indexOf('"') >= 0
                || texto.indexOf('\n') >= 0
                || texto.indexOf('\r') >= 0;
        if (!necesitaComillas) {
            return texto;
        }
        return '"' + texto.replace("\"", "\"\"") + '"';
    }

    /**
     * Antepone {@link #PREFIJO_TEXTO} cuando la celda empezaría una fórmula.
     *
     * <p>Se mira el primer carácter no blanco; el apóstrofo se antepone al texto
     * original completo, conservando sus espacios iniciales. Los números
     * negativos descritos en {@link #NUMERO_NEGATIVO} quedan exentos.</p>
     */
    private static String neutralizarFormula(String texto) {
        int inicio = 0;
        while (inicio < texto.length() && Character.isWhitespace(texto.charAt(inicio))) {
            inicio++;
        }
        if (inicio == texto.length() || PREFIJOS_FORMULA.indexOf(texto.charAt(inicio)) < 0) {
            return texto;
        }
        String contenido = texto.substring(inicio);
        if (contenido.charAt(0) == '-' && NUMERO_NEGATIVO.matcher(contenido).matches()) {
            return texto;
        }
        return PREFIJO_TEXTO + texto;
    }
}
