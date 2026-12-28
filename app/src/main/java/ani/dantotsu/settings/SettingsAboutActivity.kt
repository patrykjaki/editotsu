package ani.dantotsu.settings

import android.content.Intent
import android.os.Build
import ani.dantotsu.BuildConfig
import ani.dantotsu.R
import ani.dantotsu.copyToClipboard
import ani.dantotsu.openLinkInBrowser
import ani.dantotsu.settings.rows.Section
import ani.dantotsu.settings.rows.SettingsHost
import ani.dantotsu.settings.rows.SettingsScreen
import ani.dantotsu.settings.rows.SettingsScreenActivity
import ani.dantotsu.settings.rows.actionRow
import ani.dantotsu.settings.rows.switchRow
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.util.Logger
import uy.kohesive.injekt.api.get

/** Settings > About ([AboutScreen]). */
class SettingsAboutActivity : SettingsScreenActivity() {
    override val screen get() = AboutScreen
}

object AboutScreen : SettingsScreen("about", R.string.about, R.drawable.ic_round_info_24, R.string.about_desc) {

    override val activity get() = SettingsAboutActivity::class.java

    private val googleOnly = { !BuildConfig.FLAVOR.contains("fdroid") }

    /** Test builds already carry their id in the version name. */
    private fun versionText() = listOf(BuildConfig.VERSION_NAME, BuildConfig.EDITOTSU_BUILD_ID)
        .filter { it.isNotBlank() }
        .reduce { name, id -> if (id in name) name else "$name · $id" }

    override fun sections() = listOf(
        Section(R.string.info, listOf(
            actionRow("build", R.string.version, icon = R.drawable.ic_round_info_24,
                current = { versionText() },
                onClick = { _, _ -> // for bug reports
                    copyToClipboard("Editotsu ${versionText()}, Android ${Build.VERSION.RELEASE}, ${Build.MODEL}")
                }),
            actionRow("faq", R.string.faq, null, R.drawable.ic_round_help_24, opensScreen = true,
                onClick = { host, _ -> host.activity.startActivity(Intent(host.activity, FAQActivity::class.java)) }),
            actionRow("discord", R.string.discord_server, icon = R.drawable.ic_discord, opensScreen = true,
                onClick = { host, _ -> openLinkInBrowser(host.activity.getString(R.string.discord_invite)) }),
            switchRow(PrefName.CheckUpdate, R.string.check_app_updates, R.string.check_app_updates_desc,
                R.drawable.ic_round_new_releases_24, visible = googleOnly),
            actionRow("devs", R.string.devs, R.string.devs_desc, R.drawable.ic_round_person_24, opensScreen = true,
                onClick = { host, _ -> DevelopersDialogFragment().show(host.activity.supportFragmentManager, "dialog") }),
            actionRow("forks", R.string.forks, R.string.forks_desc, R.drawable.ic_round_restaurant_24, opensScreen = true,
                onClick = { host, _ -> ForksDialogFragment().show(host.activity.supportFragmentManager, "dialog") }),
        )),
        Section(R.string.settings_section_diagnostics, listOf(
            switchRow(PrefName.LogToFile, R.string.log_to_file, R.string.logging_warning,
                R.drawable.ic_round_edit_note_24,
                trailing = { host, box -> shareLogButton(host, box) },
                onChange = { host, _ ->
                    Logger.clearLog()
                    Logger.init(host.activity.applicationContext)
                    host.refresh()
                }),
        )),
        Section(R.string.settings_section_legal, listOf(
            actionRow("disclaimer", R.string.disclaimer, R.string.disclaimer_desc, R.drawable.ic_round_info_24, opensScreen = true,
                onClick = { host, _ -> host.activity.startActivity(FAQActivity.intent(host.activity, FAQActivity.Page.DISCLAIMER)) }),
            actionRow("privacy_policy", R.string.privacy_policy, R.string.privacy_policy_desc, R.drawable.ic_incognito_24, opensScreen = true,
                onClick = { host, _ -> host.activity.startActivity(FAQActivity.intent(host.activity, FAQActivity.Page.PRIVACY)) }),
        )),
    )

    private fun shareLogButton(host: SettingsHost, box: android.view.ViewGroup) {
        if (!PrefManager.getVal<Boolean>(PrefName.LogToFile)) {
            box.visibility = android.view.View.GONE
            return
        }
        val context = host.activity
        val size = (48 * context.resources.displayMetrics.density).toInt()
        val label = context.getString(R.string.share_log)
        box.visibility = android.view.View.VISIBLE
        box.addView(
            com.google.android.material.button.MaterialButton(
                context,
                null,
                com.google.android.material.R.attr.materialIconButtonFilledTonalStyle,
            ).apply {
                iconGravity = com.google.android.material.button.MaterialButton.ICON_GRAVITY_TEXT_START
                iconPadding = 0
                setIconResource(R.drawable.ic_round_share_24)
                contentDescription = label
                androidx.appcompat.widget.TooltipCompat.setTooltipText(this, label)
                setOnClickListener { Logger.shareLog(context) }
            },
            android.view.ViewGroup.LayoutParams(size, size),
        )
    }
}
