package ir.morvarid.desk.core

import ir.morvarid.desk.data.db.AreaEntity

/**
 * Decides whether a scraped ad truly belongs to a watched project.
 *
 * The office watches *buildings*, not districts: «رونیکا پالاس نگین پیروزی» must not
 * swallow every ready unit in پیروزی. Each area therefore carries up to two
 * must-match groups (project name + locality) and an optional "ready only" gate, and an
 * ad joins the project only when **every** group it defines appears in the text.
 *
 * Ads that match most — but not all — groups come back as [Verdict.NEAR] with a Persian
 * reason, so the consultant can see what was skipped and widen a rule deliberately
 * instead of silently receiving the wrong files.
 */
object AreaRule {

    enum class Verdict { STRICT, NEAR, MISS }

    data class Outcome(
        val area: AreaEntity?,
        val verdict: Verdict,
        val reason: String,
        val score: Int
    ) {
        /** Only a strict match may claim the listing. */
        val areaId: Long? get() = if (verdict == Verdict.STRICT) area?.id else null
        val areaName: String get() = if (verdict == Verdict.STRICT) area?.name ?: "" else ""
    }

    private val miss = Outcome(null, Verdict.MISS, "", 0)

    /** `"a|b|c"` or `"a، b"` → list of accepted spellings of one group. */
    fun variants(spec: String?): List<String> =
        spec?.split('|', '\n', '،', ',')?.map { it.trim() }?.filter { it.length >= 2 } ?: emptyList()

    /** `"a|b"` → the text used as the search query and shown in the UI. */
    fun headline(spec: String?): String = variants(spec).firstOrNull() ?: ""

    /** Longest spelling first, so the most specific variant scores highest. */
    private fun ranked(spec: String?): List<String> = variants(spec).sortedByDescending { it.length }

    private fun hit(candidates: List<String>, folded: String, squashed: String): Pair<String, Boolean> {
        for (v in candidates) {
            val f = foldSafe(v)
            if (f.length < 2) continue
            if (folded.contains(f)) return f to true
            if (f.contains(' ') && squashed.contains(f.replace(" ", ""))) return f to true
        }
        return "" to false
    }

    private fun foldSafe(v: String): String = TextNorm.fold(v)

    fun evaluate(area: AreaEntity, rawText: String): Outcome {
        val folded = TextNorm.fold(rawText)
        val squashed = TextNorm.squashed(rawText)
        if (folded.isEmpty()) return miss.copy(area = area)

        val projectVars = ranked(area.project)
        val localityVars = ranked(area.locality)
        val softVars = TextNorm.keywordsFromJson(area.keywords).sortedByDescending { it.length }
        val readyOk = !area.onlyReady || TextNorm.isReadyText(rawText)

        // A hand-added rule with no must-groups means "any of these keywords", which is
        // still a legitimate free-text filter, so it counts as strict on its own terms.
        if (projectVars.isEmpty() && localityVars.isEmpty()) {
            val (kw, found) = hit(softVars, folded, squashed)
            return when {
                found && readyOk -> Outcome(area, Verdict.STRICT, kw, 3 + kw.length / 4)
                found -> Outcome(area, Verdict.NEAR, "آمادهٔ تحویل نبود", 1)
                else -> miss.copy(area = area)
            }
        }

        val (pHit, pOk) = hit(projectVars, folded, squashed)
        val (lHit, lOk) = hit(localityVars, folded, squashed)
        val (kHit, kOk) = hit(softVars, folded, squashed)

        var score = 0
        if (pOk) score += 5 + pHit.length / 4      // the building name is the strongest signal
        if (lOk) score += 3 + lHit.length / 4
        if (kOk) score += if (kHit.length >= 5) 2 else 1

        val expected = (if (projectVars.isNotEmpty()) 1 else 0) +
            (if (localityVars.isNotEmpty()) 1 else 0) +
            (if (area.onlyReady) 1 else 0)
        val found = (if (pOk) 1 else 0) + (if (lOk) 1 else 0) + (if (area.onlyReady && readyOk) 1 else 0)

        return when {
            found == expected -> Outcome(area, Verdict.STRICT, pHit.ifBlank { lHit }, score)
            found == 0 -> miss.copy(area = area)
            else -> Outcome(area, Verdict.NEAR, reason(area, pOk, lOk, readyOk), score)
        }
    }

    private fun reason(area: AreaEntity, pOk: Boolean, lOk: Boolean, readyOk: Boolean): String = when {
        area.project.isNotBlank() && !pOk ->
            "نام پروژه («${headline(area.project)}» و املا) در آگهی نبود"
        area.locality.isNotBlank() && !lOk ->
            "محله با «${headline(area.locality)}» نمی‌خواند"
        area.onlyReady && !readyOk ->
            "پیش‌فروش بود، نه آمادهٔ تحویل"
        else -> "تطبیق کامل نبود"
    }

    /**
     * Best area for a text. A strict match always beats a near miss; among strict matches
     * the higher score wins (more groups and longer matched spellings), and `sortOrder`
     * breaks ties so a specific project outranks a generic zone rule.
     */
    fun best(areas: List<AreaEntity>, rawText: String): Outcome {
        var strict: Outcome? = null
        var near: Outcome? = null
        for (area in areas) {
            when (val o = evaluate(area, rawText)) {
                Verdict.STRICT -> o.also { v ->
                    val cur = strict
                    if (cur == null || v.score > cur.score ||
                        (v.score == cur.score && v.area!!.sortOrder <= cur.area!!.sortOrder)
                    ) strict = v
                }
                Verdict.NEAR -> o.also { v ->
                    val cur = near
                    if (cur == null || v.score > cur.score) near = v
                }
                Verdict.MISS -> Unit
            }
        }
        return strict ?: near ?: miss
    }

    /** One-line description of a rule, shown on the area card. */
    fun explain(area: AreaEntity): String {
        val parts = mutableListOf<String>()
        if (area.project.isNotBlank()) parts += "پروژه: ${headline(area.project)}"
        if (area.locality.isNotBlank()) parts += "محله: ${headline(area.locality)}"
        if (area.onlyReady) parts += "فقط آمادهٔ تحویل"
        if (parts.isEmpty()) {
            val kws = TextNorm.keywordsFromJson(area.keywords)
            parts += if (kws.isEmpty()) "هر کلیدواژهٔ لیست" else "کلیدواژه: ${kws.take(2).joinToString(" / ")}"
        }
        return parts.joinToString("  ·  ")
    }
}
