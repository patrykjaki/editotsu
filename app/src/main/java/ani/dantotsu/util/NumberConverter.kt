package ani.dantotsu.util

class NumberConverter {
    companion object {
        fun Int.ofLength(length: Int): String {
            return this.toString().padStart(length, '0')
        }
    }
}
