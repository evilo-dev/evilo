package crow.evilo.app

import androidx.compose.runtime.Composable
import kotlin.experimental.ExperimentalNativeApi
import kotlin.native.Platform

@OptIn(ExperimentalNativeApi::class)
@Composable
internal actual fun platformDebugDiagnostics(): Boolean = Platform.isDebugBinary
