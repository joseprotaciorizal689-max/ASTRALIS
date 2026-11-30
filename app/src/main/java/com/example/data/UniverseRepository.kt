package com.example.data

import android.content.Context
import com.example.core.astronomy.AstronomicalAssetCatalog
import com.example.core.astronomy.AstronomicalObject
import com.example.core.astronomy.DeepSpaceCatalog
import com.example.core.astronomy.ObjectType
import com.example.core.astronomy.ProceduralUniverseGenerator
import com.example.core.math.CosmicCoord
import com.example.core.math.Quatd
import com.example.core.math.Vec3d
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/**
 * Unified offline-first astronomical repository backed by Room DB + extended JSON asset catalog + deterministic procedural generation.
 */
class UniverseRepository(
    private val db: UniverseDatabase,
    private val context: Context? = null
) {
    private val astroDao = db.astronomicalDao()
    private val bookmarkDao = db.bookmarkDao()

    private val baseCatalog: List<AstronomicalObject> by lazy {
        val assetObjects = context?.let { AstronomicalAssetCatalog.loadFromContext(it) }.orEmpty()
        (DeepSpaceCatalog.allObjects + assetObjects + ProceduralUniverseGenerator.generateDeepCosmicWeb(count = 48))
            .distinctBy { it.id }
    }

    private val dynamicProceduralCache = LinkedHashMap<String, AstronomicalObject>()

    val bookmarks: Flow<List<BookmarkEntity>> = bookmarkDao.observeBookmarks()

    companion object {
        private const val PREFS_CATALOG_META = "astralis_catalog_meta"
        private const val KEY_CATALOG_REVISION = "catalog_revision"
        private const val CURRENT_CATALOG_REVISION = 4
    }

    suspend fun ensureSeeded() = withContext(Dispatchers.IO) {
        val existingCount = astroDao.count()
        val entities = baseCatalog.map { AstronomicalEntity.fromDomain(it) }
        val prefs = context?.getSharedPreferences(PREFS_CATALOG_META, Context.MODE_PRIVATE)
        val seededRevision = prefs?.getInt(KEY_CATALOG_REVISION, 0) ?: 0
        if (existingCount < entities.size || (context != null && seededRevision < CURRENT_CATALOG_REVISION)) {
            if (context != null && seededRevision < CURRENT_CATALOG_REVISION) {
                astroDao.deleteAll()
            }
            astroDao.insertAll(entities)
            prefs?.edit()?.putInt(KEY_CATALOG_REVISION, CURRENT_CATALOG_REVISION)?.apply()
        }
    }

    suspend fun getAllCatalogSnapshot(): List<AstronomicalObject> = withContext(Dispatchers.IO) {
        val dbItems = astroDao.observeAll().first()
        if (dbItems.isNotEmpty()) {
            dbItems.map { it.toDomain() }
        } else {
            baseCatalog
        }
    }

    suspend fun search(query: String, category: ObjectType? = null): List<AstronomicalObject> =
        withContext(Dispatchers.IO) {
            val trimmed = query.trim()
            val dbResults = astroDao.searchObjects(
                query = trimmed,
                typeFilter = category?.name,
                limit = 60
            ).map { it.toDomain() }

            val procMatches = if (trimmed.isNotEmpty()) {
                synchronized(dynamicProceduralCache) {
                    dynamicProceduralCache.values.filter { obj ->
                        (category == null || obj.type == category) &&
                            (obj.name.contains(trimmed, ignoreCase = true) ||
                                obj.catalogId.contains(trimmed, ignoreCase = true) ||
                                obj.alternateNames.contains(trimmed, ignoreCase = true) ||
                                obj.subType.contains(trimmed, ignoreCase = true) ||
                                (obj.morphology?.contains(trimmed, ignoreCase = true) == true))
                    }.take(15)
                }
            } else emptyList()

            val combined = (dbResults + procMatches).distinctBy { it.id }
            if (combined.isNotEmpty() || trimmed.isNotEmpty()) {
                combined
            } else {
                baseCatalog.filter { category == null || it.type == category }.take(60)
            }
        }

    suspend fun getChildrenOf(parent: AstronomicalObject): List<AstronomicalObject> =
        withContext(Dispatchers.IO) {
            val catalogChildren = astroDao.getChildrenOf(parent.id).map { it.toDomain() }
            if (catalogChildren.isNotEmpty()) {
                catalogChildren
            } else if (parent.type == ObjectType.STAR && parent.id != "sol_sun") {
                val procSystem = ProceduralUniverseGenerator.generatePlanetarySystem(parent)
                synchronized(dynamicProceduralCache) {
                    procSystem.forEach { dynamicProceduralCache[it.id] = it }
                }
                procSystem
            } else {
                emptyList()
            }
        }

    fun getNearbyProceduralStars(cameraCoord: CosmicCoord): List<AstronomicalObject> {
        val sectorStars = ProceduralUniverseGenerator.generateStarsAround(cameraCoord.sectorPc)
        synchronized(dynamicProceduralCache) {
            sectorStars.forEach { dynamicProceduralCache[it.id] = it }
        }
        return sectorStars
    }

    fun findProceduralById(id: String): AstronomicalObject? {
        synchronized(dynamicProceduralCache) {
            return dynamicProceduralCache[id]
        }
    }

    suspend fun saveBookmark(
        title: String,
        subtitle: String,
        targetObjectId: String?,
        coord: CosmicCoord,
        orientation: Quatd,
        orbitDistanceKm: Double,
        isOrbitMode: Boolean
    ) = withContext(Dispatchers.IO) {
        bookmarkDao.insertBookmark(
            BookmarkEntity(
                title = title,
                subtitle = subtitle,
                targetObjectId = targetObjectId,
                sectorPcX = coord.sectorPc.x,
                sectorPcY = coord.sectorPc.y,
                sectorPcZ = coord.sectorPc.z,
                localKmX = coord.localKm.x,
                localKmY = coord.localKm.y,
                localKmZ = coord.localKm.z,
                quatW = orientation.w,
                quatX = orientation.x,
                quatY = orientation.y,
                quatZ = orientation.z,
                orbitDistanceKm = orbitDistanceKm,
                isOrbitMode = isOrbitMode
            )
        )
    }

    suspend fun deleteBookmark(id: Long) = withContext(Dispatchers.IO) {
        bookmarkDao.deleteBookmarkById(id)
    }
}
