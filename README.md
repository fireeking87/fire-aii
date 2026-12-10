# FIRE AI — FIRE ANDROID 1.0
**Proyecto principal: ROBOT D.I.L.** · Kotlin · Jetpack Compose · SQLite · sin servicios de pago

Fire es una mascota robótica que vive en el teléfono: se mueve con los sensores, reacciona al tacto,
cambia de expresión, te escucha y te habla. Esta es su primera versión (Android).

> **Estado honesto del proyecto:** el código está completo, pero **el APK no se pudo compilar en el entorno donde
> se escribió** (no tenía Android SDK ni acceso a red para instalarlo). Lo que sí se verificó compilando y ejecutando
> está en `FEATURES.md`. **La capa Android (dibujo, sensores, voz) nunca se ha ejecutado en un teléfono**, así que
> es probable que necesites corregir algún detalle en la primera compilación. Ver "Primera prueba" abajo.

## Cómo obtener el APK (elige una vía)

### Opción A — Android Studio (recomendada)
1. Instala Android Studio (versión reciente, Ladybug o superior).
2. `File > Open` y elige esta carpeta (`FireAI`). Deja que sincronice Gradle (descarga SDK 36 si lo pide).
3. Conecta tu teléfono con **Depuración USB** activada (Ajustes > Opciones de desarrollador) y pulsa **Run ▶**.
4. Para solo el APK: `Build > Build Bundle(s) / APK(s) > Build APK(s)`.
   Queda en `app/build/outputs/apk/debug/app-debug.apk`.

### Opción B — Línea de comandos
Con Android SDK instalado y `ANDROID_HOME` definido (JDK 17 o superior):
```
./gradlew assembleDebug
```
APK: `app/build/outputs/apk/debug/app-debug.apk`. Instalar: `adb install -r app/build/outputs/apk/debug/app-debug.apk`

### Opción C — Sin instalar nada (GitHub Actions)
1. Sube esta carpeta a un repositorio de GitHub (puede ser privado).
2. Pestaña **Actions > Build APK > Run workflow** (ya está en `.github/workflows/build-apk.yml`).
3. Al terminar, descarga el artefacto **fire-ai-debug-apk** y copia `app-debug.apk` al teléfono.
   Para instalarlo, permite "instalar apps desconocidas" para tu gestor de archivos.

## Primera prueba (qué mirar)
1. **Fire aparece completo y respira/parpadea.** Si la pantalla sale vacía, avísame con el error de Logcat.
2. **Toca** cabeza, ojos, boca y cuerpo; mantén presionada la cabeza (o los ojos/boca): cierra los ojos felices y salen chispas.
3. **Inclina** el teléfono a los lados (se inclina el cuerpo) y adelante/atrás (se mueve la cabeza). **Sacúdelo** dos veces rápido: sorpresa.
4. Pulsa el **micrófono**, concede el permiso y di "hola". Debe pasar: escuchando → pensando → hablando.
5. **Configuración > Voz > Probar voz**. Si no hay voz en español, instálala en Ajustes de Android > Texto a voz.
6. Di "recuerda que mi color favorito es el morado", luego "qué recuerdas", y mira la pantalla **Memoria**.

Requisitos de voz: el reconocimiento lo hace el servicio de tu teléfono (normalmente Google), que suele necesitar
internet o un paquete de voz sin conexión en español descargado.

## Arquitectura
```
app/src/main/java/com/robotdil/fire/
├── behavior/   Estados emocionales y personalidad (sin UI)
│   ├── Emotion.kt        Emotion, FireMode, TouchZone, AnimKind
│   ├── Expression.kt     Parámetros numéricos de cada expresión + interpolación (sistema de expresiones)
│   ├── FirePersonality.kt  FIRE PERSONALITY: frases, reacciones táctiles, prompt de sistema
│   └── FireUiState.kt
├── core/       FIRE CORE y módulos del cerebro (sin UI)
│   ├── FireCore.kt       FIRE CORE: comandos -> contexto -> cerebro activo
│   ├── Brain.kt          Interfaz BrainProvider (intercambiable) + DemoBrain (modo demo)
│   ├── OpenAiCompatibleBrain.kt  Cerebro por API estilo OpenAI (Ollama, llama.cpp, LM Studio...)
│   ├── FireMemory.kt     FIRE MEMORY: historial + datos autorizados
│   ├── FireKnowledge.kt  FIRE KNOWLEDGE: biblioteca (búsqueda por palabras clave)
│   ├── FireLearning.kt   FIRE LEARNING: alta controlada en la biblioteca
│   └── FireResearch.kt   FIRE RESEARCH: interfaz lista, SIN fuente conectada
├── data/       SQLite (FireDb), modelos y ajustes
├── sensors/    MotionController: acelerómetro, giroscopio, inclinación, sacudidas
├── voice/      VoiceController: SpeechRecognizer + TextToSpeech
├── hardware/   FireProtocol (protocolo ESP32) y FireLink (transporte; hoy NoLink)
├── ui/         Compose: FireCharacter (Canvas), MainScreen, Chat, Memoria, Configuración
└── FireViewModel.kt   Orquesta estado, táctil, sensores, voz y cerebro
```
La UI solo observa `FireViewModel.ui` y llama a sus funciones; toda la lógica vive fuera de `ui/`.

### Cómo conectar tu propia IA
Implementa `BrainProvider` (`core/Brain.kt`) y regístrala en `FireCore.activeBrain()`:
```kotlin
class MiModelo : BrainProvider {
    override val id = "mi-modelo"
    override val displayName = "Mi modelo"
    override val isDemo = false
    override suspend fun reply(req: BrainRequest): BrainReply { /* llama a tu modelo */ }
}
```
`BrainRequest` entrega el texto, historial, datos autorizados y fragmentos de la biblioteca (para RAG).
Para un modelo por red local ya existe `OpenAiCompatibleBrain` (Configuración > Cerebro).
Para RAG real, reemplaza `FireKnowledge.search()` por búsqueda vectorial manteniendo la firma.

## Comandos de conversación (funcionan también en modo demo)
`recuerda que ...` · `me llamo ...` · `qué recuerdas` · `olvida que ...` · `olvida todo` ·
`aprende que ...` (biblioteca) · `investiga ...` (responde que no hay fuente conectada).

## Documentos
- `FEATURES.md` — qué está implementado, verificado y pendiente.
- `PROTOCOL.md` — protocolo Android ⇄ ESP32 (con cabecera C de ejemplo).
