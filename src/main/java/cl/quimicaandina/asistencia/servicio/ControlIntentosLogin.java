package cl.quimicaandina.asistencia.servicio;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * Rastreador en memoria de intentos fallidos de inicio de sesión.
 *
 * <p>Después de {@value #INTENTOS_MAXIMOS} fallos consecutivos para un mismo
 * correo, el acceso queda bloqueado durante {@link #DURACION_BLOQUEO}. El
 * bloqueo vive en la memoria del proceso: al reiniciar la aplicación se
 * libera. El {@link Clock} se inyecta para que las pruebas no dependan del
 * reloj real.</p>
 *
 * <p>Los intentos también se cuentan para correos inexistentes: así el bloqueo
 * no revela si una cuenta existe. Los estados se purgan al cumplirse el
 * bloqueo o al pasar la ventana de intentos.</p>
 */
public final class ControlIntentosLogin {

    public static final int INTENTOS_MAXIMOS = 5;
    public static final Duration DURACION_BLOQUEO = Duration.ofMinutes(15);

    private static final Duration VENTANA_FALLOS = Duration.ofMinutes(15);

    private final Clock reloj;
    private final Map<String, Estado> estados = new HashMap<>();

    public ControlIntentosLogin(Clock reloj) {
        this.reloj = Objects.requireNonNull(reloj, "reloj");
    }

    /** Indica si el correo está bloqueado en este instante. */
    public synchronized boolean estaBloqueado(String correo) {
        String clave = clave(correo);
        Estado estado = estados.get(clave);
        if (estado == null || estado.bloqueadoHasta == null) {
            return false;
        }
        Instant ahora = reloj.instant();
        if (ahora.isBefore(estado.bloqueadoHasta)) {
            return true;
        }
        estados.remove(clave);
        return false;
    }

    /** Suma un fallo y activa el bloqueo al alcanzar el máximo. */
    public synchronized void registrarFallo(String correo) {
        Instant ahora = reloj.instant();
        purgar(ahora);
        Estado estado = estados.computeIfAbsent(clave(correo), ignorado -> new Estado());
        if (estado.bloqueadoHasta != null) {
            if (ahora.isBefore(estado.bloqueadoHasta)) {
                return;
            }
            estado.fallos = 0;
            estado.bloqueadoHasta = null;
        }
        estado.fallos++;
        estado.ultimoIntento = ahora;
        if (estado.fallos >= INTENTOS_MAXIMOS) {
            estado.bloqueadoHasta = ahora.plus(DURACION_BLOQUEO);
        }
    }

    /** Un login correcto limpia los fallos acumulados del correo. */
    public synchronized void registrarExito(String correo) {
        estados.remove(clave(correo));
    }

    /** Fallos acumulados; visible para pruebas y diagnóstico. */
    public synchronized int fallos(String correo) {
        Estado estado = estados.get(clave(correo));
        return estado == null ? 0 : estado.fallos;
    }

    private void purgar(Instant ahora) {
        estados.values().removeIf(estado -> {
            if (estado.bloqueadoHasta != null) {
                return !ahora.isBefore(estado.bloqueadoHasta);
            }
            return estado.ultimoIntento != null
                    && ahora.isAfter(estado.ultimoIntento.plus(VENTANA_FALLOS));
        });
    }

    private static String clave(String correo) {
        return correo == null ? "" : correo.trim().toLowerCase(Locale.ROOT);
    }

    private static final class Estado {
        private int fallos;
        private Instant ultimoIntento;
        private Instant bloqueadoHasta;
    }
}
