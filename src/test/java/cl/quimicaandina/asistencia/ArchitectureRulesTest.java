package cl.quimicaandina.asistencia;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Pruebas de arquitectura de Química Andina.
 *
 * <p>Comprueban la regla de dependencia de {@code docs/ARCHITECTURE.md} §3:
 * presentación → servicio → persistencia → base de datos, con {@code modelo}
 * como paquete transversal. El escáner es propio y no agrega dependencias:
 * recorre {@code src/main/java} con {@link Files}, descarta comentarios y
 * literales, y extrae las sentencias {@code import} reales.</p>
 */
@DisplayName("Arquitectura: reglas de dependencia entre capas")
class ArchitectureRulesTest {

    private static final String PAQUETE_RAIZ = "cl.quimicaandina.asistencia";

    private static final Path RAIZ_FUENTES = localizarRaizFuentes();

    private static final List<String> PROHIBIDOS_EN_MODELO = List.of(
            PAQUETE_RAIZ + ".dao",
            PAQUETE_RAIZ + ".servicio",
            PAQUETE_RAIZ + ".ui",
            "java.sql",
            "javax.swing",
            "java.awt");

    private static final List<String> PROHIBIDOS_EN_DAO = List.of(
            PAQUETE_RAIZ + ".servicio",
            PAQUETE_RAIZ + ".ui",
            "javax.swing",
            "java.awt");

    private static final List<String> PROHIBIDOS_EN_SERVICIO = List.of(
            PAQUETE_RAIZ + ".ui",
            "javax.swing",
            "java.awt",
            "java.sql");

    private static final List<String> PROHIBIDOS_EN_UI = List.of(
            PAQUETE_RAIZ + ".dao");

    /**
     * Unica excepcion de la capa ui: {@code ResultadoTabla} es un DTO de solo
     * datos que comparten los reportes de administracion y los datos de
     * demostracion. El portal del trabajador ya no usa ningun DAO. Mover ese DTO
     * toca {@code ServicioReportes} y {@code VistaAdmin}, fuera del alcance de
     * este cambio; la excepcion queda explicita para que un import nuevo de dao
     * siga fallando.
     */
    private static final List<String> PERMITIDOS_EN_UI = List.of(
            PAQUETE_RAIZ + ".dao.ResultadoTabla");

    private static final Pattern PATRON_IMPORT =
            Pattern.compile("(?m)^\\s*import\\s+(?:static\\s+)?([\\w.*]+)\\s*;");

    private static final Pattern ESCRITURA_EN_CONSOLA =
            Pattern.compile("\\bSystem\\s*\\.\\s*(?:out|err)\\s*\\.");

    @Test
    @DisplayName("La raíz de código de producción existe y contiene las cuatro capas")
    void la_raiz_de_fuentes_contiene_las_cuatro_capas() {
        assertThat(RAIZ_FUENTES)
                .as("ruta de src/main/java para %s", PAQUETE_RAIZ)
                .isDirectory();
        assertThat(List.of("modelo", "dao", "servicio", "ui"))
                .allSatisfy(capa -> assertThat(RAIZ_FUENTES.resolve(capa))
                        .as("directorio de la capa %s", capa)
                        .isDirectory());
    }

    @Test
    @DisplayName("modelo no importa dao, servicio, ui, java.sql, javax.swing ni java.awt")
    void modelo_no_depende_de_las_capas_superiores_ni_de_jdbc_ni_de_swing() {
        assertSinDependenciasProhibidas("modelo", PROHIBIDOS_EN_MODELO);
    }

    @Test
    @DisplayName("dao no importa servicio, ui, javax.swing ni java.awt")
    void dao_no_depende_de_servicio_ni_de_presentacion() {
        assertSinDependenciasProhibidas("dao", PROHIBIDOS_EN_DAO);
    }

    @Test
    @DisplayName("servicio no importa ui, javax.swing, java.awt ni java.sql")
    void servicio_no_depende_de_presentacion_ni_de_jdbc() {
        assertSinDependenciasProhibidas("servicio", PROHIBIDOS_EN_SERVICIO);
    }

    @Test
    @DisplayName("ui no importa el paquete dao (solo se tolera el DTO ResultadoTabla)")
    void ui_no_depende_de_la_capa_de_persistencia() {
        List<Fuente> fuentes = leerCapa("ui");
        assertThat(fuentes).as("archivos .java en la capa ui").isNotEmpty();
        assertThat(buscarViolaciones(fuentes, "ui", PROHIBIDOS_EN_UI, PERMITIDOS_EN_UI))
                .as("violaciones de dependencia en la capa ui; unico import permitido de dao: %s",
                        PERMITIDOS_EN_UI)
                .isEmpty();
    }

    @Test
    @DisplayName("servicio y dao no escriben en System.out ni System.err")
    void servicio_y_dao_no_escriben_en_la_consola() {
        List<String> violaciones = new ArrayList<>();
        for (String capa : List.of("servicio", "dao")) {
            List<Fuente> fuentes = leerCapa(capa);
            assertThat(fuentes).as("archivos .java en la capa %s", capa).isNotEmpty();
            for (Fuente fuente : fuentes) {
                if (ESCRITURA_EN_CONSOLA.matcher(fuente.codigoLimpio()).find()) {
                    violaciones.add(fuente.rutaRelativa()
                            + " escribe en System.out/System.err; use SLF4J");
                }
            }
        }
        assertThat(violaciones)
                .as("salida por consola en las capas servicio y dao")
                .isEmpty();
    }

    @Test
    @DisplayName("El escáner ignora comentarios y literales, y reconoce imports estáticos y comodín")
    void el_escaner_extrae_imports_e_ignora_comentarios_y_literales() {
        String fuente = """
                package demo.modelo;

                // import java.sql.Connection;
                /*
                 * import javax.swing.JFrame;
                 * import java.awt.Color;
                 */
                import static java.util.Objects.requireNonNull;
                import java.time.LocalDate;
                import java.sql.*;
                import cl.quimicaandina.asistencia.dao.EmpleadoDao;

                class Ejemplo {
                    String texto = "import java.awt.Robot; y System.out.println no cuentan";
                    char comilla = '"';
                    // System.out.println("comentario de línea");
                    /* System.out.println("comentario de bloque"); */
                }
                """;
        String limpia = sinComentariosNiLiterales(fuente);

        assertThat(extraerImports(limpia)).containsExactly(
                "java.util.Objects.requireNonNull",
                "java.time.LocalDate",
                "java.sql.*",
                "cl.quimicaandina.asistencia.dao.EmpleadoDao");
        assertThat(tieneEscrituraEnConsola(limpia))
                .as("los literales y comentarios no deben contar como salida por consola")
                .isFalse();

        String conConsola = """
                class ConConsola {
                    void imprimir() {
                        System.out.println("hola");
                        System.err.printf("%s%n", "error");
                    }
                }
                """;
        assertThat(tieneEscrituraEnConsola(sinComentariosNiLiterales(conConsola))).isTrue();
    }

    @Test
    @DisplayName("El escáner detecta una dependencia prohibida real y no marca las permitidas")
    void el_escaner_detecta_violaciones_reales() {
        String fuente = """
                package demo.servicio;

                import java.sql.Connection;
                import cl.quimicaandina.asistencia.dao.EmpleadoDao;
                import cl.quimicaandina.asistencia.modelo.Empleado;

                class EjemploServicio {
                }
                """;
        String limpia = sinComentariosNiLiterales(fuente);
        Fuente sintetica = new Fuente(
                "servicio/EjemploServicio.java",
                extraerImports(limpia),
                limpia);

        List<String> violacionesServicio =
                buscarViolaciones(List.of(sintetica), "servicio", PROHIBIDOS_EN_SERVICIO);
        assertThat(violacionesServicio)
                .as("java.sql está prohibido en servicio; dao y modelo están permitidos")
                .hasSize(1);
        assertThat(violacionesServicio.get(0)).contains("java.sql.Connection");

        assertThat(buscarViolaciones(List.of(sintetica), "dao", PROHIBIDOS_EN_DAO))
                .as("dao puede usar java.sql, modelo y sus propias interfaces")
                .isEmpty();

        Fuente uiSintetica = new Fuente(
                "ui/EjemploUI.java",
                List.of(PAQUETE_RAIZ + ".dao.RegistroDao",
                        PAQUETE_RAIZ + ".dao.ResultadoTabla"),
                "");
        List<String> violacionesUi =
                buscarViolaciones(List.of(uiSintetica), "ui", PROHIBIDOS_EN_UI, PERMITIDOS_EN_UI);
        assertThat(violacionesUi)
                .as("ui no puede importar DAOs; el DTO ResultadoTabla queda tolerado")
                .hasSize(1);
        assertThat(violacionesUi.get(0)).contains("RegistroDao");
    }

    private static void assertSinDependenciasProhibidas(String capa, List<String> paquetesProhibidos) {
        List<Fuente> fuentes = leerCapa(capa);
        assertThat(fuentes).as("archivos .java en la capa %s", capa).isNotEmpty();
        assertThat(buscarViolaciones(fuentes, capa, paquetesProhibidos))
                .as("violaciones de dependencia en la capa %s", capa)
                .isEmpty();
    }

    private static List<String> buscarViolaciones(
            List<Fuente> fuentes, String capa, List<String> paquetesProhibidos) {
        return buscarViolaciones(fuentes, capa, paquetesProhibidos, List.of());
    }

    private static List<String> buscarViolaciones(List<Fuente> fuentes, String capa,
            List<String> paquetesProhibidos, List<String> importsPermitidos) {
        List<String> violaciones = new ArrayList<>();
        for (Fuente fuente : fuentes) {
            for (String importado : fuente.imports()) {
                for (String prohibido : paquetesProhibidos) {
                    if (importaPaquete(importado, prohibido)
                            && !importsPermitidos.contains(importado)) {
                        violaciones.add(fuente.rutaRelativa() + " importa " + importado
                                + " (prohibido para " + capa + ": " + prohibido + ")");
                    }
                }
            }
        }
        return List.copyOf(violaciones);
    }

    private static boolean importaPaquete(String importado, String paquete) {
        String sinComodin = importado.endsWith(".*")
                ? importado.substring(0, importado.length() - 2)
                : importado;
        return sinComodin.equals(paquete) || sinComodin.startsWith(paquete + ".");
    }

    private static List<Fuente> leerCapa(String capa) {
        Path directorio = RAIZ_FUENTES.resolve(capa);
        try (Stream<Path> rutas = Files.walk(directorio)) {
            return rutas.filter(ruta -> ruta.toString().endsWith(".java"))
                    .sorted(Comparator.comparing(Path::toString))
                    .map(ArchitectureRulesTest::leerFuente)
                    .toList();
        } catch (IOException e) {
            throw new UncheckedIOException("No se pudo recorrer " + directorio, e);
        }
    }

    private static Fuente leerFuente(Path ruta) {
        try {
            String contenido = Files.readString(ruta, StandardCharsets.UTF_8);
            String codigoLimpio = sinComentariosNiLiterales(contenido);
            return new Fuente(
                    RAIZ_FUENTES.relativize(ruta).toString(),
                    extraerImports(codigoLimpio),
                    codigoLimpio);
        } catch (IOException e) {
            throw new UncheckedIOException("No se pudo leer " + ruta, e);
        }
    }

    private static List<String> extraerImports(String codigoLimpio) {
        List<String> imports = new ArrayList<>();
        Matcher matcher = PATRON_IMPORT.matcher(codigoLimpio);
        while (matcher.find()) {
            imports.add(matcher.group(1));
        }
        return List.copyOf(imports);
    }

    private static boolean tieneEscrituraEnConsola(String codigoLimpio) {
        return ESCRITURA_EN_CONSOLA.matcher(codigoLimpio).find();
    }

    /**
     * Reemplaza comentarios y literales por espacios conservando los saltos de
     * línea. Así un import comentado o un {@code System.out.println} dentro de
     * una cadena no se confunden con código real.
     */
    static String sinComentariosNiLiterales(String fuente) {
        StringBuilder salida = new StringBuilder(fuente.length());
        Estado estado = Estado.CODIGO;

        for (int i = 0; i < fuente.length(); i++) {
            char actual = fuente.charAt(i);
            char siguiente = i + 1 < fuente.length() ? fuente.charAt(i + 1) : '\0';
            char siguiente2 = i + 2 < fuente.length() ? fuente.charAt(i + 2) : '\0';

            switch (estado) {
                case CODIGO -> {
                    if (actual == '/' && siguiente == '/') {
                        estado = Estado.COMENTARIO_LINEA;
                        salida.append(' ');
                        i++;
                    } else if (actual == '/' && siguiente == '*') {
                        estado = Estado.COMENTARIO_BLOQUE;
                        salida.append(' ');
                        i++;
                    } else if (actual == '"' && siguiente == '"' && siguiente2 == '"') {
                        estado = Estado.TEXTO_BLOQUE;
                        salida.append("   ");
                        i += 2;
                    } else if (actual == '"') {
                        estado = Estado.CADENA;
                        salida.append(' ');
                    } else if (actual == '\'') {
                        estado = Estado.CARACTER;
                        salida.append(' ');
                    } else {
                        salida.append(actual);
                    }
                }
                case COMENTARIO_LINEA -> {
                    if (actual == '\n') {
                        estado = Estado.CODIGO;
                        salida.append('\n');
                    } else {
                        salida.append(' ');
                    }
                }
                case COMENTARIO_BLOQUE -> {
                    if (actual == '*' && siguiente == '/') {
                        estado = Estado.CODIGO;
                        salida.append("  ");
                        i++;
                    } else {
                        salida.append(actual == '\n' ? '\n' : ' ');
                    }
                }
                case CADENA -> {
                    if (actual == '\\') {
                        salida.append("  ");
                        i++;
                    } else if (actual == '"' || actual == '\n') {
                        estado = Estado.CODIGO;
                        salida.append(actual == '\n' ? '\n' : ' ');
                    } else {
                        salida.append(' ');
                    }
                }
                case CARACTER -> {
                    if (actual == '\\') {
                        salida.append("  ");
                        i++;
                    } else if (actual == '\'' || actual == '\n') {
                        estado = Estado.CODIGO;
                        salida.append(actual == '\n' ? '\n' : ' ');
                    } else {
                        salida.append(' ');
                    }
                }
                case TEXTO_BLOQUE -> {
                    if (actual == '\\') {
                        salida.append("  ");
                        i++;
                    } else if (actual == '"' && siguiente == '"' && siguiente2 == '"') {
                        estado = Estado.CODIGO;
                        salida.append("   ");
                        i += 2;
                    } else {
                        salida.append(actual == '\n' ? '\n' : ' ');
                    }
                }
            }
        }
        return salida.toString();
    }

    private static Path localizarRaizFuentes() {
        String relativa = "src/main/java/" + PAQUETE_RAIZ.replace('.', '/');
        List<Path> inicios = new ArrayList<>();
        String basedir = System.getProperty("basedir");
        if (basedir != null && !basedir.isBlank()) {
            inicios.add(Path.of(basedir).toAbsolutePath().normalize());
        }
        inicios.add(Path.of("").toAbsolutePath().normalize());

        for (Path inicio : inicios) {
            for (Path actual = inicio; actual != null; actual = actual.getParent()) {
                Path candidata = actual.resolve(relativa);
                if (Files.isDirectory(candidata)) {
                    return candidata.normalize();
                }
            }
        }
        // Ruta predecible para que la prueba de precondición falle con un mensaje claro.
        return Path.of(relativa).toAbsolutePath().normalize();
    }

    private record Fuente(String rutaRelativa, List<String> imports, String codigoLimpio) {
    }

    private enum Estado {
        CODIGO,
        COMENTARIO_LINEA,
        COMENTARIO_BLOQUE,
        CADENA,
        CARACTER,
        TEXTO_BLOQUE
    }
}
