package com.oldschool.engine

data class AutoEqEntry(val name: String, val path: String, val source: String, val rig: String = "")

data class AutoEqProfile(val name: String, val preampDb: Double, val bands: List<EqBand>)

data class SearchResult(val items: List<AutoEqEntry>, val total: Int)

object AutoEq {
    const val INDEX_URL = "https://raw.githubusercontent.com/jaakkopasanen/AutoEq/master/results/INDEX.md"
    private const val RESULTS_URL = "https://raw.githubusercontent.com/jaakkopasanen/AutoEq/master/results/"

    fun parseIndex(text: String): List<AutoEqEntry> {
        val out = ArrayList<AutoEqEntry>()
        for (raw in text.lineSequence()) {
            val line = raw.trim()
            if (!line.startsWith("- [")) continue
            val close = line.indexOf("](", 3)
            if (close < 0) continue
            val name = line.substring(3, close)
            val byIdx = line.indexOf(" by ", close + 2)
            var target = if (byIdx > 0) line.substring(close + 2, byIdx).trim() else line.substring(close + 2).trim()
            if (target.endsWith(")")) target = target.substring(0, target.length - 1)
            val path = target.removePrefix("./")
            if (path.isEmpty() || !path.contains('/')) continue
            var source = ""
            var rig = ""
            if (byIdx > 0) {
                val tail = line.substring(byIdx + 4).trim()
                val onIdx = tail.indexOf(" on ")
                if (onIdx >= 0) {
                    source = tail.substring(0, onIdx).trim()
                    rig = tail.substring(onIdx + 4).trim()
                } else {
                    source = tail
                }
            }
            out.add(AutoEqEntry(name, path, source, rig))
        }
        return out
    }

    fun search(entries: List<AutoEqEntry>, query: String, limit: Int = 30): List<AutoEqEntry> = searchResult(entries, query, limit).items

    fun searchResult(entries: List<AutoEqEntry>, query: String, limit: Int = 30): SearchResult {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return SearchResult(emptyList(), 0)
        val tokens = q.split(' ').filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return SearchResult(emptyList(), 0)
        val scored = ArrayList<Pair<Int, AutoEqEntry>>()
        for (e in entries) {
            val name = e.name.lowercase()
            val hay = name + " " + e.source.lowercase() + " " + e.rig.lowercase()
            var ok = true
            var score = 0
            for (t in tokens) {
                val idx = hay.indexOf(t)
                if (idx < 0) {
                    ok = false
                    break
                }
                score += idx
            }
            if (!ok) continue
            if (name.startsWith(q)) score -= 2000
            else if (name.contains(q)) score -= 1000
            score += name.length / 4
            scored.add(score to e)
        }
        scored.sortWith(compareBy({ it.first }, { it.second.name.lowercase() }, { it.second.source.lowercase() }))
        return SearchResult(scored.take(limit).map { it.second }, scored.size)
    }

    fun fileUrl(entry: AutoEqEntry): String {
        val encodedName = entry.path.substringAfterLast('/')
        return RESULTS_URL + entry.path + "/" + encodedName + "%20ParametricEQ.txt"
    }

    fun parseProfile(name: String, text: String): AutoEqProfile? {
        var preamp = 0.0
        val bands = ArrayList<EqBand>()
        for (raw in text.removePrefix("\uFEFF").lineSequence()) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            if (line.startsWith("Preamp:")) {
                val v = line.removePrefix("Preamp:").trim().removeSuffix("dB").trim().toDoubleOrNull()
                if (v == null || !v.isFinite()) return null
                preamp = v
                continue
            }
            if (!line.startsWith("Filter")) continue
            val tokens = line.split(Regex("\\s+"))
            val onIdx = tokens.indexOf("ON")
            if (onIdx < 0 || onIdx + 1 >= tokens.size) continue
            val type = when (tokens[onIdx + 1].uppercase()) {
                "PK", "PEAKING" -> BandType.PEAKING
                "LSC", "LS", "LOW_SHELF" -> BandType.LOW_SHELF
                "HSC", "HS", "HIGH_SHELF" -> BandType.HIGH_SHELF
                else -> null
            } ?: continue
            val fcIdx = tokens.indexOf("Fc")
            if (fcIdx < 0 || fcIdx + 1 >= tokens.size) continue
            val fc = tokens[fcIdx + 1].toDoubleOrNull() ?: continue
            if (!fc.isFinite() || fc <= 0.0) continue
            var gain = 0.0
            val gainIdx = tokens.indexOf("Gain")
            if (gainIdx >= 0) {
                if (gainIdx + 1 >= tokens.size) continue
                val g = tokens[gainIdx + 1].toDoubleOrNull() ?: continue
                if (!g.isFinite()) continue
                gain = g
            }
            var q = 0.7071
            val qIdx = tokens.indexOf("Q")
            if (qIdx >= 0 && qIdx + 1 < tokens.size) {
                val qv = tokens[qIdx + 1].toDoubleOrNull()
                if (qv != null && qv.isFinite() && qv > 0.0) q = qv
            }
            bands.add(EqBand(type, fc, gain, q))
        }
        if (bands.isEmpty()) return null
        return AutoEqProfile(name, preamp, bands)
    }
}
