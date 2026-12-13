package pl.pierun.bastion

import java.io.InputStream

class DomainList(input: InputStream) {
    private val items: Array<String> = input.bufferedReader().readLines()
        .map { it.trim().lowercase() }
        .filter { it.isNotEmpty() }
        .toTypedArray()
        .also { it.sort() }

    private val domainRx = Regex("[a-z0-9][a-z0-9.-]*\\.[a-z]{2,}")

    fun blocked(host: String): Boolean {
        val parts = host.lowercase().trim('.').split('.')
        for (i in 0 until parts.size - 1) {
            if (items.binarySearch(parts.subList(i, parts.size).joinToString(".")) >= 0) return true
        }
        return false
    }

    fun findInText(text: String): Boolean = domainRx.findAll(text.lowercase()).any { blocked(it.value) }
}
