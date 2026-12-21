package no.nav.ekspertbistand.infrastruktur

import java.nio.file.Path
import java.sql.Connection
import java.sql.DriverManager
import kotlin.io.path.readText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TomDevDatabaseTest {

    @Test
    fun `tømmer tabellene og fortsetter saksnummer-sekvensen`() = TestDatabase.isolert().use { db ->
        tilkobling(db).use { conn ->
            val forste = conn.enkeltverdi("SELECT neste_saksnummer()")
            conn.oppdater("INSERT INTO oebs_lopenummer (saksnummer) VALUES ('$forste')")
            val migreringer = conn.enkeltverdi("SELECT count(*) FROM flyway_schema_history")

            conn.oppdater(Path.of("scripts/tom-dev-database.sql").readText())

            assertEquals("0", conn.enkeltverdi("SELECT count(*) FROM oebs_lopenummer"))
            assertEquals(migreringer, conn.enkeltverdi("SELECT count(*) FROM flyway_schema_history"))
            val neste = conn.enkeltverdi("SELECT neste_saksnummer()")
            assertTrue(
                lopenummer(neste) > lopenummer(forste),
                "Neste saksnummer $neste skal komme etter $forste",
            )
        }
    }

    private fun tilkobling(db: TestDatabase): Connection {
        val url = DbUrl(TestDatabase.jdbcUrl(db.dbName))
        return DriverManager.getConnection(url.jdbcUrl, url.username, url.password)
    }

    private fun Connection.enkeltverdi(sql: String): String =
        createStatement().use { st -> st.executeQuery(sql).use { rs -> rs.next(); rs.getString(1) } }

    private fun Connection.oppdater(sql: String) {
        createStatement().use { it.execute(sql) }
    }

    private fun lopenummer(saksnummer: String) = saksnummer.substringAfter('/').toLong()
}
