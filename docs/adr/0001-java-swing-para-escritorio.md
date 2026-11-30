# 0001 · Usar Java Swing para la interfaz de escritorio

- **Estado:** aceptado
- **Fecha:** 2026-11-28
- **Decisores:** equipo de Química Andina
- **Contexto técnico:** Java 21, aplicación interna, MariaDB 11

## Contexto y problema

El sistema debe registrar asistencia desde una PC de oficina o un quiosco dentro de la empresa. Las personas usuarias son pocas: un administrador de Recursos Humanos y el personal de la empresa. La instalación no dispone de servidor de aplicaciones ni de infraestructura web, y se busca que el despliegue sea un único artefacto ejecutable.

El problema es elegir una tecnología de interfaz que permita construir formularios, tablas y mensajes de validación con el menor costo operativo posible, manteniendo el foco en las reglas de negocio y no en la infraestructura.

## Opciones consideradas

1. **Java Swing** con Look and Feel del sistema o Nimbus, empaquetado como fat jar.
2. **JavaFX**, con un runtime y módulos adicionales.
3. **Aplicación web** con Spring Boot y navegador.
4. **Electron u otra tecnología de escritorio basada en web**.

## Decisión

Se usa **Java Swing** para la interfaz de escritorio. La aplicación se empaqueta como jar ejecutable con dependencias (`target/asistencia-<versión>-jar-with-dependencies.jar`) y se ejecuta con JDK 21. La navegación es simple: login, panel de administración y portal del trabajador, con un Look and Feel configurado en `Principal`.

Swing permite reutilizar el mismo lenguaje y el mismo proceso que el resto del sistema, sin agregar un servidor ni un runtime separado. Para este dominio acotado, los componentes estándar (`JFrame`, `JTable`, `JOptionPane`, `GridBagLayout`) cubren los formularios y reportes necesarios.

## Consecuencias

### Positivas

- Un solo artefacto de despliegue: el fat jar incluye la interfaz, la lógica y el driver de base.
- No hay servidor web, sesiones HTTP, CORS ni despliegue de frontend.
- La conexión JDBC es directa y el arranque es inmediato en la red local.
- El equipo mantiene una sola base tecnológica: Java.

### Negativas y riesgos

- La interfaz no es accesible desde un navegador ni desde un dispositivo móvil.
- Swing no tiene un sistema de componentes tan productivo como un framework web moderno; el código de las ventanas mezcla construcción de UI con llamadas a servicios.
- Las pruebas automatizadas de UI siguen siendo costosas; en v3 se agregó una suite headless de paneles y componentes, pero las ventanas completas se validan con capturas.
- **Mitigado en v3:** `TareasUI` ejecuta login, marcaciones y consultas fuera del hilo de eventos con cursor de espera y controles deshabilitados.
- La apariencia depende del Look and Feel y del sistema operativo.

## Alternativas descartadas

- **JavaFX:** requiere módulos y un runtime adicional; el equipo no lo usa y el caso no necesita animaciones ni gráficos.
- **Aplicación web:** agrega servidor, autenticación HTTP, despliegue y soporte de navegadores para un escenario de oficina que ya tiene una PC con Java.
- **Electron:** incorpora Node.js y un navegador embebido; no aprovecha el ecosistema Java existente y aumenta el tamaño del artefacto.

## Referencias

- [Arquitectura](../ARCHITECTURE.md)
- [ADR 0002 · JDBC sin ORM](0002-jdbc-sin-orm.md)
- [README](../../README.md)
