# ImagenAI by DSK

**Crea y edita imágenes con IA: todo se ejecuta en tu dispositivo Android.**

[English](README.md)

## Capturas
<p align="center">
  <img src="docs/screenshots/01.jpg" width="23%" />
  <img src="docs/screenshots/02.jpg" width="23%" />
  <img src="docs/screenshots/03.jpg" width="23%" />
  <img src="docs/screenshots/04.jpg" width="23%" />
</p>

## Funciones
- **Crear imagen** (texto → imagen) con SDXS-512-DreamShaper: un paso de difusión, 512×512, hasta 4 imágenes por tanda, **semilla** fija o aleatoria (mismo texto + semilla = misma imagen), historial local y “Editar” para seguir en el editor.
- **Rellenar** una zona pintada (pincel, goma, lazo, rectángulo o selección con un toque con MobileSAM): con texto la IA lo dibuja (inpainting generativo); sin texto se elimina el objeto con MI-GAN / LaMa.
- **Ampliar** el lienzo (outpainting) a 1:1, 4:3, 3:4, 16:9, 9:16, 3:2, 2:3 o con cuatro deslizadores laterales. Experimental en modo generativo; tus píxeles originales nunca se alteran.
- Lienzo de editor: zoom con pellizco, desplazamiento con inercia, vista píxel a píxel, deshacer/rehacer (también cambios de lienzo), mantener para comparar, horizontal y vertical.
- Guardar en `Pictures/ImagenAI` (PNG / JPEG / WebP) con ampliación opcional 2× / 4× (Real-ESRGAN). Los PNG llevan el texto, la semilla y el modelo y se marcan como generados con IA (opcional).
- **Cambiar caras** (nuevo): guarda caras con nombre a partir de 1–8 fotos (solo se guarda una identidad de 512 números y una miniatura, nunca las fotos) y ponlas en cualquier foto —la cara principal o todas— con un deslizador de restauración (GFPGAN) para un resultado nítido y natural. La detección se muestra como una animación de escáner y el resultado se abre en un visor con zoom. También puedes elegir una cara guardada en **Crear** para ponerla en las imágenes generadas. 100 % en el dispositivo.
- Exportar / importar todos los ajustes y las caras guardadas en un archivo JSON (Ajustes → Copia de seguridad).
- Los trabajos largos siguen en un servicio en primer plano con notificación de progreso y aviso al terminar. Español / inglés, tema claro / oscuro / OLED, color de acento.

## Privacidad y contenido de IA
Toda la inferencia ocurre **en el dispositivo**: imágenes, textos y caras no se suben (las caras guardadas son números más una miniatura en el almacenamiento privado de la app). La app solo usa internet para descargar modelos (bajo demanda, verificados con SHA-256, solo Wi-Fi por defecto). Sin anuncios, analíticas ni telemetría (se elimina el inicializador de telemetría de ONNX Runtime del manifiesto).
Las imágenes generadas se etiquetan como generadas con IA. Un filtro sencillo bloquea peticiones sexuales y la acción **Reportar** dentro de la app elimina la imagen y bloquea su texto en el dispositivo.

## Modelos de IA
Los modelos **no** están en el APK ni en este repositorio. El catálogo son datos (`app/src/main/assets/models.json`). El modelo de imágenes necesita unos 8 GB de RAM para ir con soltura. El modelo de texto a imagen es **SDXS-512 DreamShaper** (1 paso, 512×512) con el decodificador VAE completo de SD y una mejora de calidad del prompt, ambos activos por defecto y desactivables en Ajustes. Cada archivo se descarga de su fuente original y, si falla, de una copia en la [release `models-v1`](https://github.com/dskmusic/imagenai/releases/tag/models-v1) de este repositorio (con verificación SHA-256). Consulta [NOTICE](NOTICE) para licencias y restricciones de uso.

**Modelos de cambio de caras (~1 GB, se descargan de la release `models-v1`):** SCRFD (detector de caras), ArcFace (identidad), `inswapper_128` de InsightFace (intercambiador) y GFPGAN v1.4 (restauración, exportación ONNX de los pesos oficiales). Los modelos de InsightFace tienen licencia **solo para investigación no comercial**: esta función es para uso personal y no debe incluirse en una versión comercial ni de tienda. Úsala solo con caras de personas que lo han aceptado y nunca para suplantar ni engañar a nadie.

## Compilar
Abre la carpeta en Android Studio y pulsa ▶, o ejecuta `./gradlew assembleDebug`. `local.properties` lo genera el IDE (`sdk.dir`). Solo se compila `arm64-v8a`.

## Publicar
GitHub → Actions → **Build release** genera un APK y un AAB firmados (secretos `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`).

## Arquitectura
Kotlin + Jetpack Compose (Material 3), MVVM. `ui` pantallas · `editor` view models, historial y E/S de imagen · `ai` envoltorios de ONNX Runtime (difusión, tokenizador, inpainting, outpainting, cambio de caras y caras guardadas) · `models` descargas y almacenamiento · `settings` preferencias.

## Licencia
Apache 2.0 — ver [LICENSE](LICENSE) y [NOTICE](NOTICE). Hecho con ❤️ por [DSK](https://www.dskmusic.com/dsk_dev_redirect.php) · dskmusicapps@gmail.com
