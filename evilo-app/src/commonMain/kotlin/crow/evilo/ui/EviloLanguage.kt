package crow.evilo.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import crow.evilo.feature.reader.ChineseScript
import crow.evilo.feature.reader.display
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

internal val LocalChineseScript = staticCompositionLocalOf { ChineseScript.ORIGINAL }

/** Format using the system locale first. IDs, editable values and provider requests stay original. */
@Composable
internal fun displayText(value: String): String {
    val script = LocalChineseScript.current
    if (script == ChineseScript.ORIGINAL) return value
    return remember(value, script) { script.display(value) }
}

@Composable
internal fun eviloStringResource(resource: StringResource): String = displayText(stringResource(resource))

@Composable
internal fun eviloStringResource(resource: StringResource, vararg formatArgs: Any): String =
    displayText(stringResource(resource, *formatArgs))
