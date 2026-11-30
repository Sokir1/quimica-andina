package cl.quimicaandina.asistencia.ui;

import java.awt.Component;
import java.awt.Container;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import javax.imageio.ImageIO;
import javax.swing.JPanel;

/**
 * Genera las capturas reales del README en modo headless.
 *
 * <p>No abre ventanas ni usa {@link java.awt.Robot}: construye el panel de
 * contenido de cada ventana con datos de demostración, lo dispone a 1280×800 y
 * lo pinta sobre un {@link BufferedImage}. Los PNG quedan en
 * {@code docs/screenshots/}.</p>
 *
 * <p>Uso (el fat jar incluye FlatLaf y SLF4J; {@code target/classes} solo no
 * alcanza para ejecutar el generador):</p>
 * <pre>
 * .\mvnw.cmd -B -DskipTests package
 * $jar = (Get-ChildItem target\asistencia-*-jar-with-dependencies.jar |
 *         Sort-Object LastWriteTime | Select-Object -Last 1).FullName
 * java "-Djava.awt.headless=true" -cp $jar `
 *      cl.quimicaandina.asistencia.ui.Capturas
 * </pre>
 */
public final class Capturas {

    private static final int ANCHO = 1280;
    private static final int ALTO = 800;
    private static final long TAMANO_MINIMO = 20L * 1024L;

    private Capturas() {
    }

    public static void main(String[] args) {
        System.setProperty("java.awt.headless", "true");
        System.setProperty("sun.java2d.uiScale", "1");
        try {
            generar();
        } catch (IOException | RuntimeException e) {
            System.err.println("No se pudieron generar las capturas: " + e.getMessage());
            e.printStackTrace(System.err);
            System.exit(1);
        }
        System.exit(0);
    }

    public static void generar() throws IOException {
        Path directorio = Path.of("docs", "screenshots");
        Files.createDirectories(directorio);

        Tema.aplicar(false);
        guardar(VentanaLogin.crearPanelDemo(), directorio.resolve("login.png"));
        guardar(VentanaTrabajador.crearPanelDemo(), directorio.resolve("trabajador.png"));
        guardar(VentanaAdmin.crearPanelDemo(), directorio.resolve("admin-empleados.png"));
        guardar(VentanaAdmin.crearPanelDemoRegistros(), directorio.resolve("admin-registros.png"));

        Tema.aplicar(true);
        guardar(VentanaLogin.crearPanelDemo(), directorio.resolve("login-oscuro.png"));

        List<Path> archivos = List.of(
                directorio.resolve("login.png"),
                directorio.resolve("trabajador.png"),
                directorio.resolve("admin-empleados.png"),
                directorio.resolve("admin-registros.png"),
                directorio.resolve("login-oscuro.png"));
        for (Path archivo : archivos) {
            long tamano = Files.size(archivo);
            if (tamano < TAMANO_MINIMO) {
                throw new IllegalStateException("La captura " + archivo
                        + " pesa solo " + tamano + " bytes (se esperaban más de "
                        + TAMANO_MINIMO + ").");
            }
        }
    }

    private static void guardar(JPanel panel, Path ruta) throws IOException {
        panel.setSize(ANCHO, ALTO);
        layout(panel);

        BufferedImage imagen = new BufferedImage(ANCHO, ALTO, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = imagen.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,
                    RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setColor(Estilo.fondo());
            g.fillRect(0, 0, ANCHO, ALTO);
            panel.printAll(g);
        } finally {
            g.dispose();
        }
        if (!ImageIO.write(imagen, "png", ruta.toFile())) {
            throw new IOException("No se pudo escribir la imagen " + ruta);
        }
        System.out.printf("%-28s %,8d bytes%n", ruta.getFileName(), Files.size(ruta));
    }

    private static void layout(Component componente) {
        if (componente instanceof Container contenedor) {
            contenedor.doLayout();
            for (Component hijo : contenedor.getComponents()) {
                layout(hijo);
            }
        }
    }
}
