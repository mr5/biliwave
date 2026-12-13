package dev.frost819.newbv.app.data

import dev.frost819.newbv.biliapi.entity.FavoriteFolderMetadata

internal data class FavoriteSelection(
    val selected: Set<Long>,
    val added: List<Long>,
    val removed: List<Long>,
) {
    val unchanged: Boolean get() = added.isEmpty() && removed.isEmpty()

    fun applyTo(folders: List<FavoriteFolderMetadata>): List<FavoriteFolderMetadata> =
        folders.map { it.copy(videoInThisFav = it.id in selected) }
}

internal fun favoriteSelection(
    folders: List<FavoriteFolderMetadata>,
    current: Set<Long>,
    requested: List<Long>,
): FavoriteSelection? {
    val available = folders.mapTo(mutableSetOf()) { it.id }
    val selected = requested.toSet()
    if (!available.containsAll(selected) || !available.containsAll(current)) return null
    return FavoriteSelection(selected, (selected - current).toList(), (current - selected).toList())
}
