# Protocolo FIRE ⇄ ESP32 — versión 1

Texto ASCII, **una línea por mensaje**, terminada en `\n`:

```
NOMBRE[;clave=valor]*\n
```

Transporte previsto: BLE (característica de escritura/notificación tipo UART) o Wi-Fi (TCP/WebSocket).
El transporte aún no está implementado en Android (`hardware/FireLink.kt`, hoy `NoLink`).

## Android -> ESP32 (comandos de estado)
| Mensaje | Significado |
|---|---|
| `FIRE_HAPPY` | Expresión feliz |
| `FIRE_SAD` | Expresión triste |
| `FIRE_SURPRISED` | Expresión sorprendida |
| `FIRE_CURIOUS` | Expresión curiosa (también se usa mientras "piensa") |
| `FIRE_ANGRY` | Expresión enojada |
| `FIRE_SLEEP` | Dormir |
| `FIRE_WAKE` | Despertar (se envía antes del comando de estado que sigue) |
| `FIRE_LISTENING` | Escuchando |
| `FIRE_SPEAKING` | Hablando (animar la boca) |

Parámetros opcionales futuros: `FIRE_HAPPY;intensity=80`. El receptor **debe ignorar claves que no conozca**.

## ESP32 -> Android (eventos)
La GC9A01 no es táctil: los toques vienen de los sensores TTP223.

| Mensaje | Significado |
|---|---|
| `EVT_TOUCH;zone=HEAD;kind=TAP` | Toque corto en el sensor de la cabeza |
| `EVT_TOUCH;zone=HEAD;kind=LONG` | Toque sostenido (caricia) |
| `EVT_TOUCH;zone=BODY;kind=TAP` | Toque en el cuerpo (`LEFT` y `RIGHT` se tratan como `BODY`) |

En Android, `FireViewModel.onRobotLine(line)` ya interpreta estos eventos como toques equivalentes.

## Cabecera C de ejemplo (firmware)
```c
// fire_protocol.h — mismo vocabulario que la app Android
#define FIRE_PROTOCOL_VERSION 1

typedef enum {
  FIRE_STATE_HAPPY, FIRE_STATE_SAD, FIRE_STATE_SURPRISED, FIRE_STATE_CURIOUS,
  FIRE_STATE_ANGRY, FIRE_STATE_SLEEP, FIRE_STATE_WAKE, FIRE_STATE_LISTENING,
  FIRE_STATE_SPEAKING, FIRE_STATE_UNKNOWN
} fire_state_t;

static const struct { const char *name; fire_state_t state; } FIRE_CMDS[] = {
  {"FIRE_HAPPY", FIRE_STATE_HAPPY}, {"FIRE_SAD", FIRE_STATE_SAD},
  {"FIRE_SURPRISED", FIRE_STATE_SURPRISED}, {"FIRE_CURIOUS", FIRE_STATE_CURIOUS},
  {"FIRE_ANGRY", FIRE_STATE_ANGRY}, {"FIRE_SLEEP", FIRE_STATE_SLEEP},
  {"FIRE_WAKE", FIRE_STATE_WAKE}, {"FIRE_LISTENING", FIRE_STATE_LISTENING},
  {"FIRE_SPEAKING", FIRE_STATE_SPEAKING},
};

// Parsea el nombre antes del primer ';'. Devuelve FIRE_STATE_UNKNOWN si no lo conoce.
fire_state_t fire_parse(const char *line);

// Para enviar un toque: snprintf(buf, n, "EVT_TOUCH;zone=%s;kind=%s\n", "HEAD", "TAP");
```
