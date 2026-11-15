package com.dancaai.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

@Database(entities = [SessionEntity::class], version = 2, exportSchema = false)
abstract class DancaDatabase : RoomDatabase() {

    abstract fun sessionDao(): SessionDao

    companion object {
        /**
         * Nome do arquivo do banco. Exposto porque o Perfil mostra o espaço que o
         * histórico ocupa, e precisa localizar o arquivo (e os auxiliares do
         * SQLite) sem repetir a string.
         */
        const val NAME = "danca.db"

        /**
         * Acrescenta as três colunas do módulo de execução de movimentos.
         *
         * Aditiva, e isso não é detalhe: `fallbackToDestructiveMigration` apagaria
         * o histórico do aparelho, que é o único lugar onde as sessões existem —
         * nada é sincronizado para fora. Os valores padrão fazem toda sessão
         * gravada antes desta versão ler modo vazio e placar zero, que é
         * exatamente como a tela de Resultado reconhece "o módulo não mediu esta
         * sessão" e mostra `—` em vez de inventar `0%`.
         *
         * Sobrescreve a sobrecarga de [SQLiteConnection], não a de
         * `SupportSQLiteDatabase`: no Room 2.8 as duas existem e nenhuma é
         * abstrata, então sobrescrever a que o Room não chama compilaria sem erro
         * e deixaria a migração sem rodar.
         */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL(
                    "ALTER TABLE sessions ADD COLUMN movementMode TEXT NOT NULL DEFAULT ''",
                )
                connection.execSQL(
                    "ALTER TABLE sessions ADD COLUMN movementHits INTEGER NOT NULL DEFAULT 0",
                )
                connection.execSQL(
                    "ALTER TABLE sessions ADD COLUMN movementMisses INTEGER NOT NULL DEFAULT 0",
                )
            }
        }

        @Volatile
        private var instance: DancaDatabase? = null

        fun get(context: Context): DancaDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    DancaDatabase::class.java,
                    NAME,
                )
                    .addMigrations(MIGRATION_1_2)
                    .build()
                    .also { instance = it }
            }
    }
}
