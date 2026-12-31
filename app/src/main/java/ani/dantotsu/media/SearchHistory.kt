package ani.dantotsu.media

import java.io.Serializable

data class SearchHistory(val search: String, val time: Long) : Serializable {
    companion object {
        private const val serialVersionUID = 1L
    }
}
