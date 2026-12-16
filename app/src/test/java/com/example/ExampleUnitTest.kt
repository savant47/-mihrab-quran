package com.example

import androidx.compose.ui.graphics.Color
import com.example.data.OfflineVerse
import com.example.ui.screens.buildMushafGroupAnnotatedText
import com.example.ui.screens.extractInlinePlaceholdersForFont
import com.example.ui.screens.mushafAyahRosetteGlyph
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Local JVM unit test suite verifying offline Quran data integrity,
 * all 604 Mushaf pages annotated-text & inline placeholder generation,
 * PUA rosette glyphs, and GitHub update semver logic.
 */
class ExampleUnitTest {

  private class SimpleJsonParser(private val src: String) {
    private var pos = 0

    fun parseValue(): Any? {
      skipWs()
      if (pos >= src.length) error("Unexpected EOF")
      return when (val ch = src[pos]) {
        '{' -> parseObject()
        '[' -> parseArray()
        '"' -> parseString()
        't' -> { pos += 4; true }
        'f' -> { pos += 5; false }
        'n' -> { pos += 4; null }
        '-', in '0'..'9' -> parseNumber()
        else -> error("Unexpected char '$ch' at $pos")
      }
    }

    private fun skipWs() {
      while (pos < src.length && src[pos].isWhitespace()) pos++
    }

    private fun parseObject(): Map<String, Any?> {
      pos++ // '{'
      val map = LinkedHashMap<String, Any?>()
      skipWs()
      if (pos < src.length && src[pos] == '}') { pos++; return map }
      while (pos < src.length) {
        skipWs()
        val key = parseString()
        skipWs()
        require(src[pos] == ':')
        pos++
        val value = parseValue()
        map[key] = value
        skipWs()
        when (src[pos]) {
          ',' -> pos++
          '}' -> { pos++; return map }
          else -> error("Expected ',' or '}' at $pos")
        }
      }
      error("Unterminated object")
    }

    private fun parseArray(): List<Any?> {
      pos++ // '['
      val list = ArrayList<Any?>()
      skipWs()
      if (pos < src.length && src[pos] == ']') { pos++; return list }
      while (pos < src.length) {
        list.add(parseValue())
        skipWs()
        when (src[pos]) {
          ',' -> pos++
          ']' -> { pos++; return list }
          else -> error("Expected ',' or ']' at $pos")
        }
      }
      error("Unterminated array")
    }

    private fun parseString(): String {
      pos++ // '"'
      val sb = StringBuilder()
      while (pos < src.length) {
        val ch = src[pos++]
        if (ch == '"') return sb.toString()
        if (ch == '\\') {
          val esc = src[pos++]
          when (esc) {
            '"', '\\', '/' -> sb.append(esc)
            'b' -> sb.append('\b')
            'f' -> sb.append('\u000C')
            'n' -> sb.append('\n')
            'r' -> sb.append('\r')
            't' -> sb.append('\t')
            'u' -> {
              val hex = src.substring(pos, pos + 4)
              sb.append(hex.toInt(16).toChar())
              pos += 4
            }
            else -> sb.append(esc)
          }
        } else {
          sb.append(ch)
        }
      }
      error("Unterminated string")
    }

    private fun parseNumber(): Number {
      val start = pos
      if (src[pos] == '-') pos++
      while (pos < src.length && (src[pos].isDigit() || src[pos] == '.' || src[pos] == 'e' || src[pos] == 'E' || src[pos] == '+' || src[pos] == '-')) {
        pos++
      }
      val numStr = src.substring(start, pos)
      return if (numStr.contains('.') || numStr.contains('e') || numStr.contains('E')) numStr.toDouble() else numStr.toInt()
    }
  }

  @Test
  fun addition_isCorrect() {
    assertEquals(4, 2 + 2)
  }

  @Test
  fun verifyOfflineQuranJsonAssetIntegrity() {
    val file = File("src/main/assets/quran_full_offline.json")
    assertTrue("Offline Quran JSON asset must exist", file.exists())
    val content = file.readText(Charsets.UTF_8)
    assertTrue(content.contains("الفاتحة"))
    assertTrue(content.contains("البقرة"))
    assertTrue(content.contains("الناس"))
    assertEquals(114, Regex("\"num\":").findAll(content).count())
    assertEquals(6236, Regex("\"tf\":").findAll(content).count())
  }

  @Test
  fun verifyAll604Pages_buildMushafGroupAnnotatedTextAndPlaceholders() {
    val file = File("src/main/assets/quran_full_offline.json")
    @Suppress("UNCHECKED_CAST")
    val surahs = SimpleJsonParser(file.readText(Charsets.UTF_8)).parseValue() as List<Map<String, Any?>>
    assertEquals(114, surahs.size)

    val pages = HashMap<Int, MutableList<OfflineVerse>>()
    var totalAyahs = 0
    for (s in surahs) {
      val sNum = (s["num"] as Number).toInt()
      val sNameAr = s["ar"] as String
      val sNameEn = s["en"] as String
      val rev = s["rev"] as String
      @Suppress("UNCHECKED_CAST")
      val ayahs = s["v"] as List<Map<String, Any?>>
      for (a in ayahs) {
        val page = (a["p"] as Number).toInt()
        val verse = OfflineVerse(
          surahNumber = sNum,
          surahNameAr = sNameAr,
          surahNameEn = sNameEn,
          revelationPlaceAr = rev,
          ayahNumber = (a["n"] as Number).toInt(),
          textAr = a["ar"] as String,
          textEn = a["en"] as String,
          tafsirMuyassar = a["tf"] as String,
          juz = (a["j"] as Number).toInt(),
          page = page,
          isSajda = a["s"] as Boolean,
          normalizedTextAr = a["ar"] as String
        )
        pages.getOrPut(page) { mutableListOf() }.add(verse)
        totalAyahs++
      }
    }
    assertEquals(6236, totalAyahs)
    assertEquals(604, pages.size)

    var sajdahMarksCount = 0
    var rubMarksCount = 0
    for (page in 1..604) {
      val verses = pages[page] ?: error("Missing page $page")
      assertTrue("Page $page must not be empty", verses.isNotEmpty())

      val groups = mutableListOf<List<OfflineVerse>>()
      var cur = mutableListOf<OfflineVerse>()
      for (v in verses) {
        if (cur.isEmpty() || cur.last().surahNumber == v.surahNumber) {
          cur.add(v)
        } else {
          groups.add(cur)
          cur = mutableListOf(v)
        }
      }
      if (cur.isNotEmpty()) groups.add(cur)

      for (group in groups) {
        val annotated = buildMushafGroupAnnotatedText(
          groupVerses = group,
          fontSizeSp = 22f,
          textColor = Color.Black,
          divineNameColor = Color.Red,
          waqfMarkColor = Color(0xFF047857),
          isNightMode = false,
          includeInteractiveAnnotations = true
        )
        assertTrue("Page $page annotated text must be non-empty", annotated.text.isNotEmpty())
        assertFalse("Page $page must never emit raw U+06DD", annotated.text.contains('\u06DD'))

        val inlineAnnotations = annotated.getStringAnnotations(
          "androidx.compose.foundation.text.inlineContent",
          0,
          annotated.length
        )
        val placeholders = extractInlinePlaceholdersForFont(annotated, 22f)
        assertEquals(
          "Page $page placeholder count mismatch",
          inlineAnnotations.size,
          placeholders.size
        )
        sajdahMarksCount += inlineAnnotations.count { it.item == "SAJDAH_MARK" }
        rubMarksCount += inlineAnnotations.count { it.item.startsWith("RUB_STAR") }

        for (v in group) {
          val expectedRosette = mushafAyahRosetteGlyph(v.ayahNumber)
          assertTrue(
            "Page $page verse ${v.surahNumber}:${v.ayahNumber} missing rosette",
            annotated.text.contains(expectedRosette)
          )
        }
      }
    }

    assertEquals("All 15 Quran Sajdah marks must be preserved", 15, sajdahMarksCount)
    assertTrue("Rub marks across 604 pages must be present", rubMarksCount > 150)
  }

  @Test
  fun verifyMushafAyahRosetteGlyphMapping() {
    assertEquals("\uFC00", mushafAyahRosetteGlyph(1))
    assertEquals("\uFC0A", mushafAyahRosetteGlyph(11))
    assertEquals("\uFD1D", mushafAyahRosetteGlyph(286))
    for (ayah in 1..286) {
      val glyph = mushafAyahRosetteGlyph(ayah)
      assertEquals(1, glyph.length)
      assertFalse(glyph.contains('\u06DD'))
    }
  }

  @Test
  fun verifyGitHubVersionComparison() {
    assertTrue(com.example.update.GitHubAppUpdateManager.compareVersionNames("v1.0.25", "1.0.24") > 0)
    assertEquals(0, com.example.update.GitHubAppUpdateManager.compareVersionNames("v1.0.24", "1.0.24"))
    assertTrue(com.example.update.GitHubAppUpdateManager.compareVersionNames("1.0.23", "1.0.24") < 0)
  }

  @Test
  fun verifyUthmaniFontNormalizationFixesDottedCircleAndNonJoiningTatweel() {
    val hud41 = com.example.data.OfflineQuranDatabase.normalizeUthmaniTextForKfgqpcFont("مَجۡرٜىٰهَا")
    assertFalse("U+065C dotted circle must be replaced", hud41.contains('\u065C'))
    assertTrue("U+06EA imalah diamond must be used", hud41.contains('\u06EA'))

    val hud114 = com.example.data.OfflineQuranDatabase.normalizeUthmaniTextForKfgqpcFont("لِلذَّـٰكِرِينَ")
    assertFalse("Disconnected tatweel after ذ must be stripped", hud114.contains('\u0640'))
    assertEquals("لِلذَّٰكِرِينَ", hud114)

    val yusuf20 = com.example.data.OfflineQuranDatabase.normalizeUthmaniTextForKfgqpcFont("ٱلزَّـٰهِدِينَ")
    assertFalse("Disconnected tatweel after ز must be stripped", yusuf20.contains('\u0640'))
    assertEquals("ٱلزَّٰهِدِينَ", yusuf20)

    val israeel = com.example.data.OfflineQuranDatabase.normalizeUthmaniTextForKfgqpcFont("إِسۡرَـٰٓءِيلَ")
    assertFalse("Disconnected tatweel after ر must be stripped", israeel.contains('\u0640'))

    // Joined medial tatweel carriers after connecting letters must stay intact
    val ulaika = com.example.data.OfflineQuranDatabase.normalizeUthmaniTextForKfgqpcFont("أُوْلَـٰٓئِكَ")
    assertTrue("Joined tatweel after ل must be preserved", ulaika.contains('\u0640'))
    val yaAdam = com.example.data.OfflineQuranDatabase.normalizeUthmaniTextForKfgqpcFont("يَـٰٓـَٔادَمُ")
    assertEquals(2, yaAdam.count { it == '\u0640' })
  }

  @Test
  fun verifyNightModeAyahNumbersAreWhite() {
    val verse = OfflineVerse(
      surahNumber = 11,
      surahNameAr = "هود",
      surahNameEn = "Hud",
      revelationPlaceAr = "مكية",
      ayahNumber = 12,
      textAr = "فَلَعَلَّكَ تَارِكُۢ بَعۡضَ مَا يُوحَىٰٓ إِلَيۡكَ",
      textEn = "",
      tafsirMuyassar = "",
      juz = 12,
      page = 222,
      isSajda = false,
      normalizedTextAr = "فلعلك تارك بعض ما يوحى اليك"
    )
    val annotated = buildMushafGroupAnnotatedText(
      groupVerses = listOf(verse),
      fontSizeSp = 22f,
      textColor = Color.White,
      divineNameColor = Color(0xFFFF5A6E),
      waqfMarkColor = Color(0xFF2DD4BF),
      isNightMode = true,
      bookmarkedSurah = "هود",
      bookmarkedAyah = 12,
      includeInteractiveAnnotations = true
    )
    val rosetteChar = mushafAyahRosetteGlyph(12)
    val rosetteIdx = annotated.text.indexOf(rosetteChar)
    assertTrue(rosetteIdx >= 0)
    val whiteSpans = annotated.spanStyles.filter {
      it.start <= rosetteIdx && it.end > rosetteIdx && it.item.color == Color.White
    }
    assertTrue("Night mode ayah rosette number must render in Color.White", whiteSpans.isNotEmpty())
  }
}
