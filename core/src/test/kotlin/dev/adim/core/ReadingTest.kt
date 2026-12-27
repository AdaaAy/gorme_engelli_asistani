package dev.adim.core

import kotlin.test.*

class ReadingTest {
    private fun block(vararg lines:String,left:Float=.2f,top:Float=.2f,right:Float=.8f,bottom:Float=.3f)=TextBlock(lines.toList(),left,top,right,bottom)

    @Test fun blocksAreReadFromTopToBottomAndThenFromLeft() {
        val menu=listOf(block("Kahve",left=.1f,right=.4f,top=.52f,bottom=.6f),block("90 TL",left=.6f,right=.8f,top=.5f,bottom=.58f),
            block("İçecekler",top=.1f,bottom=.2f))
        assertEquals(listOf("İçecekler","Kahve","90 TL"),texts(menu))
    }
    @Test fun linesJoinAndSplitWordsAreRepaired() {
        assertEquals(listOf("Günde iki kez kullanılır"),texts(listOf(block("Günde iki kez kulla-"," nılır"))))
        assertEquals(listOf("2020- 2026 A- B"),texts(listOf(block("2020-","2026","A-","B"))))
    }
    @Test fun marksWithoutLettersAreNotText() {
        assertTrue(Reading.paragraphs(listOf(block("—","*"),block())).isEmpty())
        assertEquals(listOf("Çıkış"),texts(listOf(block("|","Çıkış"))))
    }
    @Test fun speechPausesAfterParagraphsAndLosesNothing() {
        assertEquals(listOf("çekiniz.","Açık mı?"),said("ÇEKİNİZ","Açık mı?"))
        val long=List(400) { "kelime$it" }.joinToString(" ")
        val parts=said(long)
        assertTrue(parts.all { it.length<=Reading.PART })
        assertEquals("$long.",parts.joinToString(" "))
        assertEquals("x".repeat(1500)+".",said("x".repeat(1500)).joinToString(""))
    }
    private fun texts(blocks:List<TextBlock>)=Reading.paragraphs(blocks).map { it.text }
    private fun said(vararg text:String)=Reading.parts(text.map { ReadText(it) }).map { it.text }

    @Test fun capitalsAreSaidAsWords() {
        for((seen,said) in listOf("KAPI" to "kapı","DİKKAT Kaygan" to "dikkat Kaygan","EXIT" to "exit","Ç I K I Ş" to "çıkış",
            "KDV PTT ABD" to "KDV PTT ABD","B12 A4 3 A" to "B12 A4 3 A","T.C." to "T.C.","İLAÇ-SU" to "ilaç-su")) assertEquals(said,Reading.aloud(seen,false),seen)
        assertEquals("milk in",Reading.aloud("MILK IN",true))
    }
    @Test fun aTurkishLetterRulesOutEnglish() {
        val b=block("Open").copy(english=true)
        assertEquals(listOf(true,false),Reading.paragraphs(listOf(b,b.copy(lines=listOf("Açık"),top=.6f,bottom=.7f))).map { it.english })
        assertTrue(Reading.parts(listOf(ReadText("Open",true))).single().english)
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
