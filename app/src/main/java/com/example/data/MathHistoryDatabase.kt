package com.example.data

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import com.example.model.MathJsonCodec
import com.example.model.SolvedMathResult
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

@Entity(tableName = "solved_problems")
data class SolvedProblemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val problemInput: String,
    val problemTitle: String,
    val topic: String,
    val problemRestatement: String,
    val finalAnswer: String,
    val stepsJson: String,
    val plottablesJson: String,
    val keyInsight: String,
    val timestampMillis: Long,
    val isBookmarked: Boolean
)

@Dao
interface SolvedProblemDao {
    @Query("SELECT * FROM solved_problems ORDER BY timestampMillis DESC")
    fun observeAll(): Flow<List<SolvedProblemEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: SolvedProblemEntity): Long

    @Query("UPDATE solved_problems SET isBookmarked = :bookmarked WHERE id = :id")
    suspend fun setBookmarked(id: Long, bookmarked: Boolean)

    @Query("DELETE FROM solved_problems WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Database(entities = [SolvedProblemEntity::class], version = 1, exportSchema = false)
abstract class AxiomDatabase : RoomDatabase() {
    abstract fun solvedProblemDao(): SolvedProblemDao
}

class MathHistoryRepository(private val dao: SolvedProblemDao) {

    val savedProblems: Flow<List<SolvedMathResult>> = dao.observeAll().map { entities ->
        entities.map { entity ->
            SolvedMathResult(
                id = entity.id,
                problemInput = entity.problemInput,
                problemTitle = entity.problemTitle,
                topic = entity.topic,
                problemRestatement = entity.problemRestatement,
                finalAnswer = entity.finalAnswer,
                steps = MathJsonCodec.parseStepsFromJson(entity.stepsJson),
                plottableFunctions = MathJsonCodec.parsePlottablesFromJson(entity.plottablesJson),
                keyInsight = entity.keyInsight,
                timestampMillis = entity.timestampMillis,
                isBookmarked = entity.isBookmarked
            )
        }
    }

    suspend fun saveSolution(result: SolvedMathResult): Long {
        val entity = SolvedProblemEntity(
            id = result.id,
            problemInput = result.problemInput,
            problemTitle = result.problemTitle,
            topic = result.topic,
            problemRestatement = result.problemRestatement,
            finalAnswer = result.finalAnswer,
            stepsJson = MathJsonCodec.stepsToJson(result.steps),
            plottablesJson = MathJsonCodec.plottablesToJson(result.plottableFunctions),
            keyInsight = result.keyInsight,
            timestampMillis = result.timestampMillis,
            isBookmarked = result.isBookmarked
        )
        return dao.insert(entity)
    }

    suspend fun toggleBookmark(id: Long, isBookmarked: Boolean) {
        dao.setBookmarked(id, isBookmarked)
    }

    suspend fun deleteProblem(id: Long) {
        dao.deleteById(id)
    }
}
