package com.ascend.app.core.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        UserProfileEntity::class, NutritionTargetEntity::class, FoodEntity::class,
        SavedMealEntity::class, SavedMealItemEntity::class, FoodLogEntity::class,
        WeightEntryEntity::class, BodyMeasurementEntity::class, ExerciseEntity::class,
        WorkoutTemplateEntity::class, WorkoutExerciseEntity::class, WorkoutSessionEntity::class,
        WorkoutSetEntity::class, HabitEntity::class, HabitCompletionEntity::class,
        QuestEntity::class, QuestCompletionEntity::class, XpTransactionEntity::class,
        AchievementEntity::class, UnlockedAchievementEntity::class, DailySummaryEntity::class,
        SystemMessageEntity::class,
        WorkoutDayOverrideEntity::class, SystemProposalEntity::class,
    ],
    version = 9,
    exportSchema = true,
)
abstract class AscendDatabase : RoomDatabase() {
    abstract fun dao(): AscendDao

    companion object {
        @Volatile private var instance: AscendDatabase? = null

        fun create(context: Context): AscendDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, AscendDatabase::class.java, "ascend.db")
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9)
                .build()
                .also { instance = it }
        }

        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE coach_message ADD COLUMN followUp TEXT NOT NULL DEFAULT ''")
            }
        }

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE user_profile ADD COLUMN focusAreas TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE user_profile ADD COLUMN injuries TEXT NOT NULL DEFAULT 'NONE'")
                db.execSQL("ALTER TABLE user_profile ADD COLUMN injuryNotes TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE user_profile ADD COLUMN workoutFrequency INTEGER NOT NULL DEFAULT 3")
                db.execSQL("ALTER TABLE user_profile ADD COLUMN workoutDays TEXT NOT NULL DEFAULT '1,3,5'")
                db.execSQL("ALTER TABLE user_profile ADD COLUMN futureVision TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE user_profile ADD COLUMN coreReason TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE user_profile ADD COLUMN minimumPromise TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE user_profile ADD COLUMN googleAccountEmail TEXT")
                db.execSQL("ALTER TABLE food ADD COLUMN barcode TEXT")
                db.execSQL("CREATE TABLE IF NOT EXISTS coach_message (id TEXT NOT NULL, role TEXT NOT NULL, message TEXT NOT NULL, createdAt INTEGER NOT NULL, PRIMARY KEY(id))")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_coach_message_createdAt ON coach_message(createdAt)")
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                val existing = mutableSetOf<String>()
                db.query("PRAGMA table_info(`food`)").use { cursor ->
                    val nameIndex = cursor.getColumnIndex("name")
                    while (cursor.moveToNext()) existing += cursor.getString(nameIndex)
                }
                if ("saturatedFatGrams" !in existing) db.execSQL("ALTER TABLE food ADD COLUMN saturatedFatGrams REAL")
                if ("sugarGrams" !in existing) db.execSQL("ALTER TABLE food ADD COLUMN sugarGrams REAL")
                if ("sodiumMg" !in existing) db.execSQL("ALTER TABLE food ADD COLUMN sodiumMg REAL")
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE user_profile ADD COLUMN trainingSplit TEXT NOT NULL DEFAULT 'AUTO'")
            }
        }
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE user_profile ADD COLUMN sessionMinutes INTEGER NOT NULL DEFAULT 45")
                db.execSQL("ALTER TABLE workout_template ADD COLUMN active INTEGER NOT NULL DEFAULT 1")
                db.execSQL("CREATE TABLE IF NOT EXISTS workout_day_override (localDate TEXT NOT NULL PRIMARY KEY, templateId TEXT NOT NULL, changedAt INTEGER NOT NULL)")
                db.execSQL("CREATE TABLE IF NOT EXISTS system_proposal (id TEXT NOT NULL PRIMARY KEY, payload TEXT NOT NULL, summary TEXT NOT NULL, fingerprint TEXT NOT NULL, createdAt INTEGER NOT NULL, status TEXT NOT NULL)")
                db.execSQL("UPDATE user_profile SET focusAreas = 'FULL_BODY' WHERE ',' || focusAreas || ',' LIKE '%,FULL_BODY,%'")
            }
        }
        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE quest ADD COLUMN frequency TEXT NOT NULL DEFAULT 'EVERY_DAY'")
                db.execSQL("UPDATE quest SET frequency = 'WEEKDAYS' WHERE id LIKE 'custom_%' AND description LIKE '%weekdays%'")
                db.execSQL("UPDATE quest SET frequency = 'THREE_TIMES_WEEKLY' WHERE id LIKE 'custom_%' AND description LIKE '%three times%'")
            }
        }
        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE user_profile ADD COLUMN liftPriority TEXT NOT NULL DEFAULT 'AUTO'")
                db.execSQL("ALTER TABLE user_profile ADD COLUMN returningFromBreak INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE user_profile ADD COLUMN avoidedMovements TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE user_profile ADD COLUMN walkMinutes INTEGER NOT NULL DEFAULT 0")
            }
        }
        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE workout_exercise ADD COLUMN durationSeconds INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE workout_set ADD COLUMN durationSeconds INTEGER NOT NULL DEFAULT 0")
            }
        }
    }
}
