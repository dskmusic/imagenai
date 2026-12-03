# ImagenAI by DSK

**Elimina partes de tus fotos con IA: todo se ejecuta en tu dispositivo Android.**

[English](README.md)

## Funciones
- Abre imágenes (selector, **Compartir → ImagenAI** o **Abrir con**). JPEG, PNG, WebP (HEIC si tu móvil lo decodifica). Respeta la orientación EXIF.
- Lienzo de editor de fotos: zoom con pellizco, desplazamiento con inercia, doble toque, vista píxel a píxel, deshacer/rehacer, comparar mantenido, vertical y horizontal.
- **Eliminar objetos** (inpainting) pintados con pincel, goma, lazo o rectángulo; expandir, contraer e invertir la selección.
- **Seleccionar con un toque** (MobileSAM): toca un objeto y afina con toques positivos y negativos.
- **Detectar texto y objetos** y eliminarlos de un toque.
- **Quitar el fondo**: recorte automático con alfa suave, pinceles de restaurar/borrar, borde desplazable y suavizable; después PNG transparente, color, degradado, fondo desenfocado o tu propia imagen.
- Guardar en `Imágenes/ImagenAI` (PNG / JPEG / WebP) o compartir. Español / inglés, temas claro / oscuro / OLED y color de acento a elegir.

## Capturas
<p align="center">
<img src=".github/images/es/01.jpg" width="180" />
<img src=".github/images/es/02.jpg" width="180" />
<img src=".github/images/es/04.jpg" width="180" />
<img src=".github/images/es/05.jpg" width="180" />
</p>

## Privacidad
Toda la inferencia ocurre **en el dispositivo**. Tus imágenes nunca se suben. La app solo usa internet para descargar los modelos de IA (bajo demanda, con verificación SHA-256 y solo con Wi-Fi por defecto). Sin anuncios, analítica ni telemetría (el inicializador de telemetría de ONNX Runtime se elimina del manifiesto).

## Modelos de IA
Los modelos **no** van en el APK ni en este repositorio. El catálogo son datos (`app/src/main/assets/models.json`): LaMa y MI-GAN (inpainting), U²-Netp e IS-Net (fondo), MobileSAM (selección por toque), detector PP-OCRv3 (texto) y YOLOX (objetos). Licencias en [NOTICE](NOTICE). Motor: ONNX Runtime para Android (XNNPACK con respaldo en CPU).

## Compilar
Abre la carpeta en Android Studio y pulsa ▶, o ejecuta `./gradlew assembleDebug`. `local.properties` lo genera el IDE (`sdk.dir`).
Las imágenes de trabajo se limitan a 4096 px en el lado largo.

## Release
GitHub → Actions → **Build release APK** → Run workflow. Compila un APK firmado (secretos `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`) y lo publica como `ImagenAI.apk`.

## Arquitectura
Kotlin + Jetpack Compose (Material 3), MVVM. `ui` pantallas · `editor` estado del lienzo, historial y E/S de imágenes · `ai` envoltorios de ONNX Runtime, pre/post-procesado y catálogo · `models` descargas y almacenamiento · `settings` preferencias.

## Licencia
Apache 2.0 — ver [LICENSE](LICENSE) y [NOTICE](NOTICE). Hecho con ❤️ por [DSK](https://www.dskmusic.com/dsk_dev_redirect.php) · dskmusicapps@gmail.com
