package crow.evilo.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp
import crow.evilo.model.MediaKind

/** Restore the original rounded outlines; keep new reader actions in the same family. */
internal object EviloIcons {
    val Browse = glyph("Browse", "M12,3a9,9 0,1 0,0 18a9,9 0,1 0,0 -18z M15.2,8.5q.8,-.5 .3,.3l-2.3,3.9q-.2,.3 -.5,.5l-3.9,2.3q-.8,.5 -.3,-.3l2.3,-3.9q.2,-.3 .5,-.5z")
    val More = glyph("More", "M5,11a1,1 0,1 0,0 2a1,1 0,1 0,0 -2z M12,11a1,1 0,1 0,0 2a1,1 0,1 0,0 -2z M19,11a1,1 0,1 0,0 2a1,1 0,1 0,0 -2z")
    val Add = glyph("Add", "M12,5v14 M5,12h14")
    val Refresh = glyph("Refresh", "M18.5,15.75a7.5,7.5 0,1 1,0 -7.5 M18.5,4.5v3.75h-3.75")
    val Updates = glyph("Updates", "M12,3v1 M18,10a6,6 0,0 0,-12 0c0,3.2 -0.9,4.7 -1.7,5.7Q3.7,16.5 4.7,17H19.3Q20.3,16.5 19.7,15.7C18.9,14.7 18,13.2 18,10z M9.7,19.8a2.7,2.7 0,0 0,4.6 0")
    val JumpTop = glyph("JumpTop", "M5,4h14 M12,20V8 M6.5,13.5L11.3,8.7Q12,8 12.7,8.7L17.5,13.5")
    val JumpBottom = glyph("JumpBottom", "M5,20h14 M12,4v12 M6.5,10.5L11.3,15.3Q12,16 12.7,15.3L17.5,10.5")
    val ReturnPosition = glyph("ReturnPosition", "M4,10h10a5,5 0,0 1,0 10H9 M9,5L4.5,9.5Q4,10 4.5,10.5L9,15", autoMirror = true)
    val Down = glyph("Down", "M7,9.5L11.3,13.8Q12,14.5 12.7,13.8L17,9.5")
    val Up = glyph("Up", "M7,14.5L11.3,10.2Q12,9.5 12.7,10.2L17,14.5")
    val ChevronRight = glyph("ChevronRight", "M8.5,6L13.8,11.3Q14.5,12 13.8,12.7L8.5,18", autoMirror = true)
    val ChevronLeft = glyph("ChevronLeft", "M15.5,6L10.2,11.3Q9.5,12 10.2,12.7L15.5,18", autoMirror = true)
    private const val LeftArrowPath = "M10,5.5L4.2,11.3Q3.5,12 4.2,12.7L10,18.5 M4,12H20"
    private const val RightArrowPath = "M14,5.5L19.8,11.3Q20.5,12 19.8,12.7L14,18.5 M20,12H4"
    val Back = glyph("Back", LeftArrowPath, autoMirror = true)
    val Forward = glyph("Forward", RightArrowPath, autoMirror = true)
    val PreviousChapter = glyph("PreviousChapter", LeftArrowPath)
    val NextChapter = glyph("NextChapter", RightArrowPath)
    val ArrowLeft = PreviousChapter
    val ArrowRight = NextChapter
    val ArrowBack = Back
    val ArrowForward = Forward
    val Check = glyph("Check", "M5,12L8.3,15.3Q9,16 9.7,15.3L19,6")
    val Circle = glyph("Circle", "M12,3.5a8.5,8.5 0,1 0,0 17a8.5,8.5 0,1 0,0 -17z")
    val CheckCircle = glyph("CheckCircle", "M12,3.5a8.5,8.5 0,1 0,0 17a8.5,8.5 0,1 0,0 -17z M8.5,12.2L11,14.7Q11.7,15.4 12.4,14.7L15.5,9.4")
    val Close = glyph("Close", "M6,6l12,12 M18,6L6,18")
    private const val SearchPath = "M10.5,3.5a7,7 0,1 0,0 14a7,7 0,1 0,0 -14z M16,16l5,5"
    val Search = glyph("Search", SearchPath)
    val Link = glyph("Link", "M10,13a5,5 0,0 0,7 0l3,-3a5,5 0,0 0,-7 -7l-1.7,1.7 M14,11a5,5 0,0 0,-7 0l-3,3a5,5 0,0 0,7 7l1.7,-1.7")
    val Copy = glyph("Copy", "M9,9h10a1,1 0 0 1,1,1v10a1,1 0 0 1,-1,1H9a1,1 0 0 1,-1,-1V10a1,1 0 0 1,1,-1z M5,15H4a1,1 0 0 1,-1,-1V4a1,1 0 0 1,1,-1h10a1,1 0 0 1,1,1v1")
    val Tune = glyph("Tune", "M4,6h8 M16,6h4 M4,12h2 M10,12h10 M4,18h10 M18,18h2 M14,4v4 M8,10v4 M16,16v4")
    val PageJump = glyph("PageJump", "M9.5,5L7,19 M17,5L14.5,19 M5,9.5h15 M4,14.5h15")
    // Lucide-style rounded gear, adopted from the Wasmline UI settings glyph.
    val Settings = glyph("Settings", "M12.22,2h-.44a2,2 0,0 0,-2 2v.18a2,2 0,0 1,-1 1.73l-.43.25a2,2 0,0 1,-2 0l-.15-.08a2,2 0,0 0,-2.73.73l-.22.38a2,2 0,0 0,.73 2.73l.15.1a2,2 0,0 1,1 1.72v.51a2,2 0,0 1,-1 1.74l-.15.09a2,2 0,0 0,-.73 2.73l.22.38a2,2 0,0 0,2.73.73l.15-.08a2,2 0,0 1,2 0l.43.25a2,2 0,0 1,1 1.73V20a2,2 0,0 0,2 2h.44a2,2 0,0 0,2-2v-.18a2,2 0,0 1,1-1.73l.43-.25a2,2 0,0 1,2 0l.15.08a2,2 0,0 0,2.73-.73l.22-.39a2,2 0,0 0,-.73-2.73l-.15-.08a2,2 0,0 1,-1-1.74v-.5a2,2 0,0 1,1-1.74l.15-.09a2,2 0,0 0,.73-2.73l-.22-.38a2,2 0,0 0,-2.73-.73l-.15.08a2,2 0,0 1,-2 0l-.43-.25a2,2 0,0 1,-1-1.73V4a2,2 0,0 0,-2-2z M12,9a3,3 0,1 0,0 6a3,3 0,1 0,0 -6z", strokeWidth = 2.1f)
    val Shield = glyph("Shield", "M11.2,3.6q.8,-.4 1.6,0l6.4,2.4q.8,.3 .8,1.2V12c0,4.2 -5.8,7.7 -7.2,8.5q-.8,.5 -1.6,0C9.8,19.7 4,16.2 4,12V7.2q0,-.9 .8,-1.2z M8,12l2.3,2.3q.7,.7 1.4,-.1L16,9")
    val Info = glyph("Info", "M12,3a9,9 0,1 0,0 18a9,9 0,1 0,0 -18z M12,11v6 M12,7v.01")
    val Author = glyph("Author", "M16,7.5a4,4 0,1 1,-8 0a4,4 0,1 1,8 0z M4,20v-1.3C4,13.6 20,13.6 20,18.7V20")
    val Language = glyph("Language", "M12,3a9,9 0,1 0,0 18a9,9 0,1 0,0 -18z M3,12h18 M12,3C7,7 7,17 12,21C17,17 17,7 12,3z")
    val History = glyph("History", "M12,3a9,9 0,1 0,0 18a9,9 0,1 0,0 -18z M12,7.5v4.7l3,1.8")
    val Image = glyph("Image", "M5,3h14a2,2 0,0 1,2 2v14a2,2 0,0 1,-2 2H5a2,2 0,0 1,-2 -2V5a2,2 0,0 1,2 -2z M3,16l4.3,-4.3q.7,-.7 1.4,0L12,15l2.3,-2.3q.7,-.7 1.4,0L21,18 M15,7v.01")
    val Palette = glyph("Palette", "M12,3a9,9 0,1 0,0 18h1a2,2 0,0 0,1 -4a2,2 0,0 1,1 -4h2a4,4 0,0 0,4 -4c0,-4 -5,-6 -9,-6z M7,9v.01 M10,6v.01 M15,6v.01 M6,13v.01")
    val Book = glyph("Manga", "M12,6c-2.5,-1.7 -5,-1.9 -7.9,-1.2q-1.1,.3 -1.1,1.4V18q0,1 1.1,.7c2.6,-.6 5.3,-.6 7.9,1.3c2.6,-1.9 5.3,-1.9 7.9,-1.3q1.1,.3 1.1,-.7V6.2q0,-1.1 -1.1,-1.4C17,4.1 14.5,4.3 12,6z M12,6v14 M6,9h3 M15,9h3")
    val Novel = glyph("Novel", "M6,3h10a2,2 0,0 1,2 2v16H6a2,2 0,0 1,-2 -2V5a2,2 0,0 1,2 -2z M4,17h14 M8,7h6 M8,11h6")
    val Anime = glyph("Anime", "M5,5h14a2,2 0,0 1,2 2v10a2,2 0,0 1,-2 2H5a2,2 0,0 1,-2 -2V7a2,2 0,0 1,2 -2z M10,8.7q0,-.7 .6,-.3l4.8,3.1q.7,.5 0,1l-4.8,3.1q-.6,.4 -.6,-.3z")
    val Film = glyph("Film", "M3,9h18v10a2,2 0,0 1,-2 2H5a2,2 0,0 1,-2 -2z M3,9L2.4,5.3q-.2,-1 .8,-1.2L19.1,1.6q1,-.2 1.2,.8l.6,3.1q.2,1 -.8,1.2z M7,3.5l2,4 M13,2.5l2,4 M10,12.7q0,-.7 .6,-.3l3.8,2.2q.7,.4 0,.8l-3.8,2.2q-.6,.4 -.6,-.3z")
    // Optically lowered 1 unit: the heart's upper lobes carry more visual weight than its tip.
    // Re-check the optical offset if this glyph is replaced.
    private const val FavoritePath = "M5,6.5a4,4 0,0 1,7 1.5A4,4 0,0 1,19 6.5q3.5,3.5 0,7L12,20.5l-7,-7q-3.5,-3.5 0,-7z"
    val Favorite = glyph("Favorite", FavoritePath)
    val FavoriteFilled = glyph("FavoriteFilled", FavoritePath, filled = true)
    private const val BookmarkPath = "M7,3.5h10a1,1 0,0 1,1 1V20l-6,-4l-6,4V4.5a1,1 0,0 1,1 -1z"
    val Bookmark = glyph("Bookmark", BookmarkPath)
    val BookmarkChecked = glyph("BookmarkChecked", "$BookmarkPath M9.5,10.5l1.7,1.7l3.3,-3.3")
    val Save = glyph("Save", "M5,3h12l4,4v12q0,2 -2,2H5q-2,0 -2,-2V5q0,-2 2,-2z M7,3v6h9V3 M7,21v-7h10v7")
    val Download = glyph("Download", "M12,3v12 M7.5,10.5L11.3,14.3Q12,15 12.7,14.3L16.5,10.5 M4,16v3q0,1 1,1h14q1,0 1,-1v-3")
    val Share = glyph("Share", "M18,3a3,3 0,1 0,0 6a3,3 0,1 0,0 -6z M6,9a3,3 0,1 0,0 6a3,3 0,1 0,0 -6z M18,15a3,3 0,1 0,0 6a3,3 0,1 0,0 -6z M8.6,10.5l6.8,-3 M8.6,13.5l6.8,3")
    val Zoom = glyph("Zoom", SearchPath + " M10.5,7v7 M7,10.5h7")
    val Font = glyph("Font", "M3.5,19L8.2,5.4q.8,-2.2 1.6,0L14.5,19 M5.5,14h7 M17,10h4 M19,10v9")
    val Text = Font
    val Fullscreen = glyph("Fullscreen", "M8,3.5H4.5q-1,0 -1,1V8 M16,3.5h3.5q1,0 1,1V8 M20.5,16v3.5q0,1 -1,1H16 M8,20.5H4.5q-1,0 -1,-1V16")
    val FullScreen = Fullscreen
    val Expand = Fullscreen
    val FullscreenExit = glyph("FullscreenExit", "M4,8.5H7.5q1,0 1,-1V4 M20,8.5H16.5q-1,0 -1,-1V4 M15.5,20V16.5q0,-1 1,-1H20 M4,15.5H7.5q1,0 1,1V20")
    val Play = glyph("Play", "M7.5,5.2q0,-.9 .8,-.4l10.4,6.4q.8,.5 0,1L8.3,19.2q-.8,.5 -.8,-.4z")
    val Pause = glyph("Pause", "M7.5,5.5h2.5q.5,0 .5,.5v12q0,.5 -.5,.5H7.5q-.5,0 -.5,-.5V6q0,-.5 .5,-.5z M14,5.5h2.5q.5,0 .5,.5v12q0,.5 -.5,.5H14q-.5,0 -.5,-.5V6q0,-.5 .5,-.5z")
    val VolumeUp = glyph("VolumeUp", "M4,9.5h3.5L12,5.5v13l-4.5,-4H4q-.8,0 -.8,-.8v-3.4q0,-.8 .8,-.8z M15.8,9.2a4.5,4.5 0,0 1,0 5.6 M18.5,6.8a7.8,7.8 0,0 1,0 10.4")
    val VolumeOff = glyph("VolumeOff", "M4,9.5h3.5L12,5.5v13l-4.5,-4H4q-.8,0 -.8,-.8v-3.4q0,-.8 .8,-.8z M16,9.5l5,5 M21,9.5l-5,5")
    val Replay10 = glyph("Replay10", "M12,5V2.5L8.2,5.5L12,8.5V6a6,6 0,1 1,-5.8 7.5")
    val Forward10 = glyph("Forward10", "M12,5V2.5L15.8,5.5L12,8.5V6a6,6 0,1 0,5.8 7.5")
    val Comment = glyph("Comment", "M5,5h14a2,2 0,0 1,2 2v8a2,2 0,0 1,-2 2H9l-4,3.5V17a2,2 0,0 1,-2,-2V7a2,2 0,0 1,2,-2z M8,10h8 M8,13.5h5")
    val Episodes = glyph("Episodes", "M4,6h4v4H4z M10,6h4v4h-4z M16,6h4v4h-4z M4,13h4v4H4z M10,13h4v4h-4z M16,13h4v4h-4z")
    val Previous = PreviousChapter
    val Next = NextChapter
    val Delete = glyph("Delete", "M5,7h14l-1,12q0,2 -2,2H8q-2,0 -2,-2z M4,4h16 M9,4V2h6v2 M10,10v7 M14,10v7")
    val Folder = glyph("Folder", "M3,6.5q0,-1.5 1.5,-1.5h4.2l2,2h8.8q1.5,0 1.5,1.5v9q0,1.5 -1.5,1.5h-15q-1.5,0 -1.5,-1.5z")
    val Upload = glyph("Upload", "M12,15V3 M7.5,7.5L11.3,3.7Q12,3 12.7,3.7L16.5,7.5 M4,16v3q0,1 1,1h14q1,0 1,-1v-3")
    val BarChart = glyph("BarChart", "M5,19v-6 M12,19V5 M19,19v-9 M3,19h18")
    val Stop = glyph("Stop", "M6.5,6.5h11q1,0 1,1v9q0,1 -1,1h-11q-1,0 -1,-1v-9q0,-1 1,-1z")
    val Reload = Refresh

    fun kind(kind: MediaKind): ImageVector = when (kind) {
        MediaKind.MANGA -> Book
        MediaKind.NOVEL -> Novel
        MediaKind.ANIME -> Anime
        MediaKind.FILM -> Film
    }

    private fun glyph(name: String, path: String, autoMirror: Boolean = false, strokeWidth: Float = 2.2f,
        filled: Boolean = false): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f, autoMirror = autoMirror)
            .addPath(PathParser().parsePathString(path).toNodes(), fill = if (filled) SolidColor(Color.Black) else null,
                stroke = SolidColor(Color.Black), strokeLineWidth = strokeWidth,
                strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round).build()
}
