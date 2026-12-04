package com.dskmusic.imagenai.ui

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.dskmusic.imagenai.ImagenAIApp
import com.dskmusic.imagenai.editor.BgCompose
import com.dskmusic.imagenai.editor.EditorViewModel
import com.dskmusic.imagenai.editor.Mode
import com.dskmusic.imagenai.editor.Tool
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min

/**
 * Zoom y desplazamiento de la vista. El estado se lee dentro de graphicsLayer { }, así que mover los dedos
 * no recompone nada: solo cambia la matriz de la capa.
 */
class ViewTransform {
    var scale by mutableFloatStateOf(1f)
    var tx by mutableFloatStateOf(0f)
    var ty by mutableFloatStateOf(0f)
    var touching by mutableStateOf(false)   // un dedo dibuja (se muestra la lupa)
    var vw = 0f; var vh = 0f           // tamaño de la vista
    var iw = 0; var ih = 0             // tamaño de la imagen
    private var anim: Job? = null
    private var fling: Job? = null

    val fit: Float get() = if (iw == 0 || ih == 0 || vw == 0f || vh == 0f) 1f else min(vw / iw, vh / ih)
    val maxScale: Float get() = max(24f, 12f / fit).coerceAtMost(192f)

    private fun limit(s: Float, t: Float, view: Float, dim: Float): Float {
        val e = max(0f, (dim * fit * s - view) / 2f)
        return t.coerceIn(-e, e)
    }

    fun reset() { stop(); scale = 1f; tx = 0f; ty = 0f }
    fun stop() { anim?.cancel(); fling?.cancel() }

    /** Traslación que mantiene bajo [c] el mismo punto de la imagen al pasar a [ns]. */
    private fun keepUnder(c: Offset, ns: Float): Offset {
        val cx = vw / 2; val cy = vh / 2
        return Offset(c.x - cx - ns * (c.x - cx - tx) / scale, c.y - cy - ns * (c.y - cy - ty) / scale)
    }

    fun gesture(c: Offset, zoom: Float, pan: Offset) {
        val ns = (scale * zoom).coerceIn(0.6f, maxScale)
        val t = keepUnder(c, ns)
        scale = ns
        tx = limit(ns, t.x + pan.x, vw, iw.toFloat()); ty = limit(ns, t.y + pan.y, vh, ih.toFloat())
    }

    fun panBy(dx: Float, dy: Float) { tx = limit(scale, tx + dx, vw, iw.toFloat()); ty = limit(scale, ty + dy, vh, ih.toFloat()) }

    /** Punto de pantalla → píxel de la imagen. */
    fun toImage(p: Offset): Offset {
        val cx = vw / 2; val cy = vh / 2
        val qx = cx + (p.x - cx - tx) / scale; val qy = cy + (p.y - cy - ty) / scale
        return Offset((qx - (vw - iw * fit) / 2f) / fit, (qy - (vh - ih * fit) / 2f) / fit)
    }

    fun animateTo(scope: kotlinx.coroutines.CoroutineScope, s1: Float, focal: Offset?) {
        stop()
        val s0 = scale; val x0 = tx; val y0 = ty
        val target = s1.coerceIn(1f, maxScale)
        val t1 = if (focal != null) keepUnder(focal, target) else Offset.Zero
        val tx1 = limit(target, t1.x, vw, iw.toFloat()); val ty1 = limit(target, t1.y, vh, ih.toFloat())
        anim = scope.launch {
            Animatable(0f).animateTo(1f, tween(240)) {
                scale = s0 + (target - s0) * value; tx = x0 + (tx1 - x0) * value; ty = y0 + (ty1 - y0) * value
            }
        }
    }

    fun fitScreen(scope: kotlinx.coroutines.CoroutineScope) = animateTo(scope, 1f, null)
    fun actualPixels(scope: kotlinx.coroutines.CoroutineScope) = animateTo(scope, 1f / fit, Offset(vw / 2, vh / 2))

    fun fling(scope: kotlinx.coroutines.CoroutineScope, vx0: Float, vy0: Float) {
        fling?.cancel()
        fling = scope.launch {
            var vx = vx0; var vy = vy0
            var last = androidx.compose.runtime.withFrameNanos { it }
            while (abs(vx) > 40f || abs(vy) > 40f) {
                val now = androidx.compose.runtime.withFrameNanos { it }
                val dt = ((now - last) / 1e9f).coerceAtMost(0.05f); last = now
                panBy(vx * dt, vy * dt)
                val k = exp(-3.5f * dt); vx *= k; vy *= k
            }
        }
    }
}

private fun checkerPaint(): Paint {
    val t = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888)
    val c = android.graphics.Canvas(t)
    c.drawColor(0xFFCFCFD6.toInt())
    val p = Paint().apply { color = 0xFFEFEFF4.toInt() }
    c.drawRect(0f, 0f, 16f, 16f, p); c.drawRect(16f, 16f, 32f, 32f, p)
    return Paint().apply { shader = BitmapShader(t, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT) }
}

@Composable
fun EditorCanvas(vm: EditorViewModel, vt: ViewTransform, modifier: Modifier = Modifier) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val checker = remember { checkerPaint() }
    val tint = remember { Paint().apply { color = 0x99FF1744.toInt() } }
    val imgPaint = remember { Paint() }
    val bmp = vm.work
    vt.iw = vm.viewW; vt.ih = vm.viewH
    var cursor by remember { mutableStateOf<Offset?>(null) }
    var cursorR by remember { mutableStateOf(0f) }
    var loupeRight by remember { mutableStateOf(false) }   // la lupa salta a la esquina contraria si el dedo se acerca
    androidx.compose.runtime.LaunchedEffect(bmp) { vt.reset() }

    fun brushPx(): Float {                                   // diámetro del pincel en píxeles de la imagen
        val dp = vm.brush * density.density
        return if (ImagenAIApp.prefs.brushFollowsZoom) dp / vt.fit else dp / (vt.fit * vt.scale)
    }

    val extTint = remember { Paint().apply { color = 0x6600B0FF } }

    /** [dst] es el rectángulo de TODO el lienzo (en Ampliar, la imagen más el área nueva). */
    fun scene(nc: android.graphics.Canvas, dst: RectF, w: Bitmap, smooth: Boolean) {
        imgPaint.isFilterBitmap = smooth
        val f = dst.width() / vm.viewW.coerceAtLeast(1)
        val ox = if (vm.mode == Mode.EXTEND) vm.ext.left else 0
        val oy = if (vm.mode == Mode.EXTEND) vm.ext.top else 0
        nc.drawRect(dst, checker)
        if (vm.mode == Mode.EXTEND && !vm.comparing) nc.drawRect(dst, extTint)
        val orig = vm.original
        val matte = vm.matte
        if (vm.comparing && orig != null) {
            val l = dst.left + (ox + vm.origX) * f; val t = dst.top + (oy + vm.origY) * f
            nc.drawBitmap(orig, null, RectF(l, t, l + orig.width * vm.origScale * f, t + orig.height * vm.origScale * f), imgPaint)
        } else if (vm.mode == Mode.BG && matte != null) {
            // Quitar fondo: vista previa del recorte sobre el fondo elegido (transparente = ajedrez).
            val blur = if (vm.bg.kind == 3) vm.blurPreview(vm.bg.blur) else null
            BgCompose.draw(nc, w, matte, dst, vm.bg, blur, smooth)
        } else {
            val l = dst.left + ox * f; val t = dst.top + oy * f
            nc.drawBitmap(w, null, RectF(l, t, l + w.width * f, t + w.height * f), imgPaint)
        }
        if (vm.mode == Mode.FILL && !vm.comparing) {
            vm.mask?.let { nc.drawBitmap(it, null, dst, tint) }
            vm.revMask?.let { nc.drawBitmap(it, null, dst, tint) }
        }
    }

    Box(
        modifier.onSizeChanged { vt.vw = it.width.toFloat(); vt.vh = it.height.toFloat() }
            .pointerInput(Unit) {
                var lastTapTime = 0L
                var lastTapPos = Offset.Zero
                val slop = viewConfiguration.touchSlop
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    vt.stop()
                    val tool = vm.tool
                    var multi = false; var started = false; var moved = false
                    var maxDist = 0f
                    val tracker = VelocityTracker()
                    tracker.addPosition(down.uptimeMillis, down.position)
                    while (true) {
                        val ev = awaitPointerEvent()
                        val pressed = ev.changes.count { it.pressed }
                        if (pressed == 0) { ev.changes.forEach { it.consume() }; break }
                        if (pressed >= 2) {
                            if (!multi) { multi = true; if (started) { vm.strokeCancel(); started = false }; cursor = null; vt.touching = false }
                            vt.gesture(ev.calculateCentroid(), ev.calculateZoom(), ev.calculatePan())
                            ev.changes.forEach { it.consume() }
                        } else if (!multi) {
                            val ch = ev.changes.firstOrNull { it.pressed } ?: continue
                            val pos = ch.position
                            maxDist = max(maxDist, (pos - down.position).getDistance())
                            tracker.addPosition(ch.uptimeMillis, pos)
                            if (tool.draws) {
                                cursor = pos; cursorR = brushPx() * vt.fit * vt.scale / 2f; vt.touching = true
                                val ls = 120.dp.toPx(); val lm = 8.dp.toPx(); val pad = 24.dp.toPx()
                                val lx = if (loupeRight) vt.vw - lm - ls else lm
                                if (pos.x in (lx - pad)..(lx + ls + pad) && pos.y < lm + ls + pad) loupeRight = !loupeRight
                                if (!started && maxDist > slop) { started = true; vm.strokeStart(vt.toImage(down.position), brushPx()); vm.strokeMove(vt.toImage(pos), brushPx()) }
                                else if (started) vm.strokeMove(vt.toImage(pos), brushPx())
                            } else if (maxDist > slop || moved) {
                                moved = true
                                val d = pos - ch.previousPosition
                                vt.panBy(d.x, d.y)
                            }
                            ch.consume()
                        } else ev.changes.forEach { it.consume() }
                    }
                    cursor = null; vt.touching = false
                    if (multi) { if (vt.scale < 1f) vt.animateTo(scope, 1f, null); return@awaitEachGesture }
                    if (tool.draws) {
                        if (started) vm.strokeEnd()
                        else if (maxDist <= slop && vm.work != null) vm.dot(vt.toImage(down.position), brushPx())
                    } else if (!moved) {
                        val now = down.uptimeMillis
                        if (tool.taps) vm.onTap(vt.toImage(down.position))
                        else if (now - lastTapTime < 300 && (down.position - lastTapPos).getDistance() < 80f) {
                            lastTapTime = 0L
                            if (vt.scale > 1.05f) vt.animateTo(scope, 1f, null) else vt.animateTo(scope, 2.5f, down.position)
                        } else { lastTapTime = now; lastTapPos = down.position }
                    } else {
                        val v = tracker.calculateVelocity()
                        vt.fling(scope, v.x, v.y)
                    }
                }
            },
    ) {
        Canvas(
            Modifier.fillMaxSize().graphicsLayer { scaleX = vt.scale; scaleY = vt.scale; translationX = vt.tx; translationY = vt.ty },
        ) {
            val rev = vm.rev; val mrev = vm.maskRev; val trev = vm.matteRev; val hv = vm.history.version; val ev = vm.ext
            val w = vm.work ?: return@Canvas
            val vwi = vm.viewW; val vhi = vm.viewH
            val fit = min(size.width / vwi, size.height / vhi)
            val fw = vwi * fit; val fh = vhi * fit
            val l = (size.width - fw) / 2f; val t = (size.height - fh) / 2f
            val dst = RectF(l, t, l + fw, t + fh)
            val sc = vt.scale
            drawIntoCanvas { c -> scene(c.nativeCanvas, dst, w, sc * fit < 3f) }
            fun px(p: Offset) = Offset(l + p.x * fit, t + p.y * fit)
            val lw = 2.dp.toPx() / sc
            if (vm.mode == Mode.FILL) {
                if (vm.lasso.size > 1) {
                    val path = androidx.compose.ui.graphics.Path().apply { moveTo(px(vm.lasso[0]).x, px(vm.lasso[0]).y); for (i in 1 until vm.lasso.size) lineTo(px(vm.lasso[i]).x, px(vm.lasso[i]).y); close() }
                    drawPath(path, Color(0x55FF1744)); drawPath(path, Color.White, style = Stroke(lw))
                }
                val a = vm.rectA; val b = vm.rectB
                if (a != null && b != null) {
                    val pa = px(a); val pb = px(b)
                    drawRect(Color(0x55FF1744), Offset(min(pa.x, pb.x), min(pa.y, pb.y)), Size(abs(pa.x - pb.x), abs(pa.y - pb.y)))
                    drawRect(Color.White, Offset(min(pa.x, pb.x), min(pa.y, pb.y)), Size(abs(pa.x - pb.x), abs(pa.y - pb.y)), style = Stroke(lw))
                }
                for (p in vm.samPoints) {
                    val c = px(Offset(p.x, p.y))
                    drawCircle(Color.White, 9.dp.toPx() / sc, c)
                    drawCircle(if (p.positive) Color(0xFF00E676) else Color(0xFFFF1744), 6.dp.toPx() / sc, c)
                }
                // Recuadros de texto / objetos detectados (rojo = elegido para borrar).
                for (bx in vm.boxes) {
                    val r = bx.rect
                    val tl = px(Offset(r.left, r.top)); val sz = Size(r.width() * fit, r.height() * fit)
                    drawRect(if (bx.selected) Color(0x55FF1744) else Color(0x2200B0FF), tl, sz)
                    drawRect(if (bx.selected) Color(0xFFFF1744) else Color(0xFF00B0FF), tl, sz, style = Stroke(lw))
                }
            }
        }
        // Cursor del pincel con su tamaño real a la escala actual y lupa de detalle (no se transforman con la capa).
        Canvas(Modifier.fillMaxSize()) {
            // Vista previa del pincel en el centro mientras se mueve el slider de tamaño/dureza.
            if (vm.brushPreview) {
                val ctr = Offset(size.width / 2, size.height / 2); val r = brushPx() * vt.fit * vt.scale / 2f
                val col = Color(0x99FF1744); val h = vm.hardness
                if (h >= 0.97f) drawCircle(col, r, ctr)
                else drawCircle(androidx.compose.ui.graphics.Brush.radialGradient(0f to col, h to col, 1f to Color.Transparent, center = ctr, radius = r), r, ctr)
                drawCircle(Color.White, r, ctr, style = Stroke(1.5.dp.toPx()))
            }
            val c = cursor ?: return@Canvas
            if (!vm.tool.draws) return@Canvas
            val rev = vm.rev; val mrev = vm.maskRev; val trev = vm.matteRev   // redibuja la lupa al pintar
            val brushLike = vm.tool != Tool.LASSO && vm.tool != Tool.RECT
            if (brushLike) {
                drawCircle(Color.Black, cursorR + 1.dp.toPx(), c, style = Stroke(1.dp.toPx()))
                drawCircle(Color.White, cursorR, c, style = Stroke(1.5.dp.toPx()))
            }
            val w = vm.work ?: return@Canvas
            val ls = 120.dp.toPx(); val lm = 8.dp.toPx(); val r = 14.dp.toPx()
            val bl = if (loupeRight) size.width - lm - ls else lm
            val cx = bl + ls / 2; val cy = lm + ls / 2
            val fit = min(size.width / vm.viewW, size.height / vm.viewH)
            val ip = vt.toImage(c)
            val mag = 2.5f
            val s = fit * vt.scale * mag                       // píxeles de lupa por píxel de imagen
            val dst = RectF(cx - ip.x * s, cy - ip.y * s, cx - ip.x * s + vm.viewW * s, cy - ip.y * s + vm.viewH * s)
            val box = androidx.compose.ui.graphics.Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(bl, lm, bl + ls, lm + ls, androidx.compose.ui.geometry.CornerRadius(r))) }
            clipPath(box) {
                drawRect(Color.Black, Offset(bl, lm), Size(ls, ls))
                drawIntoCanvas { cv -> scene(cv.nativeCanvas, dst, w, s < 3f) }
                if (brushLike) {
                    drawCircle(Color.Black, cursorR * mag + 1.dp.toPx(), Offset(cx, cy), style = Stroke(1.dp.toPx()))
                    drawCircle(Color.White, cursorR * mag, Offset(cx, cy), style = Stroke(1.5.dp.toPx()))
                } else drawCircle(Color.White, 3.dp.toPx(), Offset(cx, cy))
            }
            drawRoundRect(Color.White, Offset(bl, lm), Size(ls, ls), androidx.compose.ui.geometry.CornerRadius(r), style = Stroke(2.dp.toPx()))
        }
    }
}
