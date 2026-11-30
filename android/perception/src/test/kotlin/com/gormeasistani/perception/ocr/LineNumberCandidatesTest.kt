package com.gormeasistani.perception.ocr

import org.junit.Assert.assertEquals
import org.junit.Test

class LineNumberCandidatesTest {
    @Test fun extractsWithoutGuessingLettersOrTruncatingLongNumbers() {
        assertEquals(listOf("619"), LineNumberCandidates.extract("619 SEYREK\n619\n6I9 12345 A619 619B"))
    }

    @Test fun preservesAmbiguityAndLeadingZeros() {
        assertEquals(listOf("619", "679", "035"), LineNumberCandidates.extract("619 / 679\n035"))
    }

    @Test fun doesNotInventAnUnreadableNumber() {
        assertEquals(emptyList<String>(), LineNumberCandidates.extract("ESHOT SEYREK"))
    }
}
