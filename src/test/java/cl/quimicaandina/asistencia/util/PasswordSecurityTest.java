package cl.quimicaandina.asistencia.util;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import java.text.Normalizer;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Pruebas de seguridad de {@link PasswordUtil}: formato y aleatoriedad de la
 * sal PBKDF2, rechazo seguro de entradas corruptas y compatibilidad con los
 * hashes SHA-256 heredados que se migran en el primer login correcto.
 *
 * <p>No usan mocks ni base de datos; complementan a {@code PasswordUtilTest}
 * con invariantes de seguridad del ADR 0004.</p>
 */
@DisplayName("PasswordUtil: seguridad de PBKDF2 y migración desde SHA-256")
class PasswordSecurityTest {

    private static final String CLAVE = "quimica-andina-2025";
    private static final String OTRA_CLAVE = "quimica-andina-2026";
    private static final int ITERACIONES_ESPERADAS = 600_000;
    private static final int BYTES_SAL = 16;
    private static final int BYTES_DERIVADO = 32;

    private static final Pattern FORMATO_PBKDF2 = Pattern.compile(
            "^pbkdf2\\$(\\d+)\\$([A-Za-z0-9+/]+={0,2})\\$([A-Za-z0-9+/]+={0,2})$");
    private static final Pattern FORMATO_SHA256 = Pattern.compile("[a-fA-F0-9]{64}");

    private static String hashA;
    private static String hashB;
    private static String hashC;

    @BeforeAll
    static void generarHashesDeReferencia() {
        hashA = PasswordUtil.hash(CLAVE);
        hashB = PasswordUtil.hash(CLAVE);
        hashC = PasswordUtil.hash(CLAVE);
    }

    @Test
    @DisplayName("El hash cumple pbkdf2$iteraciones$sal$derivado y las longitudes del ADR 0004")
    void hash_cumple_el_formato_y_las_longitudes_esperadas() {
        assertThat(hashA).startsWith("pbkdf2$");
        assertThat(hashA).matches(FORMATO_PBKDF2);
        assertThat(hashA.split("\\$", -1)).hasSize(4);
        assertThat(hashA).doesNotContain(" ", "\n", "\r", "\t");
        assertThat(hashA).doesNotContain(CLAVE);
        assertThat(hashA).doesNotMatch(FORMATO_SHA256);

        String[] partes = hashA.split("\\$", -1);
        assertThat(partes[1]).isEqualTo(Integer.toString(ITERACIONES_ESPERADAS));

        Partes decodificadas = partes(hashA);
        assertThat(decodificadas.iteraciones()).isEqualTo(ITERACIONES_ESPERADAS);
        assertThat(decodificadas.sal()).hasSize(BYTES_SAL);
        assertThat(decodificadas.derivado()).hasSize(BYTES_DERIVADO);
        assertThat(Base64.getEncoder().encodeToString(decodificadas.sal()))
                .isEqualTo(partes[2]);
        assertThat(Base64.getEncoder().encodeToString(decodificadas.derivado()))
                .isEqualTo(partes[3]);
    }

    @Test
    @DisplayName("La misma clave genera una sal y un derivado distintos en cada llamada")
    void la_misma_clave_genera_sales_unicas_en_llamadas_repetidas() {
        Partes primera = partes(hashA);
        Partes segunda = partes(hashB);
        Partes tercera = partes(hashC);

        assertThat(hashA).isNotEqualTo(hashB).isNotEqualTo(hashC);
        assertThat(hashB).isNotEqualTo(hashC);

        assertThat(primera.sal()).isNotEqualTo(segunda.sal());
        assertThat(primera.sal()).isNotEqualTo(tercera.sal());
        assertThat(segunda.sal()).isNotEqualTo(tercera.sal());
        assertThat(primera.derivado()).isNotEqualTo(segunda.derivado());

        assertThat(PasswordUtil.verificar(CLAVE, hashA)).isTrue();
        assertThat(PasswordUtil.verificar(CLAVE, hashB)).isTrue();
    }

    @Test
    @DisplayName("La verificación acepta la clave exacta y rechaza variantes de mayúsculas o contenido")
    void verificar_acepta_la_clave_correcta_y_rechaza_variantes() {
        assertThat(PasswordUtil.verificar(CLAVE, hashA)).isTrue();
        assertThat(PasswordUtil.verificar(OTRA_CLAVE, hashA)).isFalse();
        assertThat(PasswordUtil.verificar(CLAVE.toUpperCase(Locale.ROOT), hashA)).isFalse();
    }

    @Test
    @DisplayName("Clave o hash nulos se rechazan sin lanzar excepciones")
    void verificar_con_clave_o_hash_nulos_no_lanza_excepcion() {
        assertThatCode(() -> PasswordUtil.verificar(null, hashA)).doesNotThrowAnyException();
        assertThat(PasswordUtil.verificar(null, hashA)).isFalse();
        assertThat(PasswordUtil.verificar(CLAVE, null)).isFalse();
        assertThat(PasswordUtil.verificar(null, null)).isFalse();
    }

    @Test
    @DisplayName("Hashes vacíos, en blanco o malformados se rechazan sin lanzar excepciones")
    void verificar_hashes_en_blanco_o_malformados_no_lanza_excepcion() {
        List<String> invalidos = List.of(
                "",
                " ",
                "\t\n",
                "$",
                "pbkdf2",
                "pbkdf2$",
                "pbkdf2$$$",
                "no-es-un-hash",
                "sha256",
                "pbkdf2$600000$solo-tres-partes",
                "pbkdf2$abc$AAAA$AAAA",
                "pbkdf2$600000$####$####",
                "pbkdf2$600000$AAAA$AAAA",
                "pbkdf2$600000$" + Base64.getEncoder().encodeToString(new byte[BYTES_SAL])
                        + "$" + Base64.getEncoder().encodeToString(new byte[BYTES_DERIVADO - 1]),
                "pbkdf2$600000$" + Base64.getEncoder().encodeToString(new byte[BYTES_SAL - 1])
                        + "$" + Base64.getEncoder().encodeToString(new byte[BYTES_DERIVADO]));

        for (String guardada : invalidos) {
            assertThatCode(() -> PasswordUtil.verificar(CLAVE, guardada))
                    .as("hash inválido: [%s]", guardada)
                    .doesNotThrowAnyException();
            assertThat(PasswordUtil.verificar(CLAVE, guardada))
                    .as("resultado para hash inválido: [%s]", guardada)
                    .isFalse();
        }

        assertThat(PasswordUtil.verificar("   ", hashA))
                .as("una clave en blanco no debe autenticar")
                .isFalse();
    }

    @Test
    @DisplayName("Se rechazan iteraciones fuera del rango 100.000–1.000.000 sin derivar")
    void verificar_rechaza_iteraciones_fuera_de_rango() {
        Partes partes = partes(hashA);
        String sal = Base64.getEncoder().encodeToString(partes.sal());
        String derivado = Base64.getEncoder().encodeToString(partes.derivado());

        for (int iteraciones : List.of(-1, 0, 1, 99_999, 1_000_001, Integer.MAX_VALUE)) {
            String guardada = "pbkdf2$" + iteraciones + "$" + sal + "$" + derivado;
            assertThatCode(() -> PasswordUtil.verificar(CLAVE, guardada))
                    .as("iteraciones fuera de rango: %d", iteraciones)
                    .doesNotThrowAnyException();
            assertThat(PasswordUtil.verificar(CLAVE, guardada))
                    .as("iteraciones fuera de rango: %d", iteraciones)
                    .isFalse();
        }
    }

    @Test
    @DisplayName("Una sal o un derivado manipulados invalidan el hash")
    void verificar_rechaza_sal_o_derivado_manipulados() {
        Partes original = partes(hashA);

        byte[] salAlterada = original.sal().clone();
        salAlterada[0] ^= 0x01;
        byte[] derivadoAlterado = original.derivado().clone();
        derivadoAlterado[derivadoAlterado.length - 1] ^= 0x01;

        String salManipulada = "pbkdf2$" + original.iteraciones() + "$"
                + Base64.getEncoder().encodeToString(salAlterada) + "$"
                + Base64.getEncoder().encodeToString(original.derivado());
        String derivadoManipulado = "pbkdf2$" + original.iteraciones() + "$"
                + Base64.getEncoder().encodeToString(original.sal()) + "$"
                + Base64.getEncoder().encodeToString(derivadoAlterado);

        assertThatCode(() -> PasswordUtil.verificar(CLAVE, salManipulada))
                .doesNotThrowAnyException();
        assertThat(PasswordUtil.verificar(CLAVE, salManipulada))
                .as("una sal alterada no debe validar")
                .isFalse();
        assertThat(PasswordUtil.verificar(CLAVE, derivadoManipulado))
                .as("un derivado alterado no debe validar")
                .isFalse();
    }

    @Test
    @DisplayName("Hashes truncados en cualquier posición se rechazan sin lanzar excepciones")
    void verificar_rechaza_hashes_truncados() {
        Partes original = partes(hashA);
        String sal = Base64.getEncoder().encodeToString(original.sal());
        String derivado = Base64.getEncoder().encodeToString(original.derivado());

        List<String> truncados = List.of(
                hashA.substring(0, 3),
                hashA.substring(0, hashA.indexOf('$')),
                hashA.substring(0, hashA.lastIndexOf('$')),
                // Quitar solo el relleno Base64 ("=") conserva los 32 bytes del
                // derivado, así que no es un hash truncado; desde el segundo
                // carácter sí se pierden bytes y debe rechazarse.
                hashA.substring(0, hashA.length() - 2),
                hashA.substring(0, hashA.length() - 4),
                "pbkdf2$600000$" + sal,
                "pbkdf2$600000$" + sal + "$",
                "pbkdf2$600000$" + sal + "$" + derivado.substring(0, derivado.length() / 2),
                "pbkdf2$600000$" + Base64.getEncoder().encodeToString(
                        Arrays.copyOf(original.sal(), 8)) + "$" + derivado,
                "pbkdf2$600000$" + sal + "$" + Base64.getEncoder().encodeToString(
                        Arrays.copyOf(original.derivado(), 16)));

        for (String truncado : truncados) {
            assertThatCode(() -> PasswordUtil.verificar(CLAVE, truncado))
                    .as("hash truncado: [%s]", truncado)
                    .doesNotThrowAnyException();
            assertThat(PasswordUtil.verificar(CLAVE, truncado))
                    .as("resultado para hash truncado: [%s]", truncado)
                    .isFalse();
        }
    }

    @Test
    @DisplayName("El SHA-256 heredado se acepta en minúsculas o mayúsculas y rechaza otra clave")
    void verificar_compatibilidad_con_sha256_heredado() {
        String legado = HashUtil.sha256("demo12345");

        assertThat(legado).matches(FORMATO_SHA256);
        assertThat(PasswordUtil.verificar("demo12345", legado)).isTrue();
        assertThat(PasswordUtil.verificar("demo12345", legado.toUpperCase(Locale.ROOT))).isTrue();
        assertThat(PasswordUtil.verificar("otra-clave", legado)).isFalse();
        assertThat(PasswordUtil.verificar(null, legado)).isFalse();
    }

    @Test
    @DisplayName("63 o 65 hexadecimales, o 64 caracteres no hexadecimales, no se confunden con SHA-256")
    void verificar_no_confunde_sha256_con_formatos_parecidos() {
        String legado = HashUtil.sha256(CLAVE);

        List<String> parecidos = List.of(
                legado.substring(0, 63),
                legado + "0",
                "g".repeat(64),
                legado.substring(0, 62) + "zz",
                " " + legado);

        for (String guardada : parecidos) {
            assertThatCode(() -> PasswordUtil.verificar(CLAVE, guardada))
                    .as("formato parecido a SHA-256: [%s]", guardada)
                    .doesNotThrowAnyException();
            assertThat(PasswordUtil.verificar(CLAVE, guardada))
                    .as("resultado para formato parecido: [%s]", guardada)
                    .isFalse();
        }
    }

    @Test
    @DisplayName("El SHA-256 heredado es estable con UTF-8 y distingue formas Unicode normalizadas")
    void verificar_sha256_heredado_con_unicode() {
        String clave = "contraseña-ñandú-✓";
        String legado = HashUtil.sha256(clave);

        assertThat(PasswordUtil.verificar(clave, legado)).isTrue();
        assertThat(PasswordUtil.verificar(Normalizer.normalize(clave, Normalizer.Form.NFD), legado))
                .as("otra forma Unicode no debe autenticar")
                .isFalse();
    }

    @Test
    @DisplayName("La migración desde SHA-256 produce un PBKDF2 válido y conserva el acceso")
    void migracion_desde_sha256_produce_un_pbkdf2_valido() {
        String legado = HashUtil.sha256(CLAVE);
        assertThat(PasswordUtil.verificar(CLAVE, legado))
                .as("el hash histórico debe seguir autenticando")
                .isTrue();

        String migrado = hashA;
        assertThat(migrado)
                .startsWith("pbkdf2$")
                .isNotEqualTo(legado)
                .doesNotMatch(FORMATO_SHA256);
        assertThat(PasswordUtil.verificar(CLAVE, migrado))
                .as("el hash PBKDF2 que reemplaza al histórico debe autenticar")
                .isTrue();
    }

    private static Partes partes(String guardada) {
        Matcher matcher = FORMATO_PBKDF2.matcher(guardada);
        assertThat(matcher.matches()).as("formato PBKDF2: [%s]", guardada).isTrue();
        return new Partes(
                Integer.parseInt(matcher.group(1)),
                Base64.getDecoder().decode(matcher.group(2)),
                Base64.getDecoder().decode(matcher.group(3)));
    }

    private record Partes(int iteraciones, byte[] sal, byte[] derivado) {
    }
}
