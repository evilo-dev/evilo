package crow.evilo.app

import okio.FileSystem

internal actual fun platformFontFileSystem(): FileSystem? = FileSystem.SYSTEM
