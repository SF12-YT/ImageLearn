package com.sf12.imagelearn.data

import android.content.Context
import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "image_assets", indices = [Index(value = ["sha256"], unique = true)])
data class ImageAsset(
    @PrimaryKey val id: String,
    val contentUri: String,
    val sha256: String,
    val displayName: String,
    val mimeType: String,
    val width: Int?,
    val height: Int?,
    val sizeBytes: Long?,
    val importedAt: Long,
    @ColumnInfo(defaultValue = "'TRAIN'") val datasetSplit: String = "TRAIN"
)

@Entity(tableName = "concepts", indices = [Index(value = ["name"], unique = true)])
data class Concept(
    @PrimaryKey val id: String,
    val name: String,
    val createdAt: Long
)

@Entity(
    tableName = "image_concepts",
    primaryKeys = ["imageId", "conceptId"],
    foreignKeys = [
        ForeignKey(entity = ImageAsset::class, parentColumns = ["id"], childColumns = ["imageId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = Concept::class, parentColumns = ["id"], childColumns = ["conceptId"], onDelete = ForeignKey.CASCADE)
    ],
    indices = [Index("conceptId")]
)
data class ImageConceptCrossRef(
    val imageId: String,
    val conceptId: String,
    val source: String = "MANUAL",
    val reviewStatus: String = "CONFIRMED",
    val createdAt: Long
)

data class ImageAssetWithLabels(
    @Embedded val image: ImageAsset,
    @Relation(
        parentColumn = "id",
        entityColumn = "id",
        associateBy = Junction(value = ImageConceptCrossRef::class, parentColumn = "imageId", entityColumn = "conceptId")
    )
    val labels: List<Concept>
)

@Entity(tableName = "image_embeddings", indices = [Index("sourceSha256")])
data class ImageEmbedding(
    @PrimaryKey val imageId: String,
    val sourceSha256: String,
    val vector: ByteArray,
    val dimensions: Int,
    val modelRevision: String,
    val createdAt: Long
)

data class ImageEmbeddingMetadata(
    val imageId: String,
    val sourceSha256: String,
    val modelRevision: String
)

@Entity(
    tableName = "concept_feedback",
    primaryKeys = ["imageId", "conceptId"],
    foreignKeys = [
        ForeignKey(entity = ImageAsset::class, parentColumns = ["id"], childColumns = ["imageId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = Concept::class, parentColumns = ["id"], childColumns = ["conceptId"], onDelete = ForeignKey.CASCADE)
    ],
    indices = [Index("conceptId")]
)
data class ConceptFeedback(
    val imageId: String,
    val conceptId: String,
    val isPositive: Boolean,
    val createdAt: Long
)

@Dao
interface ImageLearnDao {
    @Transaction
    @Query("SELECT * FROM image_assets ORDER BY importedAt DESC")
    fun observeImages(): Flow<List<ImageAssetWithLabels>>

    @Query("SELECT * FROM concepts ORDER BY name COLLATE NOCASE")
    fun observeConcepts(): Flow<List<Concept>>

    @Transaction
    @Query("SELECT * FROM image_assets ORDER BY importedAt ASC")
    suspend fun getAllImagesWithLabels(): List<ImageAssetWithLabels>

    @Query("SELECT * FROM concepts ORDER BY name COLLATE NOCASE")
    suspend fun getAllConcepts(): List<Concept>

    @Query("SELECT * FROM concept_feedback WHERE imageId = :imageId")
    suspend fun getConceptFeedbackForImage(imageId: String): List<ConceptFeedback>

    @Query("SELECT * FROM concept_feedback")
    suspend fun getAllConceptFeedback(): List<ConceptFeedback>

    @Query("DELETE FROM concept_feedback WHERE imageId = :imageId")
    suspend fun clearConceptFeedbackForImage(imageId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertConceptFeedback(feedback: List<ConceptFeedback>)

    @Transaction
    suspend fun replaceConceptFeedback(imageId: String, feedback: List<ConceptFeedback>) {
        clearConceptFeedbackForImage(imageId)
        if (feedback.isNotEmpty()) insertConceptFeedback(feedback)
    }

    @Query("SELECT * FROM image_concepts ORDER BY imageId, conceptId")
    suspend fun getAllImageConceptRefs(): List<ImageConceptCrossRef>

    @Query("UPDATE concepts SET name = :name WHERE id = :conceptId")
    suspend fun renameConcept(conceptId: String, name: String)

    @Query("DELETE FROM image_concepts WHERE imageId IN (:imageIds)")
    suspend fun clearLabelsForImages(imageIds: List<String>)

    @Transaction
    suspend fun replaceLabelsForImages(imageIds: List<String>, labels: List<ImageConceptCrossRef>) {
        if (imageIds.isEmpty()) return
        clearLabelsForImages(imageIds)
        if (labels.isNotEmpty()) insertLabels(labels)
    }

    @Query("SELECT * FROM image_assets WHERE sha256 = :sha256 LIMIT 1")
    suspend fun findImageByHash(sha256: String): ImageAsset?

    @Query("SELECT * FROM image_embeddings WHERE imageId = :imageId LIMIT 1")
    suspend fun getImageEmbedding(imageId: String): ImageEmbedding?

    @Query("SELECT * FROM image_embeddings")
    suspend fun getAllImageEmbeddings(): List<ImageEmbedding>

    @Query("SELECT imageId, sourceSha256, modelRevision FROM image_embeddings")
    suspend fun getImageEmbeddingMetadata(): List<ImageEmbeddingMetadata>

    @Query("SELECT * FROM image_embeddings WHERE imageId > :afterImageId ORDER BY imageId ASC LIMIT :limit")
    suspend fun getImageEmbeddingsPage(afterImageId: String, limit: Int): List<ImageEmbedding>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveImageEmbedding(embedding: ImageEmbedding)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveImageEmbeddings(embeddings: List<ImageEmbedding>)

    @Query("DELETE FROM image_embeddings WHERE imageId = :imageId")
    suspend fun deleteImageEmbedding(imageId: String)

    @Query("SELECT * FROM image_assets WHERE id = :imageId LIMIT 1")
    suspend fun findImageById(imageId: String): ImageAsset?

    @Insert
    suspend fun insertImage(image: ImageAsset)

    @Query("UPDATE image_assets SET datasetSplit = :split WHERE id = :imageId")
    suspend fun updateDatasetSplit(imageId: String, split: String)

    @Query("UPDATE image_assets SET contentUri = :contentUri WHERE id = :imageId")
    suspend fun updateContentUri(imageId: String, contentUri: String)

    @Insert
    suspend fun insertConcept(concept: Concept)

    @Insert
    suspend fun insertLabels(labels: List<ImageConceptCrossRef>)

    @Query("DELETE FROM image_concepts WHERE imageId = :imageId")
    suspend fun clearLabels(imageId: String)

    @Transaction
    suspend fun replaceLabels(imageId: String, labels: List<ImageConceptCrossRef>) {
        clearLabels(imageId)
        if (labels.isNotEmpty()) insertLabels(labels)
    }
}

@Database(entities = [ImageAsset::class, Concept::class, ImageConceptCrossRef::class, ImageEmbedding::class, ConceptFeedback::class], version = 4, exportSchema = true)
abstract class ImageLearnDatabase : RoomDatabase() {
    abstract fun dao(): ImageLearnDao

    companion object {
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE image_assets ADD COLUMN datasetSplit TEXT NOT NULL DEFAULT 'TRAIN'")
            }
        }
        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS image_embeddings (imageId TEXT NOT NULL PRIMARY KEY, sourceSha256 TEXT NOT NULL, vector BLOB NOT NULL, dimensions INTEGER NOT NULL, modelRevision TEXT NOT NULL, createdAt INTEGER NOT NULL)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_image_embeddings_sourceSha256 ON image_embeddings(sourceSha256)")
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS concept_feedback (imageId TEXT NOT NULL, conceptId TEXT NOT NULL, isPositive INTEGER NOT NULL, createdAt INTEGER NOT NULL, PRIMARY KEY(imageId, conceptId), FOREIGN KEY(imageId) REFERENCES image_assets(id) ON UPDATE NO ACTION ON DELETE CASCADE, FOREIGN KEY(conceptId) REFERENCES concepts(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_concept_feedback_conceptId ON concept_feedback(conceptId)")
            }
        }

        @Volatile private var instance: ImageLearnDatabase? = null
        fun get(context: Context): ImageLearnDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(
                context.applicationContext,
                ImageLearnDatabase::class.java,
                "imagelearn.db"
            ).addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4).build().also { instance = it }
        }
    }
}
