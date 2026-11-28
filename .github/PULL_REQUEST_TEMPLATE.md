# Descripción

Contá qué cambia y por qué. Si corrige un issue, referencialo con `Closes #123`.

## Tipo de cambio

- [ ] Corrección de error
- [ ] Nueva funcionalidad o regla de negocio
- [ ] Mejora de build, pruebas o CI
- [ ] Documentación
- [ ] Refactorización sin cambio de comportamiento

## Cómo se probó

Describí los comandos y el escenario manual que usaste. Si hay evidencia
(capturas, salida de pruebas), agregala sin datos personales reales.

## Checklist

- [ ] `.\mvnw.cmd verify` pasa localmente (en Linux/macOS: `./mvnw verify`).
- [ ] Agregué o actualicé las pruebas necesarias y pasan.
- [ ] Si toqué el perfil `integration`, `.\mvnw.cmd verify -Pintegration` pasa.
- [ ] Actualicé la documentación afectada (`README.md`, `docs/`, `CHANGELOG.md`).
- [ ] Los commits siguen Conventional Commits en español.
- [ ] No incluí datos personales reales, contraseñas ni secretos.
- [ ] El cambio respeta el alcance del proyecto y las reglas V1–V6.

## Notas para quien revisa

Riesgos, migraciones de base de datos, cambios de configuración o pasos de
despliegue que deba conocer antes del merge.
