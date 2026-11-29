# 0005 · Pasar de `Pruebas.java` a JUnit 5

- **Estado:** aceptado
- **Fecha:** 2026-11-28
- **Decisores:** equipo de Química Andina
- **Contexto técnico:** Maven, JUnit 5, Mockito, AssertJ, H2 y Testcontainers

## Contexto y problema

La verificación original era `src/test/java/Pruebas.java`: una clase con `main`, contadores estáticos y `System.out`. El programa comprobaba límites de horario, estados y hashes, pero tenía límites importantes:

- No estaba integrada al ciclo de build: había que compilarla y ejecutarla a mano.
- Se detenía en la primera falla con `AssertionError` y no informaba un resumen por caso.
- No distinguía pruebas unitarias de integración.
- No generaba reportes para CI ni permitía ejecutar un subconjunto.
- No tenía nombres descriptivos ni una estructura de setup reutilizable.

El proyecto migró a Maven y necesita una suite que pueda correr en cada cambio, sin base de datos para las reglas y con una opción explícita para la integración.

## Opciones consideradas

1. **JUnit 5 + Mockito + AssertJ**, ejecutado por Maven Surefire.
2. **TestNG**, con otra estructura de anotaciones.
3. **Mantener `Pruebas.java`** y llamarlo desde el build.
4. **JUnit 4**, con menos integración con las dependencias actuales.

## Decisión

Se adopta **JUnit 5**:

- Las pruebas unitarias de reglas viven en `ServicioAsistenciaTest` y usan Mockito para el DAO.
- `PasswordUtilTest` verifica hash, sal, verificación y formatos corruptos sin mocks.
- `ServicioUsuariosTest` cubre alta, duplicados, credenciales y roles.
- `RegistroDaoJdbcTest` usa H2 en modo MySQL y se marca con `@Tag("integration")`.
- Las aserciones usan AssertJ (`assertThat`, `assertThatThrownBy`).
- Los nombres de métodos y `@DisplayName` están en español y describen el comportamiento.
- Las pruebas no dependen de la hora real: reciben un `LocalDateTime` explícito.
- El perfil Maven `integration` quita la exclusión de los tests etiquetados `integration`; por defecto solo corren los unitarios.
- `PruebaHumo` se retiró en v3; la verificación contra una base real vive en `MariaDbAsistenciaIT`, dentro del build y del CI.

La suite se ejecuta con:

```powershell
.\mvnw.cmd verify
.\mvnw.cmd verify -Pintegration
```

## Consecuencias

### Positivas

- `mvnw verify` compila y ejecuta las pruebas en un solo comando.
- Cada regla tiene un caso aislado y un nombre que explica el negocio.
- Las pruebas de servicio no necesitan MariaDB ni Docker.
- La integración con CI, JaCoCo y SpotBugs queda disponible sin scripts adicionales.
- Un fallo indica el caso exacto y no obliga a leer una salida de consola.

### Negativas y riesgos

- La suite con H2 no reproduce todas las diferencias de comportamiento de MariaDB.
- Las ventanas completas y los diálogos modales siguen sin pruebas automatizadas:
  la suite headless cubre los paneles, pero no un ciclo real de ventana.
- La suite `MariaDbAsistenciaIT` requiere Docker y suma tiempo al perfil `integration`.
- Las pruebas de integración requieren Docker si usan Testcontainers.
- La cobertura de código mide líneas, no la calidad de las aserciones.

## Alternativas descartadas

- **TestNG:** es maduro, pero JUnit 5 es el estándar del ecosistema Maven actual y ya estaba previsto en el `pom.xml`.
- **Mantener `Pruebas.java`:** no ofrece integración con Surefire, filtros por etiqueta ni reportes.
- **JUnit 4:** obliga a una dependencia anterior y no aprovecha las extensiones ni la API moderna.

## Referencias

- [Arquitectura](../ARCHITECTURE.md)
- [Pruebas JUnit](../../src/test/java)
- [Contribución](../../CONTRIBUTING.md)
- [ADR 0003 · Reglas de negocio en el servicio](0003-reglas-de-negocio-en-servicio.md)
