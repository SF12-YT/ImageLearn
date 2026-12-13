package com.sf12.imagelearn.recognition

import org.json.JSONObject

/** Byte-level BPE tokenizer for the MobileCLIP2 CLIP vocabulary. */
internal class ClipBpeTokenizer(vocabJson: String, mergesText: String) {
    private val vocab = JSONObject(vocabJson)
    private val merges = mergesText.lineSequence().drop(1).filter { it.isNotBlank() }
        .mapIndexed { index, line -> line.trim().split(Regex("\\s+")).let { (it[0] to it[1]) to index } }.toMap()
    private val byteEncoder = buildByteEncoder()
    private val tokenPattern = Regex(
        "'s|'t|'re|'ve|'m|'ll|'d|[^\\s\\p{L}\\p{N}]?\\p{L}+|\\p{N}| ?[^\\s\\p{L}\\p{N}]+|\\s+(?!\\S)|\\s+",
        RegexOption.IGNORE_CASE
    )
    private val startId = vocab.getInt("<|startoftext|>")
    private val endId = vocab.getInt("<|endoftext|>")

    fun encode(text: String): LongArray {
        val ids = ArrayList<Long>(77)
        ids += startId.toLong()
        tokenPattern.findAll(text.lowercase()).forEach { match ->
            val encoded = buildString {
                match.value.toByteArray(Charsets.UTF_8).forEach { append(byteEncoder[it.toInt() and 255]) }
            }
            bpe(encoded).forEach { if (vocab.has(it)) ids += vocab.getLong(it) }
        }
        ids += endId.toLong()
        return LongArray(77).also { output ->
            for (i in 0 until minOf(ids.size, 77)) output[i] = ids[i]
        }
    }

    private fun bpe(token: String): List<String> {
        if (token.isEmpty()) return emptyList()
        val pieces = token.map { it.toString() }.toMutableList()
        pieces[pieces.lastIndex] = pieces.last() + "</w>"
        while (pieces.size > 1) {
            var best = -1
            var rank = Int.MAX_VALUE
            for (i in 0 until pieces.lastIndex) {
                val candidate = merges[pieces[i] to pieces[i + 1]] ?: continue
                if (candidate < rank) { rank = candidate; best = i }
            }
            if (best < 0) break
            pieces[best] += pieces[best + 1]
            pieces.removeAt(best + 1)
        }
        return pieces
    }

    private fun buildByteEncoder(): Array<String> {
        val visible = (33..126).toList() + (161..172).toList() + (174..255).toList()
        val all = visible.toMutableList()
        for (byte in 0..255) if (byte !in visible) all += byte
        return Array(256) { byte ->
            val index = all.indexOf(byte)
            val codePoint = if (index < visible.size) byte else 256 + index - visible.size
            String(Character.toChars(codePoint))
        }
    }
}
