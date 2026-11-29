# 0004 · Almacenar contraseñas con PBKDF2

- **Estado:** aceptado
- **Fecha:** 2026-11-28
- **Decisores:** equipo de Química Andina
- **Contexto técnico:** Java 21, MariaDB, autenticación local

## Contexto y problema

La versión académica anterior guardaba la clave como SHA-256 hexadecimal sin sal. Ese esquema es rápido de calcular, vulnerable a tablas precomputadas y no permite aumentar el costo con el tiempo. La base histórica ya contiene hashes SHA-256 y no se quiere pedir a todas las personas que cambien su clave de inmediato.

La aplicación no tiene un proveedor de identidad externo ni un servidor de autenticación. El login es local contra la tabla `empleado`.

## Opciones consideradas

1. **PBKDF2WithHmacSHA256** con sal aleatoria e iteraciones configurables.
2. **bcrypt** mediante una dependencia adicional.
3. **Argon2** mediante una dependencia adicional.
4. **Mantener SHA-256** y aceptar el riesgo.

## Decisión

Se usa **PBKDF2WithHmacSHA256**:

- 16 bytes de sal generados con `SecureRandom`.
- 600.000 iteraciones y una derivación de 256 bits.
- Formato almacenado: `pbkdf2$<iteraciones>$<salBase64>$<hashBase64>`.
- Verificación con `MessageDigest.isEqual` para comparación en tiempo constante.
- Aceptación de un SHA-256 hexadecimal de 64 caracteres solo para cuentas históricas.
- Migración transparente: cuando un SHA-256 se verifica correctamente, el servicio calcula un PBKDF2 y actualiza `empleado.clave`.
- La columna `clave` es `VARCHAR(255)`, suficiente para el formato actual.

La política de longitud mínima (6 caracteres) se valida en `ServicioUsuarios` y es independiente del algoritmo de hash.

## Consecuencias

### Positivas

- Cada contraseña tiene una sal única; dos claves iguales producen hashes distintos.
- El costo de cálculo es ajustable y mucho mayor que SHA-256.
- Las cuentas históricas siguen funcionando y se migran sin intervención manual.
- No se almacena ni se registra la clave en texto plano.
- El formato es legible y permite identificar la versión del algoritmo.

### Negativas y riesgos

- Un login con 600.000 iteraciones consume tiempo de CPU; desde v3 se ejecuta fuera del EDT con `TareasUI`, por lo que la ventana muestra progreso en lugar de congelarse.
- No hay *pepper* ni clave maestra separada de la base.
- Un hash SHA-256 permanece en la base hasta que la persona inicie sesión; si nunca lo hace, no se migra.
- La política mínima de 6 caracteres es débil para un sistema real.
- No hay bloqueo por intentos fallidos, límite de frecuencia ni recuperación de clave por autoservicio.
- Cambiar el número de iteraciones exige una decisión de migración; el verificador acepta entre 100.000 y 1.000.000.

## Alternativas descartadas

- **bcrypt:** es una buena opción, pero requiere una dependencia adicional y el equipo ya tiene PBKDF2 disponible en la biblioteca estándar de Java. Para el alcance del proyecto, agregar una dependencia no aportaba una ventaja decisiva.
- **Argon2:** ofrece resistencia a ataques con GPU, pero exige una dependencia nativa o de terceros y más configuración de memoria. Se deja como evolución futura.
- **Mantener SHA-256:** no cumple el objetivo de mejorar la seguridad de las credenciales y deja el esquema anterior sin fecha de salida.

## Referencias

- [Arquitectura](../ARCHITECTURE.md)
- [PasswordUtil](../../src/main/java/cl/quimicaandina/asistencia/util/PasswordUtil.java)
- [HashUtil](../../src/main/java/cl/quimicaandina/asistencia/util/HashUtil.java)
- [Migración V2 · password length](../../database/migrations/V2__password_length.sql)
