package com.example.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.example.BuildConfig
import com.example.logging.AppLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asExecutor

@Database(
    entities = [ArticleEntity::class, CachedArticleEntity::class, ArticleContentEntity::class],
    version = 4,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun articleDao(): ArticleDao
    abstract fun cachedArticleDao(): CachedArticleDao
    abstract fun articleContentDao(): ArticleContentDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getDatabase(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val builder = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "news_database"
                )
                    .fallbackToDestructiveMigration(dropAllTables = true)

                if (BuildConfig.DEBUG) {
                    builder.setQueryCallback(
                        { sqlQuery, bindArgs ->
                            AppLogger.logDbQuery(sqlQuery, bindArgs.size)
                        },
                        Dispatchers.IO.asExecutor()
                    )
                }

                val instance = builder.build()
                INSTANCE = instance
                instance
            }
        }
    }
}
