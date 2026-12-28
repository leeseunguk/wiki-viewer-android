package me.sumj.wikiviewer.ui

import android.net.Uri
import androidx.compose.ui.geometry.Rect
import me.sumj.wikiviewer.markdown.isImagePath
import me.sumj.wikiviewer.markdown.isMarkdownPath

internal enum class WikiRowKind { Directory, Markdown, Image, Other }

internal fun wikiRowKind(name: String, directory: Boolean): WikiRowKind = when {
    directory -> WikiRowKind.Directory
    name.isMarkdownPath() -> WikiRowKind.Markdown
    name.isImagePath() -> WikiRowKind.Image
    else -> WikiRowKind.Other
}

internal val WikiRowKind.openable: Boolean
    get() = this != WikiRowKind.Other

/** Image files open the image viewer. Everything else keeps the existing note route. */
internal fun wikiRoute(path: String): String {
    val kind = if (path.isImagePath()) "image" else "note"
    return "$kind/${Uri.encode(path)}"
}

/** True when a laid-out child intersects the window. Off-screen lazy rows must not start playback. */
internal fun intersectsWindow(bounds: Rect, viewWidth: Int, viewHeight: Int): Boolean =
    bounds.width > 0f && bounds.height > 0f &&
        bounds.bottom > 0f && bounds.right > 0f &&
        bounds.top < viewHeight && bounds.left < viewWidth
