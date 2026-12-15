package com.blupie.app.data.local.db

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import com.blupie.app.core.model.AiMessageRole
import com.blupie.app.core.model.ExpenseState
import com.blupie.app.core.model.HandoffMode
import com.blupie.app.core.model.ReflectionVerdict
import com.blupie.app.core.model.VerificationSource
import com.blupie.app.data.local.dao.AiChatDao
import com.blupie.app.data.local.dao.CategoryDao
import com.blupie.app.data.local.dao.ExpenseDao
import com.blupie.app.data.local.dao.HandoffAttemptDao
import com.blupie.app.data.local.entity.AiChatMessageEntity
import com.blupie.app.data.local.entity.AiChatSessionEntity
import com.blupie.app.data.local.entity.CategoryEntity
import com.blupie.app.data.local.entity.ExpenseIntentEntity
import com.blupie.app.data.local.entity.HandoffAttemptEntity

class BlupieTypeConverters {
    @TypeConverter
    fun fromExpenseState(value: ExpenseState): String = value.name

    @TypeConverter
    fun toExpenseState(value: String): ExpenseState = ExpenseState.valueOf(value)

    @TypeConverter
    fun fromVerificationSource(value: VerificationSource): String = value.name

    @TypeConverter
    fun toVerificationSource(value: String): VerificationSource = VerificationSource.valueOf(value)

    @TypeConverter
    fun fromHandoffMode(value: HandoffMode): String = value.name

    @TypeConverter
    fun toHandoffMode(value: String): HandoffMode = HandoffMode.valueOf(value)

    @TypeConverter
    fun fromReflectionVerdict(value: ReflectionVerdict?): String? = value?.name

    @TypeConverter
    fun toReflectionVerdict(value: String?): ReflectionVerdict? =
        value?.let(ReflectionVerdict::valueOf)

    @TypeConverter
    fun fromAiMessageRole(value: AiMessageRole): String = value.name

    @TypeConverter
    fun toAiMessageRole(value: String): AiMessageRole = AiMessageRole.valueOf(value)
}

object SystemCategoriesSeed {
    val defaultCategories: List<CategoryEntity> = listOf(
        CategoryEntity(id = "food", name = "Food", iconKey = "utensils", isSystem = true, sortOrder = 0),
        CategoryEntity(id = "travel", name = "Travel", iconKey = "car", isSystem = true, sortOrder = 1),
        CategoryEntity(id = "shopping", name = "Shopping", iconKey = "shopping_bag", isSystem = true, sortOrder = 2),
        CategoryEntity(id = "bills", name = "Bills", iconKey = "receipt", isSystem = true, sortOrder = 3),
        CategoryEntity(id = "health", name = "Health", iconKey = "heart_pulse", isSystem = true, sortOrder = 4),
        CategoryEntity(id = "entertainment", name = "Entertainment", iconKey = "sparkles", isSystem = true, sortOrder = 5),
        CategoryEntity(id = "other", name = "Other", iconKey = "circle_ellipsis", isSystem = true, sortOrder = 6),
    )
}

@Database(
    entities = [
        CategoryEntity::class,
        ExpenseIntentEntity::class,
        HandoffAttemptEntity::class,
        AiChatSessionEntity::class,
        AiChatMessageEntity::class,
    ],
    version = 3,
    exportSchema = true,
)
@TypeConverters(BlupieTypeConverters::class)
abstract class BlupieDatabase : RoomDatabase() {
    abstract fun categoryDao(): CategoryDao
    abstract fun expenseDao(): ExpenseDao
    abstract fun handoffAttemptDao(): HandoffAttemptDao
    abstract fun aiChatDao(): AiChatDao
}

