# Conectar servicios a AUREX

Las claves se pegan SOLO dentro de la app (Ajustes → Cuentas conectadas). Nunca en un chat ni en GitHub.

## Spotify
1. https://developer.spotify.com/dashboard → Create app.
2. Redirect URI (exacto): `http://127.0.0.1:8888/callback`
3. En la app, pega el **Client ID** y toca **Conectar Spotify**; acepta en el navegador.
4. Controlar la reproducción requiere cuenta **Premium**. Si tu app está en modo desarrollo, agrega tu correo en User Management.
5. Abre Spotify al menos una vez para que haya un dispositivo activo.

## Gmail (solo lectura)
1. https://console.cloud.google.com → proyecto nuevo → habilita **Gmail API**.
2. Pantalla de consentimiento OAuth: tipo Externo; agrégate como usuario de prueba.
3. Credenciales → ID de cliente OAuth → tipo **Aplicación de escritorio**. Copia Client ID y Client secret.
4. Pégalos en la app y toca **Conectar Gmail**.
5. En modo "Testing" Google caduca el permiso a los 7 días: toca Conectar de nuevo.

Comandos: «¿tengo correos nuevos?», «lee mi último correo», «pon [canción/artista]», «¿qué suena?».

## Agregar más servicios
Sigue el patrón de `services/` (una clase con `connect()` y funciones) y engánchala en `FireCore.localAction`.

## Micrófono fiel
Ajustes → Oído: pon una clave de Groq (gratis) para usar Whisper, y completa el Vocabulario (Duki, etc.). El sistema ya no corrige lo que dices.
