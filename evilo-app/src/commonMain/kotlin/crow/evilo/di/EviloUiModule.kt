package crow.evilo.di

import coil3.PlatformContext
import crow.evilo.app.EviloImages
import crow.evilo.app.AppFontLoader
import crow.evilo.font.BackupFontRestorer
import crow.evilo.font.FontFiles
import crow.evilo.font.FontSettingsStore
import kotlinx.coroutines.CoroutineScope
import org.koin.dsl.module

internal fun eviloUiModule(context: PlatformContext, fonts: FontFiles, appScope: CoroutineScope) = module {
    single { EviloImages(context, get()) }
    single<FontFiles> { fonts }
    single { AppFontLoader(context) }
    single { FontSettingsStore(get(), get(), get<AppFontLoader>(), get(), appScope) }
    single<BackupFontRestorer> { get<FontSettingsStore>() }
}
