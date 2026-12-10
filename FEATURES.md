# FIRE ANDROID 1.0 — Estado de funciones

Leyenda de verificación:
- ✅ **Verificado**: compilado y ejecutado en pruebas (JVM, con stubs de Android donde hizo falta).
- 🟡 **Escrito, sin ejecutar**: código completo, pero la capa Android nunca se compiló ni corrió en un teléfono.
- ⛔ **Pendiente**: no implementado.

## Identidad y animación
| Función | Estado |
|---|---|
| Diseño de Fire dibujado por código (cabeza redondeada negra con borde morado, pantalla negra, ojos ovalados con reflejos, boca sonriente, círculos laterales, alas/antenas, cuerpo negro con núcleo morado) | 🟡 |
| 6 expresiones (feliz, triste, sorprendido, curioso, enojado, dormido) como **parámetros animados**, no imágenes | 🟡 (la interpolación de parámetros ✅) |
| Transiciones suaves entre expresiones | 🟡 |
| Parpadeo natural, miradas laterales, respiración, aleteo de alas, animación al hablar, zzz al dormir | 🟡 |
| Icono de la app (vectorial) | 🟡 |

Nota: es un dibujo vectorial fiel a la descripción escrita. **No tuve acceso a tu imagen original de Fire**; si quieres
ajustar proporciones, están como constantes en `ui/FireCharacter.kt` (funciones `drawHead` y `drawBody`).

## Movimiento
| Función | Estado |
|---|---|
| Acelerómetro, giroscopio (si existe) | 🟡 |
| Inclinación izquierda/derecha -> cuerpo (máx. 10°); adelante/atrás -> cabeza | 🟡 |
| Movimiento suave -> ojos reaccionan; sacudida moderada -> sorpresa (enojo si se repite) | 🟡 |
| Zona muerta, límites, suavizado con resorte | 🟡 |
| Calibración y desactivar sensores (Configuración) | 🟡 |

## Táctil
| Función | Estado |
|---|---|
| Zonas cabeza / ojos / boca / cuerpo | 🟡 |
| Reacciones con variantes aleatorias | ✅ (lógica de `FirePersonality`) |
| Mantener presionado en la cabeza (también ojos/boca) -> ojos felices y chispas | 🟡 |
| Toques repetidos: 3 en 2,5 s -> sorpresa; 5 -> molestia | ✅ (lógica) / 🟡 (UI) |

## Voz
| Función | Estado |
|---|---|
| Permiso de micrófono, botón, reconocimiento en español (es-MX por defecto, configurable) | 🟡 |
| Texto a voz, selección de voz, velocidad y tono | 🟡 |
| Indicadores visuales de escuchar / pensar / hablar y cambio de expresión | 🟡 |
| Sin escucha permanente: el micro se cierra al pausar la app | 🟡 |
| Escucha por palabra de activación ("Oye Fire") | ⛔ (no se hizo a propósito: sin micrófono en segundo plano) |

## Cerebro (FIRE CORE)
| Función | Estado |
|---|---|
| Interfaz intercambiable `BrainProvider` | ✅ |
| **Modo demo** (reglas simples, claramente rotulado; NO es IA) | ✅ |
| Comandos: recuerda / me llamo / qué recuerdas / olvida / aprende | ✅ |
| FIRE MEMORY (SQLite: historial + datos autorizados) | ✅ lógica; 🟡 SQLite real en Android |
| FIRE KNOWLEDGE: búsqueda por palabras clave | ✅ (**no** es RAG con embeddings) |
| FIRE LEARNING: añade a la biblioteca solo lo que enseñas | ✅ (**no** entrena ningún modelo) |
| FIRE RESEARCH: interfaz lista; responde que no hay fuente conectada | ✅ (sin fuente real: ⛔) |
| Cerebro por API compatible con OpenAI | 🟡 **nunca probado contra un servidor real**; al fallar, Fire lo dice y usa el modo demo |
| Modelo local en el teléfono, RAG vectorial, modelo propio entrenado | ⛔ |
| Interacciones espontáneas (poco frecuentes, solo con la app abierta, desactivables) | 🟡 |

## Interfaz y ajustes
| Función | Estado |
|---|---|
| Pantalla principal, Conversaciones (con chat escrito), Memoria (recuerdos + biblioteca), Configuración | 🟡 |
| Se adapta a pantallas grandes (el personaje escala; las pantallas secundarias se limitan a 640 dp) | 🟡 |
| Estados: despierto, durmiendo, escuchando, pensando, hablando, feliz, sorprendido | 🟡 |
| Compatibilidad Android 16 (targetSdk 36, minSdk 26) | 🟡 |

## Robot físico (ESP32)
| Función | Estado |
|---|---|
| Protocolo de texto con los 9 estados `FIRE_*` y evento táctil `EVT_TOUCH` | ✅ (codificación y lectura) |
| Vista previa en Configuración de los mensajes que se enviarían | 🟡 |
| Transporte BLE / Wi-Fi | ⛔ (`NoLink` declara que no hay robot; no se simula conexión) |
| Firmware ESP32, GC9A01, TTP223 | ⛔ (fuera de alcance de esta versión) |

## Qué se verificó realmente
- Se compilaron con el compilador Kotlin 2.0.21 los módulos `behavior`, `core` y `hardware` (con stubs de `FireDb` y `org.json`) y se ejecutó un guion de conversación: nombre, recuerdos, olvido, biblioteca, rechazo de "investiga", modo demo, protocolo y reacciones. Todo respondió como se espera.
- **No** se compiló: `ui/`, `sensors/`, `voice/`, `data/FireDb.kt`, `data/FireSettings.kt`, `FireViewModel.kt`, `MainActivity.kt` (requieren Android SDK). Fueron revisados a mano, nada más.
- **No** se probó en ningún dispositivo ni emulador.
