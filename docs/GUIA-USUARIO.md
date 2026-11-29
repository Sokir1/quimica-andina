# Guía de usuario · Control de asistencia

Esta guía explica cómo usar la aplicación de asistencia de Química Andina. Está pensada para el personal que marca su entrada y su salida todos los días.

## Qué hace la aplicación

La aplicación registra la hora en que usted llega y la hora en que se va. Con esos datos, Recursos Humanos puede consultar quién llegó atrasado, quién salió antes y quién no registró alguna marca.

La aplicación **no** calcula sueldos, bonos ni descuentos. Tampoco reemplaza una conversación con Recursos Humanos: si un dato no coincide con lo que pasó, avise por los canales internos.

## Antes de empezar

Necesita dos datos que le entrega Recursos Humanos:

- Su **correo** de la empresa, por ejemplo `empleado01@example.com`.
- Su **clave** personal.

La aplicación debe estar abierta en el computador de la oficina o en el quiosco. Si no la encuentra, consulte con la persona encargada de sistemas.

> La hora que se guarda es la del computador donde está abierta la aplicación. Si el reloj del equipo está mal, la marca también quedará mal.

## Cómo iniciar sesión

1. Abra la aplicación. Aparecerá la pantalla **Control de Asistencia**.
2. Escriba su correo en el campo **Correo**.
3. Escriba su clave en el campo **Clave**.
4. Presione **Entrar** o la tecla **Enter**.

Si los datos son correctos, se abrirá su portal de trabajador. Si algo falla, verá un mensaje:

| Mensaje | Qué significa | Qué hacer |
| --- | --- | --- |
| “El correo ingresado no está registrado en el sistema.” | El correo no existe o está mal escrito. | Revíselo y vuelva a intentar. Si persiste, avise a Recursos Humanos. |
| “La clave es incorrecta.” | El correo existe, pero la clave no coincide. | Revise la clave. Si no la recuerda, pida que se la restablezcan. |
| “El usuario está desactivado. Contacte al administrador.” | Su cuenta fue desactivada. | Comuníquese con Recursos Humanos. |
| “No fue posible conectar con la base de datos…” | La aplicación no pudo comunicarse con el servidor. | Avise a la persona de sistemas; no es un problema de su clave. |

Por seguridad, no comparta su clave y cierre la sesión cuando termine, especialmente en un quiosco.

## Su pantalla

Al entrar verá:

- Un saludo con su nombre.
- Un **reloj en vivo** con la hora y la fecha.
- Dos botones grandes: **MARCAR ENTRADA** y **MARCAR SALIDA**.
- El botón **Cerrar sesión**, arriba a la derecha.

## Cómo marcar la entrada

1. Confirme que el reloj muestra la hora correcta.
2. Presione **MARCAR ENTRADA**.
3. Espere el mensaje de confirmación. La aplicación le dirá la fecha, la hora y el estado de la entrada.

La entrada se puede marcar una sola vez por día. Si presiona el botón dos veces, la segunda vez verá un aviso y no se guardará una marca nueva.

El estado de la entrada será uno de estos:

- **PUNTUAL:** llegó a la hora de entrada de su turno o antes.
- **ATRASADA:** llegó después de la hora de entrada de su turno.

El límite es la hora de entrada configurada en su turno (por ejemplo, 07:00, 08:30 o 12:00). Si su usuario no tiene turno asignado, se usa 09:30:00 como respaldo. El límite es exacto: a la hora del turno la entrada es puntual; un segundo después ya queda como atrasada.

## Cómo marcar la salida

1. Marque la salida **después** de haber marcado la entrada.
2. Presione **MARCAR SALIDA**.
3. Espere el mensaje de confirmación.

La salida se puede marcar una sola vez por día. Si no existe una entrada para ese día, la aplicación rechazará la salida. Si la salida ya fue registrada, también la rechazará.

El estado de la salida será uno de estos:

- **NORMAL:** salió a la hora de salida de su turno o después.
- **ANTICIPADA:** salió antes de la hora de salida de su turno.

El límite es la hora de salida configurada en su turno (por ejemplo, 16:00, 17:30 o 20:00). Si su usuario no tiene turno asignado, se usa 17:30:00 como respaldo. El límite es exacto: a la hora del turno la salida es normal; un segundo antes queda como anticipada.

Si la fecha está registrada como feriado, la aplicación rechaza tanto la entrada como la salida con un mensaje que indica el motivo.

## Qué significan los estados

| Estado | Dónde aparece | Qué significa en palabras simples |
| --- | --- | --- |
| **PUNTUAL** | Entrada | Llegó dentro del horario esperado de su turno. |
| **ATRASADA** | Entrada | Llegó después de la hora de entrada de su turno. |
| **NORMAL** | Salida | Se retiró a la hora de salida de su turno o más tarde. |
| **ANTICIPADA** | Salida | Se retiró antes de la hora de salida de su turno. |

La aplicación bloquea las marcaciones en feriados registrados. Los permisos y las vacaciones todavía no se modelan: si tuvo un permiso especial, consulte con Recursos Humanos para que quede registrado por el canal correspondiente.

## Si se equivocó al marcar

La aplicación **no permite editar ni borrar marcas** desde la pantalla. Esto evita que una persona modifique su propio historial. Si se equivocó:

1. No intente marcar varias veces para “corregir” el error.
2. Anote qué pasó y a qué hora.
3. Avise a Recursos Humanos lo antes posible.

Casos frecuentes:

- **Marcó la entrada y en realidad no llegó:** avise a Recursos Humanos; la marca queda registrada con la hora del sistema.
- **Olvidó marcar la salida:** el registro quedará con la salida sin marcar. Avise para que se revise el caso.
- **Marcó la salida antes de tiempo por error:** no podrá volver a marcarla. Informe a Recursos Humanos.
- **Marcó en el día equivocado:** la aplicación usa la fecha del computador; si el reloj estaba mal, avise a soporte y a Recursos Humanos.
- **Otra persona usó su sesión:** cierre la sesión y cambie su clave con ayuda de Recursos Humanos.

Las correcciones de asistencia no se hacen desde el portal del trabajador. Recursos Humanos evalúa cada caso por los canales internos.

## Si olvidó su clave

La aplicación no tiene recuperación automática de clave. Pida a Recursos Humanos o al administrador que le asignen una nueva. Después de eso, podrá entrar con esa clave nueva.

## Si su usuario aparece desactivado

Cuando una cuenta se desactiva, la persona ya no puede iniciar sesión, pero su historial de asistencia se conserva. Si cree que fue un error, comuníquese con Recursos Humanos.

## Cómo cerrar la aplicación

Use el botón **Cerrar sesión** para volver a la pantalla de inicio. Si está en un quiosco compartido, ciérrela siempre al terminar.

## Privacidad y datos

La aplicación guarda su nombre, RUN, correo, teléfono, cargo, área, turno y sus marcas de entrada y salida. Esos datos se usan para la gestión de asistencia de la empresa.

Las cuentas y los datos que vienen en la base de demostración son ficticios. Nunca use las claves de demostración en una instalación real.

## Preguntas frecuentes

**¿Puedo marcar desde mi casa?**
No. La aplicación está pensada para un computador de la oficina o un quiosco de la empresa.

**¿Puedo marcar sábado o domingo?**
No. El sistema solo permite marcar de lunes a viernes.

**¿Qué pasa si no marco la salida?**
El día queda con la salida pendiente. Avise a Recursos Humanos para que se revise.

**¿Puedo ver mis marcas anteriores?**
El portal del trabajador no muestra el historial. Si necesita un detalle, consúltelo con Recursos Humanos.

**¿Puedo cambiar mi clave desde la aplicación?**
No. La clave la asigna o restablece el administrador.

**¿La aplicación calcula cuánto debo cobrar?**
No. Solo registra asistencia. La remuneración se gestiona fuera de este sistema.
