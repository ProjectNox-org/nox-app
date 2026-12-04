package eu.kanade.tachiyomi.data.backup.universal

import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.ByteArrayInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Pure-Kotlin reader for Apple `bplist00` binary plists and basic XML plists (used by Aidoku `.aib`).
 */
object BinaryPlistParser {

    fun isBinaryPlist(bytes: ByteArray): Boolean {
        return bytes.size >= 40 &&
            bytes[0] == 'b'.code.toByte() &&
            bytes[1] == 'p'.code.toByte() &&
            bytes[2] == 'l'.code.toByte() &&
            bytes[3] == 'i'.code.toByte() &&
            bytes[4] == 's'.code.toByte() &&
            bytes[5] == 't'.code.toByte()
    }

    fun isXmlPlist(bytes: ByteArray): Boolean {
        val head = bytes.copyOfRange(0, minOf(bytes.size, 512)).decodeToString()
        return head.contains("<plist", ignoreCase = true)
    }

    fun parse(bytes: ByteArray): Any? {
        return when {
            isBinaryPlist(bytes) -> parseBinary(bytes)
            isXmlPlist(bytes) -> parseXml(bytes)
            else -> throw IllegalArgumentException("Unsupported plist header")
        }
    }

    private fun parseBinary(bytes: ByteArray): Any? {
        val trailerOffset = bytes.size - 32
        val bb = ByteBuffer.wrap(bytes, trailerOffset, 32).order(ByteOrder.BIG_ENDIAN)
        bb.position(trailerOffset + 6)
        val offsetIntSize = bb.get().toInt() and 0xFF
        val objectRefSize = bb.get().toInt() and 0xFF
        val numObjects = bb.getLong().toInt()
        val topObject = bb.getLong().toInt()
        val offsetTableOffset = bb.getLong().toInt()

        if (numObjects <= 0 || offsetIntSize !in 1..8 || objectRefSize !in 1..8) {
            throw IllegalArgumentException("Invalid bplist trailer")
        }
        val offsets = IntArray(numObjects) { idx ->
            readSizedInt(bytes, offsetTableOffset + idx * offsetIntSize, offsetIntSize).toInt()
        }
        val visited = HashSet<Int>()

        fun readObject(objIndex: Int): Any? {
            if (objIndex < 0 || objIndex >= numObjects) return null
            if (!visited.add(objIndex)) return null
            try {
                var pos = offsets[objIndex]
                val marker = bytes[pos++].toInt() and 0xFF
                val objType = (marker ushr 4) and 0x0F
                val objInfo = marker and 0x0F

                fun readLength(): Pair<Int, Int> {
                    if (objInfo != 0x0F) return objInfo to pos
                    val intMarker = bytes[pos++].toInt() and 0xFF
                    val intSize = 1 shl (intMarker and 0x0F)
                    val len = readSizedInt(bytes, pos, intSize).toInt()
                    return len to (pos + intSize)
                }

                return when (objType) {
                    0x0 -> when (objInfo) {
                        0x0 -> null
                        0x8 -> false
                        0x9 -> true
                        else -> null
                    }
                    0x1 -> {
                        val size = 1 shl objInfo
                        readSizedInt(bytes, pos, size)
                    }
                    0x2 -> {
                        val size = 1 shl objInfo
                        val raw = readSizedInt(bytes, pos, size)
                        if (size == 4) java.lang.Float.intBitsToFloat(raw.toInt()).toDouble()
                        else java.lang.Double.longBitsToDouble(raw)
                    }
                    0x3 -> {
                        val bits = readSizedInt(bytes, pos, 8)
                        // Apple CFAbsoluteTime epoch is 2001-01-01T00:00:00Z (978307200s after Unix epoch)
                        ((java.lang.Double.longBitsToDouble(bits) + 978307200.0) * 1000.0).toLong()
                    }
                    0x4 -> {
                        val (len, nextPos) = readLength()
                        bytes.copyOfRange(nextPos, nextPos + len)
                    }
                    0x5 -> {
                        val (len, nextPos) = readLength()
                        String(bytes, nextPos, len, Charsets.US_ASCII)
                    }
                    0x6 -> {
                        val (charCount, nextPos) = readLength()
                        String(bytes, nextPos, charCount * 2, Charsets.UTF_16BE)
                    }
                    0xA -> {
                        val (count, nextPos) = readLength()
                        List(count) { i ->
                            val ref = readSizedInt(bytes, nextPos + i * objectRefSize, objectRefSize).toInt()
                            readObject(ref)
                        }
                    }
                    0xD -> {
                        val (count, nextPos) = readLength()
                        val map = LinkedHashMap<String, Any?>(count)
                        for (i in 0 until count) {
                            val kRef = readSizedInt(bytes, nextPos + i * objectRefSize, objectRefSize).toInt()
                            val vRef = readSizedInt(bytes, nextPos + (count + i) * objectRefSize, objectRefSize).toInt()
                            val key = readObject(kRef)?.toString() ?: continue
                            map[key] = readObject(vRef)
                        }
                        map
                    }
                    else -> null
                }
            } finally {
                visited.remove(objIndex)
            }
        }

        return readObject(topObject)
    }

    private fun readSizedInt(bytes: ByteArray, offset: Int, size: Int): Long {
        var value = 0L
        for (i in 0 until size) {
            value = (value shl 8) or (bytes[offset + i].toLong() and 0xFFL)
        }
        return value
    }

    private fun parseXml(bytes: ByteArray): Any? {
        val factory = DocumentBuilderFactory.newInstance().apply {
            setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
            setFeature("http://xml.org/sax/features/external-general-entities", false)
            setFeature("http://xml.org/sax/features/external-parameter-entities", false)
        }
        val doc = factory.newDocumentBuilder().parse(ByteArrayInputStream(bytes))
        val root = doc.documentElement
        val children = elementChildren(root)
        return children.firstOrNull()?.let(::parseXmlNode)
    }

    private fun parseXmlNode(el: Element): Any? {
        return when (el.tagName) {
            "dict" -> {
                val map = linkedMapOf<String, Any?>()
                val kids = elementChildren(el)
                var i = 0
                while (i + 1 < kids.size) {
                    if (kids[i].tagName == "key") {
                        map[kids[i].textContent.orEmpty()] = parseXmlNode(kids[i + 1])
                        i += 2
                    } else {
                        i++
                    }
                }
                map
            }
            "array" -> elementChildren(el).map(::parseXmlNode)
            "string", "date" -> el.textContent.orEmpty()
            "integer" -> el.textContent.orEmpty().trim().toLongOrNull() ?: 0L
            "real" -> el.textContent.orEmpty().trim().toDoubleOrNull() ?: 0.0
            "true" -> true
            "false" -> false
            else -> null
        }
    }

    private fun elementChildren(parent: Element): List<Element> {
        val out = mutableListOf<Element>()
        val nodes = parent.childNodes
        for (i in 0 until nodes.length) {
            val n = nodes.item(i)
            if (n.nodeType == Node.ELEMENT_NODE && n is Element) out.add(n)
        }
        return out
    }
}
