package app.reader.data.db

import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection

val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(connection: SQLiteConnection) {
        connection.execSql("ALTER TABLE books ADD COLUMN sourceId TEXT")
        connection.execSql("ALTER TABLE books ADD COLUMN sourceBookId TEXT")
        connection.execSql("ALTER TABLE books ADD COLUMN sourceUrl TEXT")
        connection.execSql(
            """
            CREATE UNIQUE INDEX IF NOT EXISTS index_books_sourceId_sourceBookId
            ON books(sourceId, sourceBookId)
            """.trimIndent(),
        )
    }
}

private fun SQLiteConnection.execSql(sql: String) {
    val statement = prepare(sql)
    try {
        statement.step()
    } finally {
        statement.close()
    }
}
