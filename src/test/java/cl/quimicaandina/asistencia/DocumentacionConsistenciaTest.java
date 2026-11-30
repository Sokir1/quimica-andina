package cl.quimicaandina.asistencia;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.SAXException;

/**
 * Verifica que los scripts de arranque y la documentación no se desalineen del
 * código: ni la versión del jar ni el tamaño de la suite MariaDB.
 *
 * <p>La versión se lee de {@code pom.xml}, que es la fuente única de verdad, y se
 * compara con cada mención {@code asistencia-X.Y.Z-jar-with-dependencies.jar} de
 * los scripts {@code *.ps1} y de la documentación vigente. Las referencias que no
 * fijan versión (glob {@code asistencia-*-...}, {@code <versión>} o los scripts
 * que resuelven el jar solos) siempre pasan. {@code CHANGELOG.md} queda fuera del
 * escaneo porque es un registro histórico de releases y puede citar artefactos
 * de versiones anteriores.</p>
 *
 * <p>El segundo control compara la cantidad de pruebas de
 * {@code MariaDbAsistenciaIT} con la que declaran {@code docs/PRUEBAS.md} y el
 * README. Si se agrega o se quita un caso, la prueba falla y obliga a actualizar
 * la documentación en el mismo cambio.</p>
 *
 * <p>No necesita red, Docker ni MariaDB: solo lee archivos del repositorio.</p>
 */
@DisplayName("Documentacion: version, scripts y conteos alineados con el codigo")
class DocumentacionConsistenciaTest {

    /** Mención versionada del fat jar: la versión siempre empieza con un dígito. */
    private static final Pattern REFERENCIA_VERSIONADA =
            Pattern.compile("asistencia-(?<version>[0-9][0-9A-Za-z.+-]*)-jar-with-dependencies\\.jar");

    /** Anotación JUnit de un caso, sola en su línea: no cuenta {@code @Testcontainers}. */
    private static final Pattern ANOTACION_TEST = Pattern.compile("(?m)^[ \\t]*@Test[ \\t]*$");

    /** Fila de la tabla resumen de {@code docs/PRUEBAS.md} para la suite MariaDB. */
    private static final Pattern FILA_PRUEBAS_MARIADB = Pattern.compile(
            "(?m)^\\|\\s*`MariaDbAsistenciaIT`\\s*\\|[^|\\n]*\\|\\s*(?<total>\\d+)\\s*\\|");

    /** Mención del conteo en el README: «las 7 de `MariaDbAsistenciaIT`». */
    private static final Pattern MENCION_README =
            Pattern.compile("las (?<total>\\d+) de `MariaDbAsistenciaIT`");

    private static final Path RUTA_SUITE_MARIADB =
            Path.of("src", "test", "java", "cl", "quimicaandina", "asistencia", "dao",
                    "MariaDbAsistenciaIT.java");

    private static Path raiz;

    @BeforeAll
    static void localizarRaizDelProyecto() {
        Path actual = Path.of("").toAbsolutePath();
        while (actual != null
                && !(Files.isRegularFile(actual.resolve("pom.xml"))
                && Files.isDirectory(actual.resolve("scripts"))
                && Files.isDirectory(actual.resolve("docs")))) {
            actual = actual.getParent();
        }
        assertThat(actual)
                .as("debe existir una raíz con pom.xml, scripts/ y docs/")
                .isNotNull();
        raiz = actual;
    }

    @Test
    @DisplayName("Scripts y documentacion citan la version del pom o no fijan version")
    void scripts_y_documentacion_citan_la_version_del_pom() throws IOException, SAXException,
            ParserConfigurationException {
        String esperada = versionDelPom();
        List<String> derivas = new ArrayList<>();

        for (Path archivo : archivosVigentes()) {
            String contenido = Files.readString(archivo, StandardCharsets.UTF_8);
            Matcher referencias = REFERENCIA_VERSIONADA.matcher(contenido);
            while (referencias.find()) {
                if (!esperada.equals(referencias.group("version"))) {
                    derivas.add("%s: %s (pom.xml declara %s)".formatted(
                            raiz.relativize(archivo), referencias.group(), esperada));
                }
            }
        }

        assertThat(derivas)
                .as("actualizá la referencia a la versión del pom.xml o quitá la versión fija del texto")
                .isEmpty();
    }

    @Test
    @DisplayName("El conteo documentado de pruebas de MariaDbAsistenciaIT coincide con la clase")
    void el_conteo_documentado_de_pruebas_mariadb_coincide_con_la_clase() throws IOException {
        int reales = contar(ANOTACION_TEST,
                Files.readString(raiz.resolve(RUTA_SUITE_MARIADB), StandardCharsets.UTF_8));
        assertThat(reales)
                .as("%s debe declarar al menos una prueba", RUTA_SUITE_MARIADB)
                .isPositive();

        int enPruebas = contarYExtraer(FILA_PRUEBAS_MARIADB,
                Files.readString(raiz.resolve("docs/PRUEBAS.md"), StandardCharsets.UTF_8),
                "docs/PRUEBAS.md debe listar MariaDbAsistenciaIT en la tabla de pruebas");
        int enReadme = contarYExtraer(MENCION_README,
                Files.readString(raiz.resolve("README.md"), StandardCharsets.UTF_8),
                "README.md debe mencionar el conteo de MariaDbAsistenciaIT");

        assertThat(List.of(enPruebas, enReadme))
                .as("la clase declara %d pruebas de MariaDbAsistenciaIT; actualizá docs/PRUEBAS.md "
                        + "y README.md (y las demás menciones) si cambió el conteo", reales)
                .containsOnly(reales);
    }

    private static String versionDelPom() throws IOException, SAXException,
            ParserConfigurationException {
        DocumentBuilderFactory fabrica = DocumentBuilderFactory.newInstance();
        fabrica.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        Element proyecto = fabrica.newDocumentBuilder()
                .parse(raiz.resolve("pom.xml").toFile())
                .getDocumentElement();

        // Solo los hijos directos de <project>: evita confundir la versión del
        // proyecto con las versiones de dependencias y plugins.
        NodeList hijos = proyecto.getChildNodes();
        for (int i = 0; i < hijos.getLength(); i++) {
            Node nodo = hijos.item(i);
            if (nodo instanceof Element elemento && "version".equals(elemento.getNodeName())) {
                return elemento.getTextContent().strip();
            }
        }
        throw new IllegalStateException("pom.xml no declara la versión del proyecto");
    }

    /** Scripts y documentación vigente que pueden citar el fat jar. */
    private static List<Path> archivosVigentes() throws IOException {
        List<Path> archivos = new ArrayList<>();
        try (Stream<Path> scripts = Files.list(raiz.resolve("scripts"))) {
            scripts.filter(Files::isRegularFile)
                    .filter(archivo -> archivo.getFileName().toString().endsWith(".ps1"))
                    .sorted()
                    .forEach(archivos::add);
        }
        for (String nombre : List.of("README.md", "README.en.md", "CONTRIBUTING.md",
                "SECURITY.md")) {
            archivos.add(raiz.resolve(nombre));
        }
        try (Stream<Path> docs = Files.walk(raiz.resolve("docs"))) {
            docs.filter(Files::isRegularFile)
                    .filter(archivo -> archivo.getFileName().toString().endsWith(".md"))
                    .sorted()
                    .forEach(archivos::add);
        }
        return List.copyOf(archivos);
    }

    private static int contar(Pattern patron, String texto) {
        Matcher coincidencias = patron.matcher(texto);
        int total = 0;
        while (coincidencias.find()) {
            total++;
        }
        return total;
    }

    /** Extrae el grupo {@code total} de la única coincidencia esperada. */
    private static int contarYExtraer(Pattern patron, String texto, String descripcion) {
        Matcher coincidencia = patron.matcher(texto);
        assertThat(coincidencia.find())
                .as(descripcion)
                .isTrue();
        return Integer.parseInt(coincidencia.group("total"));
    }
}
