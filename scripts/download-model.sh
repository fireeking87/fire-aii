#!/bin/bash
# Descarga el modelo de voz en español sin internet (Vosk, ~40 MB) y lo deja en assets/ para el oído manos libres.
# Ejecutar UNA vez desde la carpeta del proyecto antes de compilar con Android Studio:  bash scripts/download-model.sh
set -e
DEST="app/src/main/assets/model-es"
if [ -d "$DEST" ]; then echo "El modelo ya está en $DEST"; exit 0; fi
mkdir -p app/src/main/assets
curl -L -o /tmp/vosk-es.zip https://alphacephei.com/vosk/models/vosk-model-small-es-0.42.zip
unzip -q /tmp/vosk-es.zip -d /tmp/vosk-es
mv /tmp/vosk-es/vosk-model-small-es-0.42 "$DEST"
uuidgen > "$DEST/uuid" 2>/dev/null || echo "fire-model-es-0.42" > "$DEST/uuid"
rm -rf /tmp/vosk-es.zip /tmp/vosk-es
echo "Modelo listo en $DEST"
