package com.periscang20.app.ui.common

/** Prix en centimes ⇄ texte français (« 2,99 € »). */
object Prices {
    fun format(cents: Long?): String = if (cents == null) "" else "%d,%02d €".format(cents / 100, cents % 100)

    /** Valeur à éditer (« 2,99 »). */
    fun edit(cents: Long?): String = if (cents == null) "" else "%d,%02d".format(cents / 100, cents % 100)

    /** Accepte « 2,99 », « 2.99 », « 2,9 », « 3 », « 2,99 € ». Retourne null si invalide ou vide. */
    fun parse(text: String): Long? {
        val t = text.replace("€", "").replace(" ", "").replace('.', ',').trim()
        if (t.isEmpty()) return null
        val m = Regex("^(\\d{1,5})(?:,(\\d{1,2}))?$").matchEntire(t) ?: return null
        val euros = m.groupValues[1].toLong()
        val cents = m.groupValues[2].padEnd(2, '0').ifEmpty { "00" }.toLong()
        return euros * 100 + cents
    }
}
