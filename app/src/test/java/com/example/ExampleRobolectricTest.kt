package com.example

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class ExampleRobolectricTest {

  @Test
  fun `read app name from strings resource`() {
    val candidates = listOf(
      File("src/main/res/values/strings.xml"),
      File("app/src/main/res/values/strings.xml")
    )
    val stringsFile = candidates.firstOrNull { it.exists() }
    assertTrue("strings.xml should exist in project resources", stringsFile != null)

    val doc = DocumentBuilderFactory.newInstance()
      .newDocumentBuilder()
      .parse(stringsFile!!)
    val nodes = doc.getElementsByTagName("string")
    var appName: String? = null
    for (i in 0 until nodes.length) {
      val node = nodes.item(i)
      val nameAttr = node.attributes?.getNamedItem("name")?.nodeValue
      if (nameAttr == "app_name") {
        appName = node.textContent
        break
      }
    }
    assertEquals("VoxNote", appName)
  }
}
