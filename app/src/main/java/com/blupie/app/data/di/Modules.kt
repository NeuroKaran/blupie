package com.blupie.app.data.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.blupie.app.core.common.Clock
import com.blupie.app.core.common.CoroutineDispatchers
import com.blupie.app.core.common.DefaultCoroutineDispatchers
import com.blupie.app.core.common.SystemClock
import com.blupie.app.data.local.dao.AiChatDao
import com.blupie.app.data.local.dao.CategoryDao
import com.blupie.app.data.local.dao.ExpenseDao
import com.blupie.app.data.local.dao.HandoffAttemptDao
import com.blupie.app.data.local.db.BlupieDatabase
import com.blupie.app.data.local.db.SystemCategoriesSeed
import com.blupie.app.data.repository.AiChatRepositoryImpl
import com.blupie.app.data.repository.CategoryRepositoryImpl
import com.blupie.app.data.repository.ExpenseRepositoryImpl
import com.blupie.app.domain.repository.AiChatRepository
import com.blupie.app.domain.repository.CategoryRepository
import com.blupie.app.domain.repository.ExpenseRepository
import com.blupie.app.domain.statemachine.ExpenseStateMachine
import com.blupie.app.platform.ai.AiInferenceRuntime
import com.blupie.app.platform.ai.LiteRtAiRuntimeManager
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @Singleton
    fun provideClock(): Clock = SystemClock()

    @Provides
    @Singleton
    fun provideCoroutineDispatchers(): CoroutineDispatchers = DefaultCoroutineDispatchers()

    @Provides
    @Singleton
    fun provideExpenseStateMachine(): ExpenseStateMachine = ExpenseStateMachine()

    @Provides
    @Singleton
    fun provideDataStore(@ApplicationContext context: Context): DataStore<Preferences> =
        PreferenceDataStoreFactory.create(
            produceFile = { context.preferencesDataStoreFile("blupie_user_prefs") },
        )

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): BlupieDatabase {
        lateinit var database: BlupieDatabase
        database = Room.databaseBuilder(
            context,
            BlupieDatabase::class.java,
            "blupie.db",
        )
            .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
            .setJournalMode(RoomDatabase.JournalMode.WRITE_AHEAD_LOGGING)
            .addCallback(
                object : RoomDatabase.Callback() {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        super.onCreate(db)
                        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                            database.categoryDao().insertAllIgnore(SystemCategoriesSeed.defaultCategories)
                        }
                    }
                },
            )
            .build()
        return database
    }

    @Provides
    fun provideCategoryDao(db: BlupieDatabase): CategoryDao = db.categoryDao()

    @Provides
    fun provideExpenseDao(db: BlupieDatabase): ExpenseDao = db.expenseDao()

    @Provides
    fun provideHandoffAttemptDao(db: BlupieDatabase): HandoffAttemptDao = db.handoffAttemptDao()

    @Provides
    fun provideAiChatDao(db: BlupieDatabase): AiChatDao = db.aiChatDao()

    val MIGRATION_1_2 = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE expense_intents ADD COLUMN spent_on TEXT")
            db.execSQL("ALTER TABLE expense_intents ADD COLUMN saving_alternative TEXT")
        }
    }

    val MIGRATION_2_3 = object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `ai_chat_sessions` (
                    `id` TEXT NOT NULL,
                    `title` TEXT NOT NULL,
                    `rolling_memory` TEXT NOT NULL DEFAULT '',
                    `active_topic` TEXT,
                    `created_at` INTEGER NOT NULL,
                    `updated_at` INTEGER NOT NULL,
                    PRIMARY KEY(`id`)
                )
                """.trimIndent(),
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `idx_ai_session_updated` ON `ai_chat_sessions` (`updated_at`)",
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `ai_chat_messages` (
                    `id` TEXT NOT NULL,
                    `session_id` TEXT NOT NULL,
                    `role` TEXT NOT NULL,
                    `content` TEXT NOT NULL,
                    `grounding_summary` TEXT,
                    `generation_ms` INTEGER,
                    `created_at` INTEGER NOT NULL,
                    PRIMARY KEY(`id`),
                    FOREIGN KEY(`session_id`) REFERENCES `ai_chat_sessions`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                )
                """.trimIndent(),
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `idx_ai_msg_session_created` ON `ai_chat_messages` (`session_id`, `created_at`)",
            )
        }
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {

    @Binds
    @Singleton
    abstract fun bindCategoryRepository(impl: CategoryRepositoryImpl): CategoryRepository

    @Binds
    @Singleton
    abstract fun bindExpenseRepository(impl: ExpenseRepositoryImpl): ExpenseRepository

    @Binds
    @Singleton
    abstract fun bindAiChatRepository(impl: AiChatRepositoryImpl): AiChatRepository

    @Binds
    @Singleton
    abstract fun bindAiInferenceRuntime(impl: LiteRtAiRuntimeManager): AiInferenceRuntime
}

