package cl.quimicaandina.asistencia.ui;

import static org.assertj.core.api.Assertions.assertThat;

import cl.quimicaandina.asistencia.servicio.ExcepcionNegocio;
import java.sql.SQLException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Pruebas de {@link ErroresUI}: una violacion de integridad no es una caida de
 * conexion y solo los estados SQL de conexion (prefijo 08) usan el mensaje de
 * "no pudimos conectar".
 */
@DisplayName("ErroresUI: integridad de negocio frente a caidas de conexion")
class ErroresUITest {

    @Test
    @DisplayName("Un duplicado (SQLState 23000) se muestra como error generico, no de conexion")
    void un_duplicado_no_es_un_problema_de_conexion() {
        SQLException duplicado =
                new SQLException("Duplicate entry 'ana@empresa.cl' for key 'correo'", "23000");

        String mensaje = ErroresUI.mensaje(duplicado);

        assertThat(mensaje).isEqualTo(Textos.t("comun.error.generico"));
        assertThat(mensaje).isNotEqualTo(Textos.t("comun.error.conexion"));
    }

    @Test
    @DisplayName("Una conexion rechazada (SQLState 08001) si se muestra como problema de conexion")
    void una_conexion_rechazada_si_es_un_problema_de_conexion() {
        SQLException caida = new SQLException("Connection refused", "08001");

        assertThat(ErroresUI.mensaje(caida)).isEqualTo(Textos.t("comun.error.conexion"));
    }

    @Test
    @DisplayName("El recorrido de causas detecta un SQLState de conexion anidado")
    void el_recorrido_de_causas_detecta_una_conexion_anidada() {
        RuntimeException envuelto = new RuntimeException("Fallo al abrir la conexion",
                new SQLException("Communications link failure", "08S01"));

        assertThat(ErroresUI.mensaje(envuelto)).isEqualTo(Textos.t("comun.error.conexion"));
    }

    @Test
    @DisplayName("Una excepcion de negocio conserva su texto y no se confunde con la conexion")
    void una_excepcion_de_negocio_muestra_su_mensaje() {
        ExcepcionNegocio negocio =
                new ExcepcionNegocio("V1: Ya existe un registro de entrada para hoy.");

        String mensaje = ErroresUI.mensaje(negocio);

        assertThat(mensaje).isEqualTo("Ya existe un registro de entrada para hoy.");
        assertThat(mensaje).isNotEqualTo(Textos.t("comun.error.conexion"));
    }
}
