package com.example

import com.example.data.local.NoteEntity
import com.example.data.preferences.BubbleActionConfig
import com.example.data.preferences.GeminiModelOption
import com.example.service.WavEncoder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {

  @Test
  fun countWords_handlesBlankAndWhitespace() {
    assertEquals(0, NoteEntity.countWords(""))
    assertEquals(0, NoteEntity.countWords("   \n\t  "))
    assertEquals(3, NoteEntity.countWords("Hello   VoxNote\nworld"))
  }

  @Test
  fun geminiModelOption_fallsBackToRealDefault() {
    val fallback = GeminiModelOption.fromModelId("gemini-4-hydrogen")
    assertEquals(3, GeminiModelOption.entries.size)
    assertEquals(GeminiModelOption.GEMINI_4_HYDROGEN, fallback)
    assertEquals("gemini-4-hydrogen", fallback.modelId)
    assertEquals(GeminiModelOption.GEMINI_3_8_FLASH, GeminiModelOption.fromModelId("gemini-3.8-flash"))
    assertEquals(GeminiModelOption.GEMINI_3_6_FLASH, GeminiModelOption.fromModelId("gemini-3.6-flash"))
  }

  @Test
  fun wavEncoder_writesValidRiffHeader() {
    val pcm = ByteArray(320)
    val wav = WavEncoder.pcm16ToWav(pcm, sampleRate = 16000, channels = 1)
    assertEquals(44 + pcm.size, wav.size)
    assertEquals("RIFF", String(wav, 0, 4, Charsets.US_ASCII))
    assertEquals("WAVE", String(wav, 8, 4, Charsets.US_ASCII))
    assertEquals("fmt ", String(wav, 12, 4, Charsets.US_ASCII))
    assertEquals("data", String(wav, 36, 4, Charsets.US_ASCII))
  }

  @Test
  fun bubbleActionConfig_defaultsToFourFocusedActions() {
    val config = BubbleActionConfig()
    assertTrue(config.showTranscribeToggle)
    assertTrue(config.showFloatingNotepadButton)
    assertTrue(config.showCopyTranscriptButton)
    assertTrue(config.showTranscriptPreviewButton)
  }
}
