package no.mummi.samling.data

/** A set of catalog entries the user can make progress on: a named series or a decade. */
data class ProgressGroup(
    val kind: Kind,
    /** Series name, or the decade's first year as text (e.g. "1990"). */
    val label: String,
    val entries: List<CatalogEntry>,
    val ownedIds: Set<String>,
) {
    enum class Kind { Series, Decade }

    val total: Int get() = entries.size
    val ownedCount: Int get() = entries.count { it.id in ownedIds }
    val missing: List<CatalogEntry> get() = entries.filter { it.id !in ownedIds }
    val progress: Float get() = if (total == 0) 0f else ownedCount.toFloat() / total
}

/** Named series first, then decades in order. Entries without a year only count towards series. */
fun buildGroups(catalog: Catalog, ownedIds: Set<String>): List<ProgressGroup> {
    // Progress is about the mugs; plates, bowls and mini mugs in the catalog do not count towards a series.
    val mugs = catalog.entries.filter { it.category == Category.Kopp && !it.custom }
    val series = mugs.filter { it.series != null }
        .groupBy { it.series!! }
        .map { (name, list) -> ProgressGroup(ProgressGroup.Kind.Series, name, list, ownedIds) }
        .sortedBy { it.label }
    val decades = mugs.filter { it.year != null }
        .groupBy { it.year!! / 10 * 10 }
        .toSortedMap()
        .map { (decade, list) -> ProgressGroup(ProgressGroup.Kind.Decade, decade.toString(), list, ownedIds) }
    return series + decades
}
