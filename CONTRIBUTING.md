# Contribuir a Química Andina

Gracias por querer mejorar el proyecto. Antes de abrir un cambio, leé la [arquitectura](docs/ARCHITECTURE.md), las [decisiones de diseño](docs/adr/) y la [guía de usuario](docs/GUIA-USUARIO.md). Eso evita proponer cambios que rompan reglas del caso o que dupliquen lógica existente.

El proyecto es una aplicación de escritorio de un solo dominio: asistencia de personal. Mantené el alcance chico y explícito.

## Entorno de desarrollo

### Requisitos

- **JDK 21** o superior.
- **MariaDB 11** para ejecutar la aplicación contra una base real.
- **Docker** solo para las pruebas de integración que usan Testcontainers.
- **PowerShell** en Windows; en Linux o macOS usá `./mvnw`.

No hace falta instalar Maven: el repositorio incluye el wrapper.

### Puesta en marcha

1. Cloná el repositorio y entrá a la raíz del proyecto.
2. Creá la base con `database/schema-demo.sql`, como se explica en el [README](README.md#cómo-ejecutarlo). Usá una instancia de demostración y datos ficticios.
3. Exportá las variables de conexión en la misma terminal donde vas a compilar o ejecutar:

```powershell
$env:DB_URL = 'jdbc:mariadb://localhost:3306/sistema_asistencia'
$env:DB_USER = 'asistencia'
$env:DB_PASSWORD = 'una-clave-local'
```

4. Verificá que el build funcione antes de tocar código:

```powershell
.\mvnw.cmd clean verify
```

### Build y ejecución

| Objetivo | Comando |
| --- | --- |
| Compilar y ejecutar pruebas unitarias | `.\mvnw.cmd verify` |
| Ciclo corto, solo pruebas | `.\mvnw.cmd test` |
| Incluir pruebas de integración | `.\mvnw.cmd verify -Pintegration` |
| Generar el fat jar | `.\mvnw.cmd clean package` |
| Ejecutar la aplicación | `java -jar target\asistencia-2.0.0-jar-with-dependencies.jar` |

El jar incluye las dependencias de ejecución. Si el comando de ejecución falla por `DB_PASSWORD`, revisá que la variable esté definida en esa terminal.

## Convención de commits

Se usa **Conventional Commits en español**. El asunto va en imperativo, sin punto final y con un máximo aproximado de 72 caracteres.

```text
<tipo>(<ámbito>): <descripción breve>
```

Tipos aceptados:

| Tipo | Uso |
| --- | --- |
| `feat` | Nueva funcionalidad o regla de negocio. |
| `fix` | Corrección de un comportamiento incorrecto. |
| `docs` | Cambios en README, arquitectura, ADRs o guías. |
| `test` | Pruebas nuevas o ajustes de pruebas. |
| `refactor` | Cambio interno sin alterar el comportamiento. |
| `build` | Cambios de Maven, dependencias o empaquetado. |
| `ci` | Cambios en GitHub Actions. |
| `perf` | Mejora de rendimiento. |
| `chore` | Tareas menores de mantenimiento. |

Ámbitos sugeridos: `asistencia`, `usuarios`, `login`, `dao`, `ui`, `db`, `docs`, `build`, `ci`.

Ejemplos:

```text
feat(asistencia): rechazar salida anterior a la entrada
fix(login): migrar hash SHA-256 al iniciar sesion
docs(adr): documentar la decision de PBKDF2
test(asistencia): cubrir limite exacto de las 09:30
```

Reglas adicionales:

- Un commit debe representar un cambio lógico; evitá mezclar refactor, funcionalidad y formato.
- Si el cambio rompe compatibilidad, usá `feat!:` o incluí `BREAKING CHANGE:` en el cuerpo.
- El cuerpo es opcional y explica **por qué**, no repite el qué.
- No incluyas credenciales, datos personales reales ni archivos generados (`target/`, `.env`).

## Cómo agregar una regla de negocio

Las reglas de marcación viven en `ServicioAsistencia`. Las reglas de gestión de usuarios, en `ServicioUsuarios`. No las pongas en la interfaz ni en el DAO: la interfaz solo muestra mensajes y el DAO solo ejecuta SQL.

### 1. Definí la regla y su límite

Antes de escribir código, respondé por escrito:

- ¿Qué operación se valida: entrada, salida o ambas?
- ¿La regla bloquea la marcación o solo cambia el estado guardado?
- ¿El límite es inclusivo o exclusivo? Por ejemplo, 09:30:00 es puntual y 09:30:01 es atrasada.
- ¿Qué mensaje necesita la persona usuaria?

### 2. Implementala en el servicio

- Agregá la validación en el método correspondiente (`marcarEntrada`, `marcarSalida` o el servicio de usuarios).
- Usá constantes para los umbrales; no repitas números mágicos.
- Si la regla bloquea, lanzá `ExcepcionNegocio` con un mensaje en español y, si aplica, el código de regla (`V1`, `V2`, etc.).
- Si la regla solo clasifica, calculá el estado antes de llamar al DAO.
- No consultes la base desde la interfaz ni desde un componente Swing.

### 3. Agregá pruebas automatizadas

Las pruebas nuevas van en `src/test/java` con JUnit 5, Mockito y AssertJ. Las de componentes Swing usan `-Djava.awt.headless=true` (ya configurado en el `pom.xml`) y se apoyan en `UiTestSupport`. No agregues un `main` con `System.out`: la suite se ejecuta con Maven.

Ejemplo de una prueba de límite para una entrada:

```java
package cl.quimicaandina.asistencia.servicio;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import cl.quimicaandina.asistencia.dao.RegistroDao;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class ServicioAsistenciaTest {

    @Test
    @DisplayName("una entrada a las 09:30:01 se registra como ATRASADA")
    void entrada_despues_del_limite_se_registra_como_atrasada() {
        RegistroDao dao = mock(RegistroDao.class);
        LocalDate fecha = LocalDate.of(2026, 10, 5);
        when(dao.buscarPorEmpleadoYFecha(7, fecha)).thenReturn(null);
        ServicioAsistencia servicio = new ServicioAsistencia(dao);
        LocalDateTime momento = LocalDateTime.of(2026, 10, 5, 9, 30, 1);

        String mensaje = servicio.marcarEntrada(7, momento);

        assertThat(mensaje).contains("ATRASADA");
        verify(dao).insertarEntrada(7, fecha, LocalTime.of(9, 30, 1), "ATRASADA");
    }
}
```

Para una regla que rechaza, usá `assertThatThrownBy`:

```java
assertThatThrownBy(() -> servicio.marcarEntrada(7, momento))
        .isInstanceOf(ExcepcionNegocio.class)
        .hasMessageContaining("V1");
```

Cubrí al menos el valor anterior, el valor exacto y el valor posterior al límite. Si la regla depende del día, probá un día hábil, un sábado y un domingo. No dependas de `LocalDateTime.now()`: pasá el momento como parámetro.

### 4. Actualizá la documentación

- Agregá la regla a la tabla de validaciones de [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md).
- Si la persona usuaria ve un estado o mensaje nuevo, actualizá [docs/GUIA-USUARIO.md](docs/GUIA-USUARIO.md).
- Si la decisión cambia la arquitectura o el modelo, agregá un ADR en [docs/adr/](docs/adr/) y enlazalo desde la arquitectura.
- Si la regla requiere una columna, tabla o restricción nueva, agregá una migración `V<n>__descripcion.sql` en `database/migrations/`, sincronizá la copia de `src/main/resources/db/migration/` con `.\scripts\migrate.ps1` y actualizá `database/schema-demo.sql`. No edites una migración ya aplicada. La política completa está en [docs/BASE-DE-DATOS.md](docs/BASE-DE-DATOS.md#8-política-de-cambios-de-esquema).

### 5. Verificá

```powershell
.\mvnw.cmd clean verify
```

La verificación debe terminar en `BUILD SUCCESS`. Si agregaste pruebas de integración, ejecutá también:

```powershell
.\mvnw.cmd verify -Pintegration
```

## Checklist de pull request

Antes de pedir revisión, confirmá:

- [ ] El cambio está en una rama propia; no se trabajó directamente sobre `main`.
- [ ] `.\mvnw.cmd clean verify` pasa sin errores.
- [ ] Las pruebas nuevas cubren el caso feliz, los límites y los rechazos.
- [ ] No hay credenciales, datos personales reales ni archivos de entorno en el diff.
- [ ] No se agregaron dependencias sin acordarlo con el equipo.
- [ ] `pom.xml`, `.mvn/` y los workflows se modifican solo si la tarea lo autoriza.
- [ ] La documentación afectada está actualizada (README, arquitectura, ADR o guía de usuario).
- [ ] Si cambió el esquema, hay una migración y el snapshot `database/schema-demo.sql` está actualizado.
- [ ] Si cambió la UI, se probó manualmente en Windows y se describió qué se verificó.
- [ ] Los commits siguen Conventional Commits en español.
- [ ] La descripción del PR explica el comportamiento antes y después, y sus limitaciones.

## Estilo y alcance

- Todo el código, los comentarios y la documentación van en **español** y **UTF-8**.
- Los nombres de paquetes y clases existentes no se renombran sin coordinación: otras tareas y la documentación dependen de esas rutas.
- En Mermaid, los identificadores no llevan acentos; los textos con caracteres especiales van entre comillas.
- No se incorporan nómina, biometría, app móvil ni multiempresa sin un ADR que lo justifique.
- Los datos de demostración son ficticios. Nunca uses RUN, correos, teléfonos o nombres de personas reales.
- Ante una duda de negocio, preguntá antes de inventar una regla. Es preferible un caso pendiente y documentado que una regla silenciosa.

## Dónde mirar

- [README](README.md): descripción, ejecución y pruebas.
- [Arquitectura](docs/ARCHITECTURE.md): capas, modelo de datos, secuencias y deuda técnica.
- [ADRs](docs/adr/): decisiones de Swing, JDBC, reglas en servicio, PBKDF2 y JUnit 5.
- [Guía de usuario](docs/GUIA-USUARIO.md): qué ve y qué hace la persona final.
