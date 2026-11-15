package com.gormeasistani.audio.guidance

import com.gormeasistani.core.safety.Guidance

/**
 * `Guidance` → kullanıcıya söylenecek metin. Metinler dile/kaynağa bağlı olduğu için
 * arayüz arkasında durur; mantık (`GuidanceAnnouncer`) Android'e bağlanmadan test edilir.
 */
fun interface GuidanceMessages {
    /** Söylenecek bir şey yoksa null (örn. `Clear`: "temiz" demek yanlış güven verebilir). */
    fun describe(guidance: Guidance): String?
}
