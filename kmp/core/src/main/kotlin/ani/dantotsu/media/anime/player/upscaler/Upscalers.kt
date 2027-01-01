package ani.dantotsu.media.anime.player.upscaler

import android.content.Context

// The video is drawn without the graphics card's own programs here, so there is nothing to enlarge it with yet.

interface UpscalerProvider {
    val id: String
    fun isAvailable(): Boolean
    fun resolveShaderChain(profileId: String): String?
}

data class ResolvedUpscaler(val active: Boolean, val providerId: String?, val profileId: String?, val glslShaderChain: String) {
    companion object {
        val OFF = ResolvedUpscaler(active = false, providerId = null, profileId = null, glslShaderChain = "")
    }
}

object CunnyUpscalerProvider {
    const val ID = "cunny"
}

class UpscalerBundleManager private constructor() {
    @Suppress("UNUSED_PARAMETER")
    fun providerFor(id: String): UpscalerProvider? = null

    companion object {
        @Suppress("UNUSED_PARAMETER")
        fun getInstance(context: Context) = UpscalerBundleManager()
    }
}
