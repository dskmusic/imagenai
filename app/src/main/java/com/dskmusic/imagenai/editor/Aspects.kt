package com.dskmusic.imagenai.editor

/** Proporción de generación: tamaño en píxeles (múltiplo de 64, ~512² de área para no subir la memoria ni el tiempo). */
class Aspect(val label: String, val w: Int, val h: Int)

val ASPECTS = listOf(
    Aspect("1:1", 512, 512), Aspect("4:3", 576, 448), Aspect("3:4", 448, 576), Aspect("3:2", 640, 448),
    Aspect("2:3", 448, 640), Aspect("16:9", 704, 384), Aspect("9:16", 384, 704),
)
