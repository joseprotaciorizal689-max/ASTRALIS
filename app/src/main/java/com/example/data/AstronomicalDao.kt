package com.example.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface AstronomicalDao {
    @Query("SELECT COUNT(*) FROM astronomical_objects")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(items: List<AstronomicalEntity>)

    @Query("DELETE FROM astronomical_objects")
    suspend fun deleteAll()

    @Query(
        """
        SELECT * FROM astronomical_objects
        WHERE (:typeFilter IS NULL OR type = :typeFilter)
          AND (
            name LIKE '%' || :query || '%'
            OR alternateNames LIKE '%' || :query || '%'
            OR catalogId LIKE '%' || :query || '%'
            OR subType LIKE '%' || :query || '%'
            OR COALESCE(morphology, '') LIKE '%' || :query || '%'
          )
        ORDER BY
          CASE WHEN name LIKE :query || '%' OR catalogId LIKE :query || '%' THEN 0 ELSE 1 END,
          distanceFromEarthLy ASC,
          name ASC
        LIMIT :limit
        """
    )
    suspend fun searchObjects(query: String, typeFilter: String?, limit: Int = 50): List<AstronomicalEntity>

    @Query("SELECT * FROM astronomical_objects WHERE parentId = :parentId ORDER BY semiMajorAxisKm ASC")
    suspend fun getChildrenOf(parentId: String): List<AstronomicalEntity>

    @Query("SELECT * FROM astronomical_objects WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): AstronomicalEntity?

    @Query("SELECT * FROM astronomical_objects ORDER BY distanceFromEarthLy ASC")
    fun observeAll(): Flow<List<AstronomicalEntity>>
}

@Dao
interface BookmarkDao {
    @Query("SELECT * FROM bookmarks ORDER BY createdAtMs DESC")
    fun observeBookmarks(): Flow<List<BookmarkEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBookmark(bookmark: BookmarkEntity)

    @Query("DELETE FROM bookmarks WHERE id = :id")
    suspend fun deleteBookmarkById(id: Long)
}
