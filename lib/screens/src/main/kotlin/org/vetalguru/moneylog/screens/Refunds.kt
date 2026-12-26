package org.vetalguru.moneylog.screens

/** How a bank's statement says that a shop gave money back. */
object Refunds {
    private val words = listOf(
        "скасування", "повернення", "відміна", "відшкодування",
        "отмена", "возврат",
        "cancellation", "canceled", "cancelled", "cancel", "refund", "reversal", "returned", "return",
    )
    private val about = listOf("покупки", "оплати", "оплаты", "платежу", "платежа", "коштів", "средств", "of", "from")
    private val first = "(?:${words.joinToString("|")})(?:\\s+(?:${about.joinToString("|")}))*"
    private val said = Regex("^\\s*$first(?:\\s*[.:,–-]+\\s*|\\s+|$)", RegexOption.IGNORE_CASE)

    // Money sent between people and banks has codes of its own, and it is no purchase.
    @Suppress("MagicNumber")
    private val noShops = setOf(4829, 6010, 6011, 6012, 6050, 6051, 6211, 6300, 6513, 6536, 6537, 6538, 6540)

    /** The description without the word for a refund; the same when there is none. */
    fun shop(description: String): String {
        val word = said.find(description) ?: return description
        return description.substring(word.range.last + 1).trim()
    }

    /** Whether a merchant category code is known and is that of a shop. */
    fun isShop(mcc: Int): Boolean = mcc > 0 && mcc !in noShops

    /** Someone who returns a debt is no shop either. */
    fun isTransfer(mcc: Int): Boolean = mcc in noShops
}
