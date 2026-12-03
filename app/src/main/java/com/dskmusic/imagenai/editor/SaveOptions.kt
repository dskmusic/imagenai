package com.dskmusic.imagenai.editor

/** Opciones de guardado: nombre (sin extensión), formato (0 PNG, 1 JPEG, 2 WebP), calidad y ampliación (1, 2 o 4). */
data class SaveOptions(val name: String, val format: Int, val quality: Int, val scale: Int)
