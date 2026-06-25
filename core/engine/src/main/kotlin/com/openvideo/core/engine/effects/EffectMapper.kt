package com.openvideo.core.engine.effects

import android.graphics.Color
import android.text.SpannableString
import android.text.style.AbsoluteSizeSpan
import android.text.style.ForegroundColorSpan
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Crop
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.Presentation
import androidx.media3.effect.RgbAdjustment
import androidx.media3.effect.RgbFilter
import androidx.media3.effect.TextOverlay
import androidx.media3.effect.TextureOverlay
import com.google.common.collect.ImmutableList
import com.openvideo.core.model.AspectCrop
import com.openvideo.core.model.AspectRatio
import com.openvideo.core.model.ColorFilter
import com.openvideo.core.model.Effect
import com.openvideo.core.model.FilterPreset
import com.openvideo.core.model.TextEffect
import com.openvideo.core.model.Zoom
import androidx.media3.common.Effect as Media3Effect

@OptIn(UnstableApi::class)
object EffectMapper {

    fun map(effects: List<Effect>): List<Media3Effect> = effects.mapNotNull { e ->
        when (e) {
            is AspectCrop -> mapAspectCrop(e)
            is Zoom -> mapZoom(e)
            is ColorFilter -> mapColorFilter(e)
            is TextEffect -> mapText(e)
            else -> null
        }
    }

    private fun mapAspectCrop(c: AspectCrop): Media3Effect? {
        val ratio = c.target.ratio ?: return null
        return Presentation.createForAspectRatio(ratio, Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP)
    }

    private fun mapZoom(z: Zoom): Media3Effect {
        val factor = (z.factorKeyframes.firstOrNull()?.value ?: 2f).coerceIn(1f, 5f)
        val half = 1f / factor
        val centerX = (z.focusPoint.x * 2f - 1f).coerceIn(-1f + half, 1f - half)
        val centerY = (1f - 2f * z.focusPoint.y).coerceIn(-1f + half, 1f - half)
        val left = centerX - half
        val right = centerX + half
        val bottom = centerY - half
        val top = centerY + half
        return Crop(left, right, bottom, top)
    }

    private fun mapColorFilter(f: ColorFilter): Media3Effect {
        val k = f.intensity.coerceIn(0f, 2f)
        return when (f.preset) {
            FilterPreset.WARM -> RgbAdjustment.Builder()
                .setRedScale(1f + 0.50f * k)
                .setGreenScale(1f + 0.10f * k)
                .setBlueScale(1f - 0.30f * k)
                .build()
            FilterPreset.COOL -> RgbAdjustment.Builder()
                .setRedScale(1f - 0.30f * k)
                .setGreenScale(1f + 0.10f * k)
                .setBlueScale(1f + 0.50f * k)
                .build()
            FilterPreset.VIVID -> RgbAdjustment.Builder()
                .setRedScale(1f + 0.30f * k)
                .setGreenScale(1f + 0.25f * k)
                .setBlueScale(1f + 0.30f * k)
                .build()
            FilterPreset.MONO -> RgbFilter.createGrayscaleFilter()
            FilterPreset.FADE -> RgbAdjustment.Builder()
                .setRedScale(1f - 0.30f * k)
                .setGreenScale(1f - 0.30f * k)
                .setBlueScale(1f - 0.30f * k)
                .build()
            FilterPreset.VINTAGE -> RgbAdjustment.Builder()
                .setRedScale(1f + 0.35f * k)
                .setGreenScale(1f + 0.05f * k)
                .setBlueScale(1f - 0.35f * k)
                .build()
            FilterPreset.NONE -> RgbAdjustment.Builder().build()
        }
    }

    private fun mapText(t: TextEffect): Media3Effect {
        val spannable = SpannableString(t.text).apply {
            setSpan(ForegroundColorSpan(Color.WHITE), 0, length, 0)
            setSpan(AbsoluteSizeSpan(t.sizeSp, true), 0, length, 0)
        }
        val overlay: TextureOverlay = TextOverlay.createStaticTextOverlay(spannable)
        return OverlayEffect(ImmutableList.of(overlay))
    }
}
