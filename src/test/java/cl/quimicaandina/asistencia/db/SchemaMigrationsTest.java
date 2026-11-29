package cl.quimicaandina.asistencia.db;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Verificación determinista de la deuda #9: las migraciones versionadas, la
 * copia empaquetada en recursos y el snapshot manual deben permanecer alineados.
 *
 * <p>No necesita MariaDB ni Docker. Comprueba que las versiones sean
 * consecutivas, que ambas copias sean idénticas, que {@code schema-demo.sql}
 * sea exactamente la concatenación de las migraciones y que
 * {@code schema-h2.sql} se ejecute en H2 conservando las restricciones que usa
 * el DAO de registros.</p>
 */
@DisplayName("Migraciones: alineacion entre base, recursos y snapshot")
class SchemaMigrationsTest {

    private static final Pattern NOMBRE_MIGRACION =
            Pattern.compile("^V(\\d+)__[a-z0-9_]+\\.sql$");
    private static final Pattern INICIO_SENTENCIA = Pattern.compile(
            "^(CREATE|ALTER|INSERT|UPDATE|DELETE|SET|USE|DROP|TRUNCATE|RENAME)\\b.*",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final String MARCADOR_SNAPSHOT = "USE sistema_asistencia;";

    private static Path raiz;

    @BeforeAll
    static void localizarRaizDelProyecto() {
        Path actual = Path.of("").toAbsolutePath();
        while (actual != null
                && !(Files.isRegularFile(actual.resolve("pom.xml"))
                && Files.isDirectory(actual.resolve("database").resolve("migrations")))) {
            actual = actual.getParent();
        }
        assertThat(actual)
                .as("debe existir una raíz con pom.xml y database/migrations")
                .isNotNull();
        raiz = actual;
    }

    @Test
    @DisplayName("Las versiones de migracion son consecutivas desde V1")
    void versiones_de_migracion_son_consecutivas() throws IOException {
        List<Migracion> migraciones = leerMigraciones(raiz.resolve("database/migrations"));

        assertThat(migraciones).isNotEmpty();
        for (int i = 0; i < migraciones.size(); i++) {
            assertThat(migraciones.get(i).version())
                    .as("la version %s debe ser V%d", migraciones.get(i).nombre(), i + 1)
                    .isEqualTo(i + 1);
        }
    }

    @Test
    @DisplayName("La copia de src/main/resources es identica a database/migrations")
    void copia_de_recursos_esta_sincronizada() throws IOException {
        List<Migracion> originales = leerMigraciones(raiz.resolve("database/migrations"));
        List<Migracion> copias = leerMigraciones(raiz.resolve("src/main/resources/db/migration"));

        assertThat(copias.stream().map(Migracion::nombre).toList())
                .containsExactlyElementsOf(originales.stream().map(Migracion::nombre).toList());
        for (int i = 0; i < originales.size(); i++) {
            assertThat(copias.get(i).contenido())
                    .as("la copia de %s debe coincidir byte a byte (ignorando fin de linea)",
                            originales.get(i).nombre())
                    .isEqualTo(originales.get(i).contenido());
        }
    }

    @Test
    @DisplayName("schema-demo.sql es la concatenacion exacta de las migraciones")
    void snapshot_es_la_concatenacion_de_las_migraciones() throws IOException {
        List<Migracion> migraciones = leerMigraciones(raiz.resolve("database/migrations"));
        String snapshot = leerNormalizado(raiz.resolve("database/schema-demo.sql"));

        int indice = snapshot.indexOf(MARCADOR_SNAPSHOT);
        assertThat(indice)
                .as("schema-demo.sql debe declarar la base con '%s'", MARCADOR_SNAPSHOT)
                .isGreaterThanOrEqualTo(0);

        String cuerpo = snapshot.substring(indice + MARCADOR_SNAPSHOT.length()).stripLeading();
        String esperado = migraciones.stream()
                .map(Migracion::contenido)
                .map(String::stripTrailing)
                .collect(Collectors.joining("\n\n")) + "\n";

        assertThat(cuerpo)
                .as("regenerá database/schema-demo.sql despues de cambiar una migracion")
                .isEqualTo(esperado);
    }

    @Test
    @DisplayName("Las migraciones y el snapshot contienen sentencias SQL completas")
    void migraciones_tienen_sentencias_sql_completas() throws IOException {
        for (Migracion migracion : leerMigraciones(raiz.resolve("database/migrations"))) {
            List<String> sentencias = sentenciasDe(migracion.contenido());
            assertThat(sentencias)
                    .as("%s debe contener al menos una sentencia", migracion.nombre())
                    .isNotEmpty();
            for (String sentencia : sentencias) {
                assertThat(INICIO_SENTENCIA.matcher(sentencia.strip()).matches())
                        .as("sentencia no reconocida en %s: %s",
                                migracion.nombre(), primeraLinea(sentencia))
                        .isTrue();
                assertThat(contarFueraDeLiterales(sentencia, '('))
                        .as("parentesis balanceados en %s", migracion.nombre())
                        .isEqualTo(contarFueraDeLiterales(sentencia, ')'));
                assertThat(contar(sentencia, '\''))
                        .as("comillas simples balanceadas en %s", migracion.nombre())
                        .isEven();
            }
        }
        assertThat(sentenciasDe(leerNormalizado(raiz.resolve("database/schema-demo.sql"))))
                .isNotEmpty();
    }

    @Test
    @DisplayName("El snapshot conserva la evolucion de V2, las vistas y las restricciones")
    void snapshot_conserva_la_evolucion_del_esquema() throws IOException {
        String snapshot = leerNormalizado(raiz.resolve("database/schema-demo.sql"));

        assertThat(snapshot).contains("ALTER TABLE empleado MODIFY clave VARCHAR(255) NOT NULL;");
        assertThat(snapshot).contains("CREATE VIEW vw_reporte_atrasos AS");
        assertThat(snapshot).contains("CREATE VIEW vw_reporte_salidas_anticipadas AS");
        assertThat(snapshot).contains("CREATE VIEW vw_resumen_asistencia AS");
        assertThat(snapshot).contains("CREATE UNIQUE INDEX uk_registro_empleado_fecha");
        assertThat(snapshot).contains("FOREIGN KEY (id_empleado) REFERENCES empleado (id_empleado)");
        assertThat(snapshot)
                .contains("CHECK (hora_salida IS NULL OR hora_salida > hora_entrada)");
        assertThat(snapshot).contains("CHECK (activo IN (0, 1))");
    }

    @Test
    @DisplayName("schema-h2.sql es SQL valido y conserva UNIQUE, FK y CHECK")
    void esquema_h2_es_valido_y_conserva_las_restricciones() throws SQLException, IOException {
        String script = leerNormalizado(raiz.resolve("src/test/resources/schema-h2.sql"));
        String url = "jdbc:h2:mem:esquema_" + UUID.randomUUID()
                + ";MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1";

        try (Connection conexion = DriverManager.getConnection(url, "sa", "")) {
            ejecutarScript(conexion, script);

            try (Statement sentencia = conexion.createStatement()) {
                assertThat(sentencia.executeQuery(
                        "SELECT id_empleado, run, nombres, apellidos FROM empleado")).isNotNull();
                assertThat(sentencia.executeQuery(
                        "SELECT id_registro, id_empleado, fecha, hora_entrada, hora_salida, "
                        + "estado_entrada, estado_salida FROM registro_asistencia")).isNotNull();
                sentencia.executeUpdate("INSERT INTO empleado "
                        + "(id_empleado, run, nombres, apellidos) VALUES "
                        + "(1, 'DEMO-001', 'Ana', 'Perez'), (2, 'DEMO-002', 'Luis', 'Soto')");
                sentencia.executeUpdate("INSERT INTO registro_asistencia "
                        + "(id_empleado, fecha, hora_entrada, estado_entrada) VALUES "
                        + "(1, DATE '2026-10-05', TIME '08:55:00', 'PUNTUAL')");
            }

            assertThatThrownBy(() -> ejecutar(conexion, "INSERT INTO registro_asistencia "
                    + "(id_empleado, fecha, hora_entrada, estado_entrada) VALUES "
                    + "(1, DATE '2026-10-05', TIME '09:00:00', 'PUNTUAL')"))
                    .as("el UNIQUE de empleado y fecha debe rechazar la doble marca")
                    .isInstanceOf(SQLException.class);

            assertThatThrownBy(() -> ejecutar(conexion, "INSERT INTO registro_asistencia "
                    + "(id_empleado, fecha, hora_entrada, hora_salida, estado_entrada, estado_salida) "
                    + "VALUES (2, DATE '2026-10-05', TIME '09:00:00', TIME '08:59:00', "
                    + "'PUNTUAL', 'ANTICIPADA')"))
                    .as("el CHECK de horas debe rechazar una salida anterior a la entrada")
                    .isInstanceOf(SQLException.class);

            try (Statement sentencia = conexion.createStatement();
                 ResultSet filas = sentencia.executeQuery(
                         "SELECT COUNT(*) FROM registro_asistencia")) {
                assertThat(filas.next()).isTrue();
                assertThat(filas.getInt(1)).isEqualTo(1);
            }
        }
    }

    @Test
    @DisplayName("schema-h2.sql declara las mismas tablas y reglas clave que MariaDB")
    void esquema_h2_declara_las_reglas_clave() throws IOException {
        String h2 = leerNormalizado(raiz.resolve("src/test/resources/schema-h2.sql"));

        // El esquema H2 usa CREATE TABLE IF NOT EXISTS porque varias clases de
        // integracion comparten la misma base en memoria; la tabla y sus reglas
        // siguen siendo las mismas que en MariaDB.
        assertThat(h2).containsPattern("CREATE TABLE (IF NOT EXISTS )?empleado");
        assertThat(h2).containsPattern("CREATE TABLE (IF NOT EXISTS )?registro_asistencia");
        assertThat(h2).contains("UNIQUE (id_empleado, fecha)");
        assertThat(h2).contains("FOREIGN KEY (id_empleado) REFERENCES empleado (id_empleado)");
        assertThat(h2).contains("CHECK (hora_salida IS NULL OR hora_salida > hora_entrada)");
        assertThat(h2).contains("estado_entrada IN ('PUNTUAL', 'ATRASADA')");
        assertThat(h2).contains("estado_salida IS NULL OR estado_salida IN ('NORMAL', 'ANTICIPADA')");
    }

    private static List<Migracion> leerMigraciones(Path directorio) throws IOException {
        List<Path> archivos;
        try (Stream<Path> flujo = Files.list(directorio)) {
            archivos = flujo.filter(Files::isRegularFile)
                    .filter(archivo -> archivo.getFileName().toString().startsWith("V"))
                    .toList();
        }
        assertThat(archivos)
                .as("debe haber migraciones versionadas en %s", directorio)
                .isNotEmpty();

        List<Migracion> migraciones = new ArrayList<>();
        for (Path archivo : archivos) {
            String nombre = archivo.getFileName().toString();
            Matcher matcher = NOMBRE_MIGRACION.matcher(nombre);
            assertThat(matcher.matches())
                    .as("nombre de migracion invalido (se espera V<n>__snake_case.sql): %s", nombre)
                    .isTrue();
            migraciones.add(new Migracion(
                    Integer.parseInt(matcher.group(1)), nombre,
                    leerNormalizado(archivo)));
        }
        migraciones.sort(Comparator.comparingInt(Migracion::version));
        Map<Integer, Migracion> porVersion = new LinkedHashMap<>();
        for (Migracion migracion : migraciones) {
            Migracion anterior = porVersion.put(migracion.version(), migracion);
            assertThat(anterior)
                    .as("version de migracion duplicada: V%d", migracion.version())
                    .isNull();
        }
        return List.copyOf(porVersion.values());
    }

    private static String leerNormalizado(Path archivo) throws IOException {
        return normalizar(Files.readString(archivo, StandardCharsets.UTF_8));
    }

    private static String normalizar(String texto) {
        return texto.replace("\r\n", "\n").replace('\r', '\n');
    }

    private static List<String> sentenciasDe(String script) {
        List<String> sentencias = new ArrayList<>();
        StringBuilder actual = new StringBuilder();
        int i = 0;
        while (i < script.length()) {
            char c = script.charAt(i);
            if (c == '-' && i + 1 < script.length() && script.charAt(i + 1) == '-') {
                i += 2;
                while (i < script.length() && script.charAt(i) != '\n') {
                    i++;
                }
                actual.append('\n');
                continue;
            }
            if (c == '/' && i + 1 < script.length() && script.charAt(i + 1) == '*') {
                i += 2;
                while (i + 1 < script.length()
                        && !(script.charAt(i) == '*' && script.charAt(i + 1) == '/')) {
                    i++;
                }
                i = Math.min(script.length(), i + 2);
                actual.append(' ');
                continue;
            }
            if (c == '\'' || c == '"' || c == '`') {
                i = copiarLiteral(script, i, actual);
                continue;
            }
            if (c == ';') {
                agregarSentencia(sentencias, actual);
                actual.setLength(0);
                i++;
                continue;
            }
            actual.append(c);
            i++;
        }
        agregarSentencia(sentencias, actual);
        return List.copyOf(sentencias);
    }

    /** Copia un literal SQL completo (incluidas comillas duplicadas) al buffer. */
    private static int copiarLiteral(String script, int inicio, StringBuilder buffer) {
        char cierre = script.charAt(inicio);
        buffer.append(cierre);
        int i = inicio + 1;
        while (i < script.length()) {
            char actual = script.charAt(i);
            buffer.append(actual);
            i++;
            if (actual == cierre) {
                if (i < script.length() && script.charAt(i) == cierre) {
                    buffer.append(cierre);
                    i++;
                } else {
                    return i;
                }
            }
        }
        return i;
    }

    private static void agregarSentencia(List<String> sentencias, StringBuilder buffer) {
        String sentencia = buffer.toString().strip();
        if (!sentencia.isEmpty()) {
            sentencias.add(sentencia);
        }
    }

    private static int contarFueraDeLiterales(String sql, char buscado) {
        int total = 0;
        int i = 0;
        while (i < sql.length()) {
            char actual = sql.charAt(i);
            if (actual == '\'' || actual == '"' || actual == '`') {
                i = copiarLiteral(sql, i, new StringBuilder());
                continue;
            }
            if (actual == buscado) {
                total++;
            }
            i++;
        }
        return total;
    }

    private static void ejecutarScript(Connection conexion, String script) throws SQLException {
        for (String sentencia : sentenciasDe(script)) {
            ejecutar(conexion, sentencia);
        }
    }

    private static void ejecutar(Connection conexion, String sql) throws SQLException {
        try (Statement sentencia = conexion.createStatement()) {
            sentencia.execute(sql);
        }
    }

    private static int contar(String texto, char buscado) {
        int total = 0;
        for (int i = 0; i < texto.length(); i++) {
            if (texto.charAt(i) == buscado) {
                total++;
            }
        }
        return total;
    }

    private static String primeraLinea(String texto) {
        return texto.lines().findFirst().orElse("");
    }

    /** Migración versionada ya leída del disco. */
    private record Migracion(int version, String nombre, String contenido) {
    }
}
