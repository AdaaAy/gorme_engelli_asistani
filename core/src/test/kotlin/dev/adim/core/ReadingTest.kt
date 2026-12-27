package dev.adim.core

import kotlin.test.*

class ReadingTest {
    private fun block(vararg lines:String,left:Float=.2f,top:Float=.2f,right:Float=.8f,bottom:Float=.3f)=TextBlock(lines.toList(),left,top,right,bottom)

    @Test fun blocksAreReadFromTopToBottomAndThenFromLeft() {
        val menu=listOf(block("Kahve",left=.1f,right=.4f,top=.52f,bottom=.6f),block("90 TL",left=.6f,right=.8f,top=.5f,bottom=.58f),
            block("İçecekler",top=.1f,bottom=.2f))
        assertEquals(listOf("İçecekler","Kahve","90 TL"),Reading.paragraphs(menu))
    }
    @Test fun linesJoinAndSplitWordsAreRepaired() {
        assertEquals(listOf("Günde iki kez kullanılır"),Reading.paragraphs(listOf(block("Günde iki kez kulla-"," nılır"))))
        assertEquals(listOf("2020- 2026 A- B"),Reading.paragraphs(listOf(block("2020-","2026","A-","B"))))
    }
    @Test fun marksWithoutLettersAreNotText() {
        assertTrue(Reading.paragraphs(listOf(block("—","*"),block())).isEmpty())
        assertEquals(listOf("Çıkış"),Reading.paragraphs(listOf(block("|","Çıkış"))))
    }
    @Test fun speechPausesAfterParagraphsAndLosesNothing() {
        assertEquals(listOf("ÇEKİNİZ.","Açık mı?"),Reading.parts(listOf("ÇEKİNİZ","Açık mı?")))
        val long=List(400) { "kelime$it" }.joinToString(" ")
        val parts=Reading.parts(listOf(long))
        assertTrue(parts.all { it.length<=Reading.PART })
        assertEquals("$long.",parts.joinToString(" "))
        assertEquals("x".repeat(1500)+".",Reading.parts(listOf("x".repeat(1500))).joinToString(""))
    }
    @Test fun textAtTheBorderAsksForAnotherView() {
        assertNull(Reading.reframe(listOf(block("Kapı"))))
        assertEquals(Reframe.RIGHT,Reading.reframe(listOf(block("Kapı",right=1f))))
        assertEquals(Reframe.LEFT,Reading.reframe(listOf(block("Kapı",left=0f))))
        assertEquals(Reframe.UP,Reading.reframe(listOf(block("Kapı",top=-.01f))))
        assertEquals(Reframe.DOWN,Reading.reframe(listOf(block("Kapı",bottom=1f))))
        assertEquals(Reframe.BACK,Reading.reframe(listOf(block("Kapı",left=0f),block("No",right=1f))))
        assertNull(Reading.reframe(listOf(block("|",right=1f))))
    }
}
