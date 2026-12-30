package ani.dantotsu.settings

import android.os.Bundle
import android.view.View
import ani.dantotsu.R
import ani.dantotsu.connections.github.DANTOTSU_REPO

class ForksDialogFragment : DevelopersSheet() {
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.devsTitle.setText(R.string.forks)
        show(
            arrayOf(
                Developer(
                    "Dantotsu",
                    "https://avatars.githubusercontent.com/u/103079085?v=4",
                    "rebelonion",
                    DANTOTSU_REPO
                ),
                Developer(
                    "Awery",
                    "https://avatars.githubusercontent.com/u/92123190?v=4",
                    "MrBoomDeveloper",
                    "https://github.com/MrBoomDeveloper/Awery"
                ),
                Developer(
                    "Dartotsu",
                    "https://avatars.githubusercontent.com/u/99584765?s=48&v=4",
                    "aayush262",
                    "https://github.com/aayush2622/Dartotsu"
                )
            )
        )
    }
}
