package com.canonly.app.data.importing

import org.xml.sax.Attributes
import org.xml.sax.helpers.DefaultHandler
import java.io.BufferedInputStream
import java.io.InputStream
import java.util.zip.GZIPInputStream
import javax.xml.parsers.SAXParserFactory

data class MalExportEntry(
    val malId: Int,
    val title: String,
    val totalEpisodes: Int?,
    val watchedEpisodes: Int,
    val score: Int,
    val statusRaw: String
)

object MalXmlParser {
    private const val GZIP_MAGIC_BYTE_0 = 0x1F
    private const val GZIP_MAGIC_BYTE_1 = 0x8B

    private fun tagName(localName: String?, qName: String?): String =
        (qName?.takeIf { it.isNotEmpty() } ?: localName).orEmpty().lowercase()

    fun parse(rawStream: InputStream, fileNameHint: String? = null): List<MalExportEntry> {
        val buffered = BufferedInputStream(rawStream, 8192)
        buffered.mark(4)
        val b0 = buffered.read()
        val b1 = buffered.read()
        buffered.reset()

        val isGzip = (b0 == GZIP_MAGIC_BYTE_0 && b1 == GZIP_MAGIC_BYTE_1) ||
            (fileNameHint?.endsWith(".gz", ignoreCase = true) == true && b0 == GZIP_MAGIC_BYTE_0)

        val xmlStream: InputStream = if (isGzip) {
            GZIPInputStream(buffered)
        } else {
            buffered
        }

        val factory = SAXParserFactory.newInstance().apply {
            isNamespaceAware = false
            runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
            runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
            runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
        }

        val entries = mutableListOf<MalExportEntry>()
        val parser = factory.newSAXParser()
        parser.parse(xmlStream, object : DefaultHandler() {
            private var insideAnime = false
            private var currentTag: String? = null
            private val textBuffer = StringBuilder()

            private var malId: Int = 0
            private var title: String = ""
            private var totalEpisodes: Int? = null
            private var watchedEpisodes: Int = 0
            private var score: Int = 0
            private var statusRaw: String = ""

            override fun startElement(
                uri: String?,
                localName: String?,
                qName: String?,
                attributes: Attributes?
            ) {
                val tag = tagName(localName, qName)
                if (tag == "anime") {
                    insideAnime = true
                    malId = 0
                    title = ""
                    totalEpisodes = null
                    watchedEpisodes = 0
                    score = 0
                    statusRaw = ""
                } else if (insideAnime) {
                    currentTag = tag
                    textBuffer.setLength(0)
                }
            }

            override fun characters(ch: CharArray?, start: Int, length: Int) {
                if (insideAnime && currentTag != null && ch != null && length > 0) {
                    textBuffer.append(ch, start, length)
                }
            }

            override fun endElement(uri: String?, localName: String?, qName: String?) {
                val tag = tagName(localName, qName)
                if (tag == "anime") {
                    if (malId > 0) {
                        entries += MalExportEntry(
                            malId = malId,
                            title = title.ifBlank { "Anime #$malId" },
                            totalEpisodes = totalEpisodes?.takeIf { it > 0 },
                            watchedEpisodes = watchedEpisodes.coerceAtLeast(0),
                            score = score.coerceIn(0, 10),
                            statusRaw = statusRaw
                        )
                    }
                    insideAnime = false
                    currentTag = null
                    textBuffer.setLength(0)
                } else if (insideAnime && currentTag == tag) {
                    val value = textBuffer.toString().trim()
                    when (tag) {
                        "series_animedb_id" -> malId = value.toIntOrNull() ?: 0
                        "series_title" -> title = value
                        "series_episodes" -> totalEpisodes = value.toIntOrNull()?.takeIf { it > 0 }
                        "my_watched_episodes" -> watchedEpisodes = value.toIntOrNull() ?: 0
                        "my_score" -> score = value.toIntOrNull() ?: 0
                        "my_status" -> statusRaw = value
                    }
                    currentTag = null
                    textBuffer.setLength(0)
                }
            }
        })
        return entries
    }
}
