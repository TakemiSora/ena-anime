package dev.anigui

import org.junit.Assert.*
import org.junit.Test

// Synthetic ani-cli 5.2.4 format probes. Keep out of production until live responses can be verified.
class UpstreamFormatTest {
    private fun ids(html: String): List<String> {
        require("items:[" in html && "],entityItems:" in html)
        val items = html.substringAfter("items:[").substringBefore("],entityItems:")
        if (items.isBlank()) return emptyList()
        return items.removePrefix("{").split("},{id:").mapIndexed { index, item ->
            val record = if (index == 0) item else "id:$item"
            require("external_ids:{" in record && "title:{" in record)
            Regex("id:\"([^\"]+)\"").find(record)!!.groupValues[1]
        }
    }

    @Test fun duplicateTitles() {
        val item = """external_ids:{anilist:["1"]},title:{romaji:"A"},format:"TV"}"""
        assertEquals(listOf("x","y"), ids("""items:[{id:"x",$item,{id:"y",$item],entityItems:[]"""))
        assertTrue(ids("items:[],entityItems:[]").isEmpty())
    }

    @Test(expected = IllegalArgumentException::class)
    fun blockedPageIsNotEmpty() { ids("<title>Attention Required!</title>") }

    @Test fun fractionalLabels() {
        val numbers = Regex("""(?:[,{;]number:|\.number=)(\d+(?:\.\d+)?)""")
            .findAll("{number:2},{number:1.5};a.number=1.5")
            .map { it.groupValues[1] }.distinct().sortedBy { it.toBigDecimal() }.toList()
        assertEquals(listOf("1.5","2"), numbers)
    }
}
