package ani.dantotsu.media.anime.player

/** How the picture fills its place, in mpv's words. */
fun ResizeMode.mpvProperties(): Map<String, Any> = when (this) {
    ResizeMode.FIT -> linkedMapOf("keepaspect" to "yes", "video-aspect-override" to -1.0, "video-zoom" to 0.0, "panscan" to 0.0)
    ResizeMode.ZOOM -> linkedMapOf("keepaspect" to "yes", "video-aspect-override" to -1.0, "panscan" to 1.0)
    ResizeMode.STRETCH -> linkedMapOf("keepaspect" to "no", "panscan" to 0.0, "video-zoom" to 0.0, "video-aspect-override" to -1.0)
    ResizeMode.FOUR_THREE -> linkedMapOf("keepaspect" to "yes", "video-aspect-override" to 4.0 / 3.0, "panscan" to 0.0)
    ResizeMode.SIXTEEN_NINE -> linkedMapOf("keepaspect" to "yes", "video-aspect-override" to 16.0 / 9.0, "panscan" to 0.0)
}
