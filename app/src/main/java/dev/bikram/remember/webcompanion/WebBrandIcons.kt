package dev.bikram.remember.webcompanion

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathNode
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.vector.VectorGroup
import androidx.compose.ui.graphics.vector.VectorPath
import androidx.compose.ui.res.vectorResource
import androidx.core.content.ContextCompat
import dev.bikram.remember.ui.edit.ICON_DRAWABLE_PREFIX
import dev.bikram.remember.ui.edit.iconDrawableRes
import java.io.ByteArrayOutputStream
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt

/**
 * The phone's bundled brand images (Google, Netflix, ...) as PNGs for the browser, so a note with one of them looks the same there.
 *
 * The phone draws these as plain shapes in its theme colour, so only the shape matters: the PNG's transparency is its mask,
 * and the page paints it in its own colour. Only the images in the picker's catalog can be asked for, and each is drawn once.
 *
 * Vector images are drawn from Compose's own reading of them, the one the phone's picker draws with, and not by the system's
 * `VectorDrawable`: that one cannot read an arc written as `a5 5 0 000 5` (its flags run into the next number), and 23 of
 * the images write arcs like that, so they came out empty.
 */
internal class WebBrandIcons(
    context: Context,
) {
    private val context = context.applicationContext
    private val rendered = ConcurrentHashMap<String, ByteArray>()

    /** The image for `brand-icons/<name>.png`'s [name] (like `ic_brand_android`), or null when the catalog has no such image. */
    fun png(name: String): ByteArray? {
        val resId = iconDrawableRes("$ICON_DRAWABLE_PREFIX$name") ?: return null
        rendered[name]?.let { return it }
        val bitmap = renderVector(resId) ?: renderRaster(resId) ?: return null
        return try {
            ByteArrayOutputStream()
                .also { out -> bitmap.compress(Bitmap.CompressFormat.PNG, PNG_QUALITY, out) }
                .toByteArray()
                .also { bytes -> rendered[name] = bytes }
        } finally {
            bitmap.recycle()
        }
    }

    private fun renderVector(resId: Int): Bitmap? {
        // A picture (not a vector) has no vector to read: that is the other way below.
        val vector = runCatching { ImageVector.vectorResource(res = context.resources, resId = resId) }.getOrNull() ?: return null
        val bitmap = Bitmap.createBitmap(SIZE_PX, SIZE_PX, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.scale(SIZE_PX / vector.viewportWidth, SIZE_PX / vector.viewportHeight)
        drawGroup(canvas, vector.root)
        return bitmap
    }

    private fun drawGroup(
        canvas: Canvas,
        group: VectorGroup,
    ) {
        canvas.save()
        // The system's order for a group: move the pivot, turn, scale, move the pivot back.
        canvas.translate(group.translationX + group.pivotX, group.translationY + group.pivotY)
        canvas.rotate(group.rotation)
        canvas.scale(group.scaleX, group.scaleY)
        canvas.translate(-group.pivotX, -group.pivotY)
        if (group.clipPathData.isNotEmpty()) canvas.clipPath(group.clipPathData.toAndroidPath(PathFillType.NonZero))
        group.forEach { node ->
            when (node) {
                is VectorGroup -> drawGroup(canvas, node)
                is VectorPath -> drawPath(canvas, node)
            }
        }
        canvas.restore()
    }

    // Only the shape matters (see above), so every visible fill or stroke is drawn in black with its own opacity.
    private fun drawPath(
        canvas: Canvas,
        node: VectorPath,
    ) {
        val path = node.pathData.toAndroidPath(node.pathFillType)
        if (node.fill.isVisible()) {
            canvas.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply { alpha = (node.fillAlpha * OPAQUE).roundToInt() })
        }
        if (node.stroke.isVisible() && node.strokeLineWidth > 0f) {
            val stroke =
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = node.strokeLineWidth
                    strokeMiter = node.strokeLineMiter
                    alpha = (node.strokeAlpha * OPAQUE).roundToInt()
                    strokeCap =
                        when (node.strokeLineCap) {
                            StrokeCap.Round -> Paint.Cap.ROUND
                            StrokeCap.Square -> Paint.Cap.SQUARE
                            else -> Paint.Cap.BUTT
                        }
                    strokeJoin =
                        when (node.strokeLineJoin) {
                            StrokeJoin.Round -> Paint.Join.ROUND
                            StrokeJoin.Bevel -> Paint.Join.BEVEL
                            else -> Paint.Join.MITER
                        }
                }
            canvas.drawPath(path, stroke)
        }
    }

    // The few pictures (not vectors): the system draws these as they are.
    private fun renderRaster(resId: Int): Bitmap? {
        val drawable = ContextCompat.getDrawable(context, resId)?.mutate() ?: return null
        val bitmap = Bitmap.createBitmap(SIZE_PX, SIZE_PX, Bitmap.Config.ARGB_8888)
        drawable.setBounds(0, 0, SIZE_PX, SIZE_PX)
        drawable.draw(Canvas(bitmap))
        return bitmap
    }

    companion object {
        /** Where the page asks for them; handled with the rest of the page's files. */
        const val PATH_PREFIX = "brand-icons/"
        const val PATH_SUFFIX = ".png"

        /** Big enough to stay sharp at twice the icon's largest size on the page (28 px). */
        private const val SIZE_PX = 96
        private const val PNG_QUALITY = 100
        private const val OPAQUE = 255f
    }
}

private fun List<PathNode>.toAndroidPath(fillType: PathFillType): android.graphics.Path =
    PathParser()
        .addPathNodes(this)
        .toPath()
        .also { path -> path.fillType = fillType }
        .asAndroidPath()

/** Whether painting it would show anything: a missing brush, or a fully transparent colour, paints nothing. */
private fun Brush?.isVisible(): Boolean = this != null && !(this is SolidColor && value.alpha == 0f)
