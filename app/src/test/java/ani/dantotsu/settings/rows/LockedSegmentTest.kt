package ani.dantotsu.settings.rows

import android.app.Application
import android.os.Looper
import android.widget.FrameLayout
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ApplicationProvider
import ani.dantotsu.R
import ani.dantotsu.settings.saving.PrefManager
import com.google.android.material.button.MaterialButtonToggleGroup
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class LockedSegmentTest {
    @Before
    fun setUp() = PrefManager.init(ApplicationProvider.getApplicationContext())

    @Test
    fun `a locked choice stays off once it is in its row`() {
        val controller = Robolectric.buildActivity(AppCompatActivity::class.java)
        controller.get().setTheme(R.style.Theme_Dantotsu_Ocean)
        val host = object : SettingsHost {
            override val activity = controller.setup().get()
            override fun refresh() = Unit
        }
        val row = Row(
            id = "r", title = R.string.settings,
            kind = Kind.Segmented(
                listOf(
                    Segment(R.drawable.ic_round_search_24, R.string.search),
                    Segment(R.drawable.ic_round_settings_24, R.string.settings, locked = true),
                ),
                get = { 0 }, set = { _, _ -> },
            ),
        )
        val adapter = RowAdapter(host)
        adapter.submitList(listOf(ScreenItem.RowItem(row)))
        shadowOf(Looper.getMainLooper()).idle()
        val holder: RecyclerView.ViewHolder =
            adapter.createViewHolder(FrameLayout(host.activity), adapter.getItemViewType(0))
        adapter.bindViewHolder(holder, 0)

        val group = holder.itemView.findViewById<MaterialButtonToggleGroup>(R.id.rowSegments)
        assertEquals(listOf(true, false), (0 until group.childCount).map { group.getChildAt(it).isEnabled })
    }
}
