package org.openband.companion.core.database

import android.content.Context
import androidx.room.Room
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory

/** Builds the SQLCipher-encrypted Room database. */
object SecureDatabase {
    private const val NAME = "openband.db"

    @Volatile private var instance: AppDatabase? = null

    /** True once the database was opened through SQLCipher (always, unless creation fails). */
    val isEncrypted: Boolean get() = instance != null

    fun get(context: Context): AppDatabase = instance ?: synchronized(this) {
        instance ?: create(context.applicationContext).also { instance = it }
    }

    private fun create(context: Context): AppDatabase {
        System.loadLibrary("sqlcipher")
        val passphrase = DatabasePassphrase(context).getOrCreate()
        return Room.databaseBuilder(context, AppDatabase::class.java, NAME)
            .openHelperFactory(SupportOpenHelperFactory(passphrase))
            .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
            .build()
    }
}
