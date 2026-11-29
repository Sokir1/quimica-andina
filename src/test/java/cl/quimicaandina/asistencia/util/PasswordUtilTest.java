package cl.quimicaandina.asistencia.util;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Pruebas de {@link PasswordUtil}: PBKDF2 con sal aleatoria y lectura de los
 * hashes SHA-256 historicos. No usan mocks ni base de datos.
 */
@DisplayName("PasswordUtil: PBKDF2 con sal y compatibilidad SHA-256")
class PasswordUtilTest {

    @Test
    @DisplayName("Dos hashes de la misma clave son distintos porque la sal es aleatoria")
    void hash_de_la_misma_clave_es_distinto_en_cada_llamada() {
        String primero = PasswordUtil.hash("clave-segura");
        String segundo = PasswordUtil.hash("clave-segura");

        assertThat(primero)
                .startsWith("pbkdf2$")
                .isNotEqualTo(segundo);
        assertThat(PasswordUtil.verificar("clave-segura", primero)).isTrue();
        assertThat(PasswordUtil.verificar("clave-segura", segundo)).isTrue();
    }

    @Test
    @DisplayName("La verificacion acepta la clave correcta")
    void verificar_acepta_la_clave_correcta() {
        String hash = PasswordUtil.hash("clave-segura");

        assertThat(PasswordUtil.verificar("clave-segura", hash)).isTrue();
    }

    @Test
    @DisplayName("La verificacion rechaza una clave incorrecta")
    void verificar_rechaza_la_clave_incorrecta() {
        String hash = PasswordUtil.hash("clave-segura");

        assertThat(PasswordUtil.verificar("clave-correcta", hash)).isFalse();
        assertThat(PasswordUtil.verificar("CLAVE-SEGURA", hash)).isFalse();
    }

    @Test
    @DisplayName("Se aceptan los hashes SHA-256 historicos, en minusculas o mayusculas")
    void verificar_acepta_hash_sha256_heredado() {
        String legado = HashUtil.sha256("demo12345");

        assertThat(PasswordUtil.verificar("demo12345", legado)).isTrue();
        assertThat(PasswordUtil.verificar("demo12345", legado.toUpperCase(java.util.Locale.ROOT)))
                .isTrue();
        assertThat(PasswordUtil.verificar("otra-clave", legado)).isFalse();
    }

    @Test
    @DisplayName("Un hash corrupto o malformado devuelve false y no lanza excepciones inesperadas")
    void verificar_hash_malformado_devuelve_false_sin_excepcion() {
        List<String> corruptos = List.of(
                "",
                "no-es-un-hash",
                "pbkdf2",
                "pbkdf2$600000$solo-tres-partes",
                "pbkdf2$abc$AAAA$AAAA",
                "pbkdf2$600000$####$####",
                "pbkdf2$600000$AAAA$AAAA",
                "pbkdf2$999$AAAA$AAAA",
                "pbkdf2$600000$AAAAAAAAAAAAAAAAAAAAAA==$AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
                "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcde");

        for (String guardada : corruptos) {
            assertThatCode(() -> PasswordUtil.verificar("clave", guardada))
                    .as("hash malformado: [%s]", guardada)
                    .doesNotThrowAnyException();
            assertThat(PasswordUtil.verificar("clave", guardada))
                    .as("resultado para hash malformado: [%s]", guardada)
                    .isFalse();
        }
    }

    @Test
    @DisplayName("Clave o hash nulos se rechazan sin excepcion")
    void verificar_con_parametros_nulos_devuelve_false() {
        String hash = PasswordUtil.hash("clave-segura");

        assertThat(PasswordUtil.verificar(null, hash)).isFalse();
        assertThat(PasswordUtil.verificar("clave-segura", null)).isFalse();
    }

    @Test
    @DisplayName("La longitud minima no se valida aqui: una clave de cinco caracteres se hashea")
    void clave_corta_se_hashea_porque_la_longitud_minima_se_valida_en_el_servicio() {
        // PasswordUtil solo deriva hashes; la politica de 8 caracteres vive en
        // ServicioUsuarios (ver ServicioUsuariosTest). Esta prueba documenta
        // que la utilidad no rechaza claves cortas por si misma.
        String hash = PasswordUtil.hash("12345");

        assertThat(hash).startsWith("pbkdf2$");
        assertThat(PasswordUtil.verificar("12345", hash)).isTrue();
    }
}
