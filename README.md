<p align="center"><img src="docs/aurex-banner.png" alt="AUREX" width="720"></p>

# AUREX — asistente personal de inteligencia artificial (Android 1.3)

Kotlin · Jetpack Compose · SQLite. Habla por voz con manos libres, recuerda quién eres, busca en internet y se muestra como un orbe violeta/azul (también flotante sobre otras apps).

> Identificador interno del proyecto: `com.robotdil.fire` (se conserva para que las actualizaciones se instalen encima). **Robot D.I.L. / Fire** es un proyecto aparte; su código de protocolo (`hardware/`, `PROTOCOL.md`) sigue aquí sin usarse.

## Descargar
Pestaña **Releases** → el más reciente → `AUREX.apk`. Instálalo permitiendo apps de origen desconocido.

## Cómo se usa
| Dices | Pasa |
|---|---|
| «Aurex» | Despierta y pregunta qué necesitas; sigues hablando 45 s sin repetir el nombre |
| «Aurex espera» | Se calla en el acto y te escucha |
| «Aurex desactívate» / «duérmete» | Reposo: solo reacciona a su nombre |
| «Aurex cierra» / «abre» | Cierra la app y quita el orbe / la abre |
| «Aurex busca…» | Busca en internet y responde citando la fuente |
| «me llamo…», «vivo en…», «recuerda que…» | Lo guarda en su memoria |

Sin modelo conectado solo sabe hora, fecha, cuentas y memoria. Para conversar de todo: **Ajustes → Cerebro** (Gemini o Groq, claves gratuitas).

## Estado
Probado por el usuario en su teléfono: reconocimiento de «Aurex», voz natural, cerebro por API.
Implementado pero **no probado**: búsqueda en internet, orbe flotante, «espera/abre/cierra».
No existe todavía: backend/memoria compartida, escritorio, visión, modelo local, calendario/correo.

## Compilar
GitHub Actions (`.github/workflows/build-apk.yml`) compila y publica el APK en Releases. Local: `bash scripts/download-model.sh && ./gradlew assembleDebug` (JDK 17, Android SDK 36).

## Seguridad
Las claves API se guardan en el teléfono sin cifrar. No las subas a GitHub. La firma es de depuración (pública, solo pruebas).
