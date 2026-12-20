// SPDX-License-Identifier: Apache-2.0
@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
)

package com.android.launcher3.settings.compose

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.Shader
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.view.WindowManager
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.graphics.ColorUtils
import com.android.launcher3.HotseatBackground
import com.android.launcher3.LauncherPrefs
import com.android.launcher3.R
import com.android.launcher3.util.OnColorHintListener
import com.android.launcher3.util.WallpaperColorHints
import java.util.function.Consumer
import kotlin.math.min
import kotlin.math.roundToInt

internal const val HOTSEAT_SCREEN = "hotseat_customization"

@Composable
internal fun HotseatToolbar(title: String, onBack: () -> Unit) {
    TopAppBar(
        title = {
            Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.titleLargeEmphasized)
        },
        navigationIcon = {
            FilledTonalIconButton(
                onClick = onBack,
                shapes = IconButtonDefaults.shapes(),
                modifier = Modifier.padding(start = 12.dp, end = 8.dp).size(48.dp),
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceBright,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                ),
            ) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack,
                    stringResource(androidx.appcompat.R.string.abc_action_bar_up_description))
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
    )
}

@Composable
internal fun SettingsListFrame(
    hotseat: Boolean,
    revision: Int,
    content: @Composable (Modifier) -> Unit,
) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        if (!hotseat) {
            content(Modifier.widthIn(max = 840.dp).fillMaxSize())
            return@Box
        }
        BoxWithConstraints(Modifier.widthIn(max = 840.dp).fillMaxSize().padding(horizontal = 20.dp)) {
            // Keep the clip on a stationary parent so overscroll and item motion stay below the card.
            val cardHeight = minOf(156.dp, maxHeight * .38f, maxWidth * .47f)
            Column(Modifier.fillMaxSize()) {
                AndroidView(
                    factory = { DockSample(it) },
                    update = { it.refresh(revision) },
                    modifier = Modifier.fillMaxWidth().height(cardHeight),
                )
                Spacer(Modifier.height(12.dp))
                Box(Modifier.weight(1f).fillMaxWidth()
                    .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))) {
                    content(Modifier.fillMaxSize())
                }
            }
        }
    }
}

// Match Singularity's PreviewBackdrop without depending on the Settings app.
private fun previewColors(tone: Int): IntArray {
    val stops = intArrayOf(0xff2c394e.toInt(), 0xff101929.toInt(), 0xff090d16.toInt())
    val hsv = FloatArray(3)
    Color.colorToHSV(tone, hsv)
    // Preserve the blue reference exactly. Shift other palettes at constant L*.
    if (hsv[0] !in 200f..235f || hsv[1] < .10f) {
        val lab = DoubleArray(3)
        ColorUtils.colorToLAB(tone, lab)
        val chroma = maxOf(18.0, Math.hypot(lab[1], lab[2]))
        val a = lab[1] / chroma
        val b = lab[2] / chroma
        for (i in stops.indices) {
            ColorUtils.colorToLAB(stops[i], lab)
            val depth = Math.hypot(lab[1], lab[2])
            stops[i] = ColorUtils.LABToColor(lab[0], a * depth, b * depth)
        }
    }
    stops[0] = ColorUtils.blendARGB(stops[0], tone, .20f)
    stops[1] = ColorUtils.blendARGB(stops[1], tone, .08f)
    stops[2] = ColorUtils.blendARGB(stops[2], tone, .03f)
    return stops
}

/** A local sample, never a second Launcher model or a capture of the user's wallpaper. */
private class DockSample(context: Context) : View(context), OnColorHintListener {
    private val density = resources.displayMetrics.density
    private val dock = HotseatBackground()
    private val bounds = Rect()
    private val mask = Path()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val handset = Path().apply {
        moveTo(10f, 7f)
        lineTo(18f, 14f)
        lineTo(13f, 19f)
        quadTo(19f, 29f, 29f, 35f)
        lineTo(34f, 30f)
        lineTo(41f, 38f)
        cubicTo(30f, 51f, -3f, 18f, 10f, 7f)
        close()
    }
    private val hints = WallpaperColorHints.get(context)
    private val windows = context.getSystemService(WindowManager::class.java)!!
    private val blurListener = Consumer<Boolean> { updateBlur(it) }
    private var blurred: RenderNode? = null
    private var blurRadius = 0
    private var revision = -1
    private var count = 4
    private var showDock = false
    private var shape = ""
    private var radius = 0f
    private var standardSpacing = true

    // Navigation Pulse's radial backdrop and Monet rim. Only the sample inside is customized.
    private val backdrop = GradientDrawable().apply {
        val tone = context.getColor(android.R.color.system_accent1_600)
        gradientType = GradientDrawable.RADIAL_GRADIENT
        setGradientCenter(.5f, .13f)
        colors = previewColors(tone)
        cornerRadius = 22f * density
        setStroke(maxOf(1, density.roundToInt()),
            ColorUtils.setAlphaComponent(context.getColor(android.R.color.system_accent1_200), 176))
    }

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        background = backdrop
        clipToOutline = true
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        hints.registerOnColorHintsChangedListener(this)
        windows.addCrossWindowBlurEnabledListener(blurListener)
        reload()
    }

    override fun onDetachedFromWindow() {
        hints.unregisterOnColorsChangedListener(this)
        windows.removeCrossWindowBlurEnabledListener(blurListener)
        blurred?.discardDisplayList()
        blurred = null
        super.onDetachedFromWindow()
    }

    override fun onColorHintsChanged(colorHints: Int) = reload()

    fun refresh(newRevision: Int) {
        if (revision == newRevision) return
        revision = newRevision
        reload()
    }

    private fun reload() {
        showDock = LauncherPrefs.SHOW_HOTSEAT_BG.get(context)
        shape = LauncherPrefs.HOTSEAT_SHAPE.get(context)
        val custom = LauncherPrefs.DOCK_ICON_COUNT.get(context)
        count = if (LauncherPrefs.DOCK_CUSTOM_ICON_COUNT.get(context) && custom in 2..7) custom else 4
        standardSpacing = LauncherPrefs.HOTSEAT_BOTTOM_SPACE_DEFAULT.get(context)
        dock.update(context)
        layoutSample()
        updateBlur(windows.isCrossWindowBlurEnabled)
        invalidate()
    }

    private fun updateBlur(systemBlur: Boolean) {
        val next = if (showDock && systemBlur && LauncherPrefs.HOTSEAT_BLUR.get(context))
            LauncherPrefs.BLUR_DEPTH.get(context).coerceIn(0, 160) else 0
        if (blurRadius != next) {
            blurRadius = next
            blurred?.discardDisplayList()
            blurred = null
            invalidate()
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        backdrop.gradientRadius = maxOf(1f, w * .58f)
        blurred?.discardDisplayList()
        blurred = null
        layoutSample()
    }

    private fun layoutSample() {
        val w = min(width * .91f, min(420f * density, height * 1.72f * count))
        val h = min(height * .76f, w / maxOf(4.15f, count * .90f))
        val center = height / 2f + if (standardSpacing) 0f else h * .08f
        bounds.set(((width - w) / 2).roundToInt(), (center - h / 2).roundToInt(),
            ((width + w) / 2).roundToInt(), (center + h / 2).roundToInt())
        radius = HotseatBackground.radius(context, bounds, shape)
        mask.rewind()
        mask.addRoundRect(bounds.left.toFloat(), bounds.top.toFloat(), bounds.right.toFloat(),
            bounds.bottom.toFloat(), radius, radius, Path.Direction.CW)
    }

    // Blur just the static sample backdrop. Never blur the icons, settings or window behind it.
    private fun drawBlur(canvas: Canvas) {
        if (blurRadius == 0 || !canvas.isHardwareAccelerated) return
        val node = blurred ?: RenderNode("Hotseat preview backdrop").also {
            it.setPosition(0, 0, width, height)
            val px = blurRadius.toFloat()
            it.setRenderEffect(RenderEffect.createBlurEffect(px, px, Shader.TileMode.CLAMP))
            blurred = it
        }
        if (!node.hasDisplayList()) {
            val recording = node.beginRecording()
            try {
                backdrop.draw(recording)
            } finally {
                node.endRecording()
            }
        }
        canvas.save()
        canvas.clipPath(mask)
        canvas.drawRenderNode(node)
        canvas.restore()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (bounds.isEmpty) return
        if (showDock) {
            drawBlur(canvas)
            dock.draw(canvas, bounds, radius, 1f, false)
        }
        val cell = bounds.width().toFloat() / count
        val size = min(cell * .69f, bounds.height() * .68f)
        for (i in 0 until count) {
            canvas.save()
            canvas.translate(bounds.left + cell * (i + .5f) - size / 2,
                bounds.exactCenterY() - size / 2)
            canvas.scale(size / 48, size / 48)
            drawIcon(canvas, i)
            canvas.restore()
        }
    }

    private fun drawIcon(c: Canvas, index: Int) {
        fun dot(x: Float, y: Float, r: Float, color: Int) {
            paint.color = color
            c.drawCircle(x, y, r, paint)
        }
        val white = 0xfff4f7ff.toInt()
        val ink = 0xff19345b.toInt()
        val blue = 0xff658cee.toInt()
        dot(24f, 24f, 24f, white)
        when (index) {
            0 -> {
                paint.color = blue
                c.drawPath(handset, paint)
            }
            1 -> {
                val green = 0xff38984c.toInt()
                dot(24f, 24f, 24f, green)
                dot(24f, 24f, 14f, white)
                dot(24f, 24f, 8.7f, green)
                paint.color = white
                c.drawArc(17f, 19f, 31f, 29f, 12f, 156f, false, paint)
            }
            2 -> {
                dot(29f, 16f, 14f, blue)
                dot(16f, 30f, 14f, ink)
                paint.color = white
                c.drawArc(8f, 23f, 24f, 35f, 0f, 180f, false, paint)
            }
            3 -> {
                dot(24f, 24f, 15f, ink)
                dot(24f, 24f, 8f, 0xff10233e.toInt())
                dot(19f, 19f, 2.3f, white)
                dot(37f, 8f, 2.8f, 0xffde5057.toInt())
            }
            4 -> {
                dot(24f, 24f, 18f, blue)
                dot(24f, 24f, 12f, white)
                dot(24f, 24f, 7f, ink)
            }
            5 -> {
                dot(24f, 24f, 24f, 0xffd86d52.toInt())
                dot(18f, 30f, 6f, white)
                c.drawRect(21f, 11f, 24f, 30f, paint)
                c.drawRect(24f, 11f, 33f, 17f, paint)
            }
            else -> {
                dot(24f, 24f, 16f, ink)
                paint.color = white
                c.drawRect(23f, 13f, 25f, 25f, paint)
                c.drawRect(23f, 23f, 32f, 25f, paint)
            }
        }
    }
}
