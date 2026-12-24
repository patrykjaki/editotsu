package ani.dantotsu.media.calendar

import ani.dantotsu.others.smoothScrollToTop
import ani.dantotsu.others.barSpace
import ani.dantotsu.others.TabScrollable
import androidx.core.view.updatePaddingRelative
import android.content.Intent
import android.os.Bundle
import android.text.format.DateUtils
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.R
import ani.dantotsu.scrollUnderNavBar
import ani.dantotsu.animethemes.ThemeRowShape
import ani.dantotsu.databinding.FragmentCalendarDayBinding
import ani.dantotsu.databinding.ItemCalendarEntryBinding
import ani.dantotsu.databinding.ItemDownloadsHeaderBinding
import ani.dantotsu.loadImage
import ani.dantotsu.media.Media
import ani.dantotsu.media.MediaDetailsActivity
import ani.dantotsu.media.OtherDetailsViewModel
import com.google.android.material.color.MaterialColors
import java.io.Serializable

/** One day of the calendar: the episodes airing on it, in airing order, one per row. */
class CalendarDayFragment : Fragment(), TabScrollable {
    private var _binding: FragmentCalendarDayBinding? = null
    private val binding get() = _binding!!
    private val model: OtherDetailsViewModel by activityViewModels()

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentCalendarDayBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val position = requireArguments().getInt(ARG_POSITION)
        val filtered = requireArguments().getBoolean(ARG_FILTERED)
        binding.calendarDayList.updatePaddingRelative(bottom = binding.calendarDayList.paddingBottom + barSpace)
        binding.calendarDayList.scrollUnderNavBar()
        binding.calendarDayList.layoutManager = LinearLayoutManager(requireContext())
        model.getCalendar().observe(viewLifecycleOwner) { week ->
            val day = week?.entries?.toList()?.getOrNull(position) ?: return@observe
            binding.calendarDayList.adapter = Adapter(rows(day.key, day.value.toList()))
            binding.calendarDayEmpty.visibility = if (day.value.isEmpty()) View.VISIBLE else View.GONE
            binding.calendarDayEmpty.setText(
                if (filtered) R.string.calendar_day_empty_filtered else R.string.calendar_day_empty,
            )
        }
    }

    override fun scrollToTop() {
        _binding?.calendarDayList?.smoothScrollToTop()
    }

    override fun onDestroyView() {
        binding.calendarDayList.adapter = null
        _binding = null
        super.onDestroyView()
    }

    private sealed interface Item {
        data class Header(val title: Int, val count: Int) : Item
        data class Episode(val media: Media, val aired: Boolean, val today: Boolean, val first: Boolean, val last: Boolean) : Item
    }

    /** Today is split into what is still to come and what has aired; any other day is one card. */
    private fun rows(key: String, items: List<Media>): List<Item> {
        fun card(list: List<Media>, aired: Boolean, today: Boolean) =
            list.mapIndexed { i, media -> Item.Episode(media, aired, today, i == 0, i == list.lastIndex) }
        if (!CalendarWeek.isToday(key)) return card(items, CalendarWeek.isPast(key), today = false)
        val (comingUp, aired) = CalendarWeek.splitToday(items, System.currentTimeMillis()) { CalendarWeek.slot(it.relation) }
        return buildList {
            if (comingUp.isNotEmpty()) {
                add(Item.Header(R.string.calendar_coming_up, comingUp.size))
                addAll(card(comingUp, aired = false, today = true))
            }
            if (aired.isNotEmpty()) {
                add(Item.Header(R.string.calendar_aired, aired.size))
                addAll(card(aired, aired = true, today = true))
            }
        }
    }

    private inner class Adapter(private val items: List<Item>) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        inner class Row(val b: ItemCalendarEntryBinding) : RecyclerView.ViewHolder(b.root)
        inner class Head(val b: ItemDownloadsHeaderBinding) : RecyclerView.ViewHolder(b.root)

        override fun getItemViewType(position: Int) = if (items[position] is Item.Header) 0 else 1

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val inflater = LayoutInflater.from(parent.context)
            return if (viewType == 0) Head(ItemDownloadsHeaderBinding.inflate(inflater, parent, false))
            else Row(ItemCalendarEntryBinding.inflate(inflater, parent, false))
        }

        override fun getItemCount() = items.size

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            when (val item = items[position]) {
                is Item.Header -> (holder as Adapter.Head).b.run {
                    headerTitle.setText(item.title)
                    headerMeta.text = getString(R.string.calendar_day_count, item.count)
                }
                is Item.Episode -> bind((holder as Adapter.Row).b, item)
            }
        }

        private fun bind(b: ItemCalendarEntryBinding, item: Item.Episode) {
            val media = item.media
            val slot = CalendarWeek.slot(media.relation)
            ThemeRowShape.apply(b.root, item.first, item.last)
            val distance = slot.airsAt?.takeIf { item.today }?.let {
                DateUtils.getRelativeTimeSpanString(
                    it, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS, DateUtils.FORMAT_ABBREV_RELATIVE,
                )
            }
            b.calendarEntryTime.text =
                if (distance == null) slot.time else getString(R.string.calendar_time_and_distance, slot.time, distance)
            b.calendarEntryTime.isVisible = slot.time.isNotEmpty()
            // what has aired gets a quieter time; the cover stays full, faded covers look disabled
            b.calendarEntryTime.setTextColor(
                MaterialColors.getColor(
                    b.calendarEntryTime,
                    if (item.aired) com.google.android.material.R.attr.colorOnSurfaceVariant
                    else androidx.appcompat.R.attr.colorPrimary,
                )
            )
            b.calendarEntryTitle.text = media.userPreferredName
            b.calendarEntryEpisode.text = slot.episode
            b.calendarEntryEpisode.isVisible = slot.episode.isNotEmpty()
            b.calendarEntryCover.loadImage(media.cover)
            ani.dantotsu.connections.anilist.bindScoreBadge(
                b.calendarEntryScoreBG,
                b.calendarEntryScore,
                b.calendarEntryScoreIcon,
                media.userScore,
                media.meanScore,
            )
            val seen = media.userProgress
            b.calendarEntryMine.visibility = if (media.userStatus != null) View.VISIBLE else View.GONE
            b.calendarEntryMine.text = when {
                media.userStatus == null -> ""
                seen != null && seen > 0 -> getString(R.string.calendar_on_list_seen, seen)
                else -> getString(R.string.calendar_on_list)
            }
            b.root.setOnClickListener {
                if (media.id < 0) return@setOnClickListener
                ContextCompat.startActivity(
                    requireContext(),
                    Intent(requireContext(), MediaDetailsActivity::class.java).putExtra("media", media as Serializable),
                    null,
                )
            }
        }
    }

    companion object {
        private const val ARG_POSITION = "position"
        private const val ARG_FILTERED = "filtered"

        fun newInstance(position: Int, filtered: Boolean) = CalendarDayFragment().apply {
            arguments = Bundle().apply {
                putInt(ARG_POSITION, position)
                putBoolean(ARG_FILTERED, filtered)
            }
        }
    }
}
