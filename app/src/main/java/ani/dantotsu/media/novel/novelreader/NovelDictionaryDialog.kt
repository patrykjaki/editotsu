package ani.dantotsu.media.novel.novelreader

import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.lifecycle.lifecycleScope
import ani.dantotsu.BottomSheetDialogFragment
import ani.dantotsu.R
import ani.dantotsu.databinding.DialogDictionarySheetBinding
import ani.dantotsu.okHttpClient
import eu.kanade.tachiyomi.network.await
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

class NovelDictionaryDialog : BottomSheetDialogFragment() {

    private var _binding: DialogDictionarySheetBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = DialogDictionarySheetBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val rawWord = arguments?.getString(ARG_WORD).orEmpty().trim()
        val word = WordMeaning.word(rawWord)

        binding.dictWordTitle.text = word
        if (word.isBlank()) {
            binding.dictProgress.visibility = View.GONE
            binding.dictError.visibility = View.VISIBLE
            binding.dictError.text = getString(R.string.error)
            return
        }

        lookupWord(word)
    }

    private fun lookupWord(word: String) {
        binding.dictProgress.visibility = View.VISIBLE
        binding.dictError.visibility = View.GONE
        binding.dictContentScroll.visibility = View.GONE

        lifecycleScope.launch(Dispatchers.IO) {
            try {
                // App client (connect/read timeouts) plus a call limit, and a
                // cancellable call so closing the sheet stops the request.
                val response = dictionaryClient.newCall(Request.Builder().url(WordMeaning.address(word)).build()).await().use {
                    if (!it.isSuccessful) throw IOException("HTTP ${it.code}")
                    it.body.string()
                }
                val meaning = WordMeaning.read(response)

                withContext(Dispatchers.Main) {
                    if (!isAdded || _binding == null) return@withContext
                    binding.dictProgress.visibility = View.GONE
                    if (meaning.phonetic.isNotBlank()) {
                        binding.dictPhonetic.text = meaning.phonetic
                        binding.dictPhonetic.visibility = View.VISIBLE
                    } else {
                        binding.dictPhonetic.visibility = View.GONE
                    }

                    if (meaning.parts.isEmpty()) {
                        binding.dictError.visibility = View.VISIBLE
                        binding.dictError.text = getString(R.string.novel_dictionary_nothing)
                        return@withContext
                    }

                    binding.dictContentScroll.visibility = View.VISIBLE
                    binding.dictMeaningsContainer.removeAllViews()

                    val ctx = requireContext()
                    for (part in meaning.parts) {
                        // Part of speech badge
                        val posView = TextView(ctx).apply {
                            text = part.name.replaceFirstChar { it.uppercase() }
                            setTypeface(typeface, Typeface.BOLD_ITALIC)
                            setTextColor(Color.parseColor("#80FFFFFF"))
                            textSize = 13f
                            setPadding(0, 16, 0, 4)
                        }
                        binding.dictMeaningsContainer.addView(posView)

                        part.definitions.forEachIndexed { idx, definition ->
                            val defView = TextView(ctx).apply {
                                text = "${idx + 1}. ${definition.text}"
                                setTextColor(Color.WHITE)
                                textSize = 14f
                                setPadding(0, 4, 0, 2)
                            }
                            binding.dictMeaningsContainer.addView(defView)

                            definition.example?.let { ex ->
                                val exView = TextView(ctx).apply {
                                    text = "   \"$ex\""
                                    setTypeface(typeface, Typeface.ITALIC)
                                    setTextColor(Color.parseColor("#A0FFFFFF"))
                                    textSize = 12f
                                    setPadding(0, 0, 0, 6)
                                }
                                binding.dictMeaningsContainer.addView(exView)
                            }
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    if (!isAdded || _binding == null) return@withContext
                    binding.dictProgress.visibility = View.GONE
                    binding.dictError.visibility = View.VISIBLE
                    binding.dictError.text = getString(R.string.novel_dictionary_nothing)
                }
            }
        }
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }

    companion object {
        const val TAG = "NovelDictionaryDialog"
        private const val ARG_WORD = "arg_word"

        private val dictionaryClient by lazy {
            okHttpClient.newBuilder().callTimeout(20, TimeUnit.SECONDS).build()
        }

        fun newInstance(word: String) = NovelDictionaryDialog().apply {
            arguments = Bundle().apply {
                putString(ARG_WORD, word)
            }
        }
    }
}
