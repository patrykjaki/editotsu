package ani.dantotsu.extensions

import xyz.nulldev.androidcompat.io.sharedprefs.JavaSharedPreferences
import ani.dantotsu.settings.saving.PrefName
import android.app.Application
import android.content.Context
import ani.dantotsu.App
import ani.dantotsu.DesktopApplication
import ani.dantotsu.initializeNetwork
import ani.dantotsu.media.manga.MangaCache
import ani.dantotsu.settings.saving.PrefManager
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.network.PersistentCookieStore
import kotlinx.serialization.json.Json
import org.koin.core.context.startKoin
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.addSingleton
import uy.kohesive.injekt.api.addSingletonFactory
import xyz.nulldev.androidcompat.AndroidCompat
import xyz.nulldev.androidcompat.androidCompatModule
import xyz.nulldev.androidcompat.config.ApplicationInfoConfigModule
import xyz.nulldev.androidcompat.config.FilesConfigModule
import xyz.nulldev.androidcompat.config.SystemConfigModule
import xyz.nulldev.ts.config.GlobalConfigManager
import xyz.nulldev.ts.config.configManagerModule
import java.io.File
import java.net.CookieHandler
import java.net.CookieManager
import java.net.CookiePolicy

/** The pretend Android phone that extensions live in. Its files and their settings are kept in [start]'s folder. */
object AndroidLayer {
    private var started = false

    @Synchronized
    fun start(folder: File) {
        if (started) return
        folder.mkdirs()
        // Before anything of the layer is touched: it reads this once.
        System.setProperty("suwayomi.tachidesk.config.server.rootDir", folder.absolutePath)
        GlobalConfigManager.registerModules(
            FilesConfigModule.register(GlobalConfigManager.config),
            ApplicationInfoConfigModule.register(GlobalConfigManager.config),
            SystemConfigModule.register(GlobalConfigManager.config),
        )
        val kinds = PrefName.entries.associate { it.name to it.data.type.java }
        JavaSharedPreferences.kindOf = kinds::get
        startKoin { modules(configManagerModule(), androidCompatModule()) }
        val app = DesktopApplication()
        AndroidCompat().startApp(app)
        App.instance = app
        PrefManager.init(app)
        // Android's cookie manager, as the layer has it, keeps its cookies in Java's.
        CookieHandler.setDefault(CookieManager(PersistentCookieStore(app), CookiePolicy.ACCEPT_ALL))

        Injekt.addSingleton<Application>(app)
        Injekt.addSingleton<Context>(app)
        Injekt.addSingletonFactory { NetworkHelper(app) }
        Injekt.addSingletonFactory { MangaCache() }
        Injekt.addSingletonFactory { Json { ignoreUnknownKeys = true; explicitNulls = false } }
        initializeNetwork()
        started = true
    }
}
