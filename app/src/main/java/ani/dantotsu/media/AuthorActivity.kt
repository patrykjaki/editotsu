package ani.dantotsu.media

import android.os.Bundle
import androidx.core.view.isVisible
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import ani.dantotsu.R
import ani.dantotsu.Refresh
import ani.dantotsu.connections.anilist.AnilistMutations
import ani.dantotsu.loadImage
import ani.dantotsu.others.getSerialized
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class AuthorActivity : PersonActivity() {
    private lateinit var worksController: WorksSectionController
    private lateinit var author: Author

    override fun readPerson(): Person? {
        author = intent.getSerialized("author") ?: return null
        return Person(
            id = author.id,
            name = author.name,
            image = author.image,
            banner = null,
            favType = AnilistMutations.FavType.STAFF,
            anilistPath = "staff",
            malPath = "people",
            isFav = author.isFav,
            setFav = { author.isFav = it },
        )
    }

    override fun onPersonShown(savedInstanceState: Bundle?) {
        worksController = worksSection(binding, savedInstanceState?.getString(STATE_SORT))

        model.getAuthor().observe(this) { if (it != null) show(it) }
        val live = Refresh.activity.getOrPut(this.hashCode()) { MutableLiveData(true) }
        live.observe(this) {
            if (it) {
                lifecycleScope.launch {
                    withContext(Dispatchers.IO) { model.loadAuthor(author) }
                    live.postValue(false)
                }
            }
        }
    }

    private fun show(details: Author) {
        val oldImage = author.image
        details.isFav = author.isFav
        author = details
        loaded = true
        showDetails(author.name, author.image, oldImage)
        showFavourites(author.favourites)

        val workBanner = author.yearMedia?.let { mediaByYear ->
            WorksOrganizer.pickPopularBanner(
                yearMedia = mediaByYear,
                rescueMode = rescueMode,
                fallbackToCover = author.image.isNullOrBlank(),
            )
        }
        if (workBanner != null) {
            banner.loadImage(workBanner)
        } else if (!author.image.isNullOrBlank() && author.image != oldImage) {
            banner.loadImage(author.image)
        }

        val parsedBio = AnilistBioParser.parse(buildAuthorFacts(author), author.about)
        val hasBio = parsedBio.facts.isNotEmpty() || parsedBio.body.isNotBlank()
        binding.authorBioContainer.isVisible = hasBio
        if (hasBio) {
            AnilistBioBinder.bind(
                activity = this,
                factsContainer = binding.authorFactsContainer,
                descHeading = binding.authorDescTitle,
                descView = binding.authorCharacterDesc,
                toggleView = binding.authorCharacterDescToggle,
                bio = parsedBio,
            )
        }

        val voicedCharacters = author.character ?: arrayListOf()
        binding.authorCharactersRecycler.isVisible = voicedCharacters.isNotEmpty()
        binding.AuthorCharactersText.isVisible = voicedCharacters.isNotEmpty()
        if (voicedCharacters.isNotEmpty()) {
            binding.authorCharactersRecycler.adapter = CharacterAdapter(voicedCharacters)
            binding.authorCharactersRecycler.layoutManager =
                LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        }

        worksController.submit(author.yearMedia)
    }

    private fun buildAuthorFacts(author: Author): List<BioFact> = buildList {
        author.age?.let { add(BioFact(getString(R.string.age), it.toString())) }
        AnilistBioParser.formatYearsActive(author.yearsActive) { start ->
            getString(R.string.years_active_present, start)
        }?.let { add(BioFact(getString(R.string.years_active), it)) }
        author.dateOfBirth?.takeIf { it.isNotBlank() }?.let {
            add(BioFact(getString(R.string.birthday), it))
        }
        author.dateOfDeath?.takeIf { it.isNotBlank() }?.let {
            add(BioFact(getString(R.string.date_of_death), it))
        }
        author.gender?.takeIf { it.isNotBlank() }?.let {
            add(BioFact(getString(R.string.gender), it))
        }
        author.bloodType?.takeIf { it.isNotBlank() }?.let {
            add(BioFact(getString(R.string.blood_type), it))
        }
        author.height?.takeIf { it.isNotBlank() }?.let {
            add(BioFact(getString(R.string.height), it))
        }
        author.homeTown?.takeIf { it.isNotBlank() }?.let {
            add(BioFact(getString(R.string.hometown), it))
        }
        author.primaryOccupations?.takeIf { it.isNotEmpty() }?.let {
            add(BioFact(getString(R.string.occupations), it.joinToString(", ")))
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        if (::worksController.isInitialized) {
            outState.putString(STATE_SORT, worksController.currentSort.name)
        }
    }

    companion object {
        private const val STATE_SORT = "author_works_sort"
    }
}
