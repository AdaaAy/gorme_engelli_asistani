package com.gormeasistani.perception.ocr

/** Yalnız metin adaylarıdır; tabela, geçerli hat veya yön doğrulaması yapmaz. */
object LineNumberCandidates {
    private val standaloneNumber = Regex("(?<![\\p{L}\\p{N}])[0-9]{1,4}(?![\\p{L}\\p{N}])")

    fun extract(text: String): List<String> = standaloneNumber.findAll(text)
        .map { it.value }.distinct().toList()
}
