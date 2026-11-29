package com.wangzan101.mika.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownStreamingFadeTest {
    @Test fun fadesTrailingCodePointsWithoutSplittingEmoji() {
        val text = AnnotatedString("你好，这是一段流式输出测试😊")
        val styled = fadeTrailingText(text, Color.Black, tailCount = 6)
        assertEquals(text.text, styled.text)
        assertTrue(styled.spanStyles.size == 6)
        val alphas = styled.spanStyles.map { it.item.color.alpha }
        assertTrue(alphas.first() > alphas.last())
        assertTrue(alphas.last() in 0.17f..0.20f)
        assertEquals(text.length, styled.spanStyles.last().end)
    }

    @Test fun handlesEmptyOrShortStringsSafely() {
        assertEquals("", fadeTrailingText(AnnotatedString(""), Color.White).text)
        val one = fadeTrailingText(AnnotatedString("字"), Color.White, tailCount = 10)
        assertEquals("字", one.text)
        assertEquals(1, one.spanStyles.size)
    }
}
