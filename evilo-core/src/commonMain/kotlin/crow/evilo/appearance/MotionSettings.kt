@file:OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)

package crow.evilo.appearance

import kotlinx.serialization.Serializable
import kotlinx.serialization.protobuf.ProtoNumber

@Serializable
enum class TextTransitionStyle { ROLL, FADE, ZOOM, NONE }
@Serializable
enum class IconTransitionStyle { POP, SLIDE, FADE, NONE }
@Serializable
enum class LayoutTransitionStyle { SMOOTH, SNAPPY, SPRING, LINEAR, NONE }
@Serializable
enum class PanelTransitionStyle { SLIDE_FADE, FADE, ZOOM, NONE }
@Serializable
enum class ThemeTransitionStyle { CIRCLE, WIPE, FADE, NONE }

/** Independent app-owned channels. A speed is an inverse duration multiplier, not a delay. */
@Serializable
data class MotionSettings(
    @ProtoNumber(1) val speedPercent: Int = 100,
    @ProtoNumber(2) val text: TextTransitionStyle = TextTransitionStyle.ROLL,
    @ProtoNumber(3) val icon: IconTransitionStyle = IconTransitionStyle.POP,
    @ProtoNumber(4) val layout: LayoutTransitionStyle = LayoutTransitionStyle.SMOOTH,
    @ProtoNumber(5) val panel: PanelTransitionStyle = PanelTransitionStyle.SLIDE_FADE,
    @ProtoNumber(6) val theme: ThemeTransitionStyle = ThemeTransitionStyle.CIRCLE,
) {
    fun validationError(): String? = if (speedPercent in 50..200) null else "Motion speed must be between 50% and 200%."
    fun isValid(): Boolean = validationError() == null
}

val AppearanceSettings.durationScale: Float
    get() = if (motionPace == MotionPace.CUSTOM) 100f / motion.speedPercent else motionPace.durationScale
