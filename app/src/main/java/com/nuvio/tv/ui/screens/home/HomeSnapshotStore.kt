package com.nuvio.tv.ui.screens.home

import android.content.Context
import com.nuvio.tv.domain.model.CatalogRow
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.PosterShape
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Last-good home catalogs persisted to disk so a cold start without a
 * network still shows what was already loaded (posters come from Coil's
 * disk cache). One file per profile.
 */
internal data class HomeSnapshot(
    val rows: List<CatalogRow>,
    val heroItems: List<MetaPreview>,
    /** TMDB collection rows; only the TV build stores them. */
    val tmdbRows: List<CatalogRow> = emptyList()
)

private const val HOME_SNAPSHOT_MAX_ROWS = 40
private const val HOME_SNAPSHOT_MAX_ITEMS = 40

@Synchronized
internal fun saveHomeSnapshot(
    context: Context,
    profileId: Int,
    rows: List<CatalogRow>,
    heroItems: List<MetaPreview>,
    tmdbRows: List<CatalogRow> = emptyList()
) {
    val root = JSONObject()
    root.put("v", 1)
    root.put("rows", rows.toSnapshotRows())
    root.put("tmdb", tmdbRows.toSnapshotRows())
    val hero = JSONArray()
    heroItems.take(HOME_SNAPSHOT_MAX_ITEMS).forEach { hero.put(it.toSnapshotJson()) }
    root.put("hero", hero)
    // Written beside the old file first, so closing the app mid-write cannot damage it.
    val target = snapshotFile(context, profileId)
    val pending = File(target.path + ".tmp")
    pending.writeText(root.toString())
    if (!pending.renameTo(target)) pending.delete()
}

private fun List<CatalogRow>.toSnapshotRows(): JSONArray {
    val rowsArray = JSONArray()
    filter { it.items.isNotEmpty() }
        .take(HOME_SNAPSHOT_MAX_ROWS)
        .forEach { row ->
            val rowObj = JSONObject()
            rowObj.put("addonId", row.addonId)
            rowObj.put("addonName", row.addonName)
            rowObj.put("addonBaseUrl", row.addonBaseUrl)
            rowObj.put("catalogId", row.catalogId)
            rowObj.put("catalogName", row.catalogName)
            rowObj.put("type", row.apiType)
            val items = JSONArray()
            row.items.take(HOME_SNAPSHOT_MAX_ITEMS).forEach { items.put(it.toSnapshotJson()) }
            rowObj.put("items", items)
            rowsArray.put(rowObj)
        }
    return rowsArray
}

internal fun loadHomeSnapshot(context: Context, profileId: Int): HomeSnapshot? {
    val file = snapshotFile(context, profileId)
    if (!file.exists()) return null
    val text = runCatching { file.readText() }.getOrNull()?.takeIf { it.isNotBlank() } ?: return null
    val root = runCatching { JSONObject(text) }.getOrNull() ?: return null
    val rowsArray = root.optJSONArray("rows") ?: return null
    val rows = rowsArray.toSnapshotCatalogRows()
    val tmdbRows = root.optJSONArray("tmdb")?.toSnapshotCatalogRows().orEmpty()
    if (rows.isEmpty() && tmdbRows.isEmpty()) return null
    val heroItems = buildList {
        val heroArray = root.optJSONArray("hero")
        if (heroArray != null) {
            for (i in 0 until heroArray.length()) {
                heroArray.optJSONObject(i)?.toSnapshotMetaPreview()?.let { add(it) }
            }
        }
    }
    return HomeSnapshot(rows, heroItems, tmdbRows)
}

private fun JSONArray.toSnapshotCatalogRows(): List<CatalogRow> {
    val rowsArray = this
    return buildList {
        for (i in 0 until rowsArray.length()) {
            val rowObj = rowsArray.optJSONObject(i) ?: continue
            val itemsArray = rowObj.optJSONArray("items") ?: continue
            val items = buildList {
                for (j in 0 until itemsArray.length()) {
                    itemsArray.optJSONObject(j)?.toSnapshotMetaPreview()?.let { add(it) }
                }
            }
            if (items.isEmpty()) continue
            val rawType = rowObj.optString("type")
            add(
                CatalogRow(
                    addonId = rowObj.optString("addonId"),
                    addonName = rowObj.optString("addonName"),
                    addonBaseUrl = rowObj.optString("addonBaseUrl"),
                    catalogId = rowObj.optString("catalogId"),
                    catalogName = rowObj.optString("catalogName"),
                    type = ContentType.fromString(rawType),
                    rawType = rawType,
                    items = items,
                    hasMore = false
                )
            )
        }
    }
}

private fun snapshotFile(context: Context, profileId: Int): File =
    File(context.filesDir, "home_snapshot_$profileId.json")

private fun MetaPreview.toSnapshotJson(): JSONObject {
    val obj = JSONObject()
    obj.put("id", id)
    obj.put("rawType", rawType)
    obj.put("name", name)
    poster?.let { obj.put("poster", it) }
    obj.put("posterShape", posterShape.name.lowercase())
    background?.let { obj.put("background", it) }
    logo?.let { obj.put("logo", it) }
    description?.let { obj.put("description", it) }
    releaseInfo?.let { obj.put("releaseInfo", it) }
    imdbRating?.let { obj.put("imdbRating", it.toDouble()) }
    obj.put("genres", JSONArray(genres))
    runtime?.let { obj.put("runtime", it) }
    status?.let { obj.put("status", it) }
    ageRating?.let { obj.put("ageRating", it) }
    language?.let { obj.put("language", it) }
    released?.let { obj.put("released", it) }
    country?.let { obj.put("country", it) }
    imdbId?.let { obj.put("imdbId", it) }
    slug?.let { obj.put("slug", it) }
    landscapePoster?.let { obj.put("landscapePoster", it) }
    rawPosterUrl?.let { obj.put("rawPosterUrl", it) }
    return obj
}

private fun JSONObject.toSnapshotMetaPreview(): MetaPreview? {
    val id = optString("id").takeIf { it.isNotBlank() } ?: return null
    val rawType = optString("rawType")
    val genresArray = optJSONArray("genres")
    val genres = buildList {
        if (genresArray != null) {
            for (i in 0 until genresArray.length()) {
                genresArray.optString(i).takeIf { it.isNotBlank() }?.let { add(it) }
            }
        }
    }
    return MetaPreview(
        id = id,
        type = ContentType.fromString(rawType),
        rawType = rawType,
        name = optString("name"),
        poster = optString("poster").takeIf { it.isNotBlank() },
        posterShape = PosterShape.fromString(optString("posterShape")),
        background = optString("background").takeIf { it.isNotBlank() },
        logo = optString("logo").takeIf { it.isNotBlank() },
        description = optString("description").takeIf { it.isNotBlank() },
        releaseInfo = optString("releaseInfo").takeIf { it.isNotBlank() },
        imdbRating = if (has("imdbRating") && !isNull("imdbRating")) {
            optDouble("imdbRating").toFloat()
        } else {
            null
        },
        genres = genres,
        runtime = optString("runtime").takeIf { it.isNotBlank() },
        status = optString("status").takeIf { it.isNotBlank() },
        ageRating = optString("ageRating").takeIf { it.isNotBlank() },
        language = optString("language").takeIf { it.isNotBlank() },
        released = optString("released").takeIf { it.isNotBlank() },
        country = optString("country").takeIf { it.isNotBlank() },
        imdbId = optString("imdbId").takeIf { it.isNotBlank() },
        slug = optString("slug").takeIf { it.isNotBlank() },
        landscapePoster = optString("landscapePoster").takeIf { it.isNotBlank() },
        rawPosterUrl = optString("rawPosterUrl").takeIf { it.isNotBlank() }
    )
}
