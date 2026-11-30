package com.luxlunae.fabularium.play

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class GameDocumentationModelsTest {

    @Rule
    @JvmField
    val tempFolder = TemporaryFolder()

    @Test
    fun ifdbXmlParser_extractsManualsMapsHintsTagsAndPlayTime() {
        val xml = """
            <ifindex version="1.0">
              <story>
                <ifdb>
                  <tuid>a3ege93gjofe5q0m</tuid>
                  <link>https://ifdb.org/viewgame?id=a3ege93gjofe5q0m</link>
                  <coverart>
                    <url>https://ifdb.org/coverart?id=a3ege93gjofe5q0m</url>
                    <coverArtDescription>A knight standing in a misty field.</coverArtDescription>
                  </coverart>
                  <playTimeInMinutes>240</playTimeInMinutes>
                  <downloads>
                    <links>
                      <link>
                        <url>https://ifarchive.org/if-archive/games/zcode/game.z5</url>
                        <title>Story File</title>
                        <isGame/>
                        <format>zcode</format>
                      </link>
                      <link>
                        <url>https://ifarchive.org/if-archive/magnetic-scrolls/manuals/pawn.pdf</url>
                        <title>pawn.pdf</title>
                        <desc>novella from original documentation</desc>
                        <format>pdf</format>
                      </link>
                      <link>
                        <url>https://ifarchive.org/if-archive/games/map-pawn.jpg</url>
                        <title>World Map</title>
                        <format>jpeg</format>
                      </link>
                      <link>
                        <url>https://ifarchive.org/if-archive/magnetic-scrolls/hints/solutions/pawn.txt</url>
                        <title>pawn.txt</title>
                        <desc>solution</desc>
                        <format>text</format>
                      </link>
                    </links>
                  </downloads>
                  <tags>
                    <tag><name>Magnetic Scrolls</name></tag>
                    <tag><name>fantasy</name></tag>
                  </tags>
                </ifdb>
              </story>
            </ifindex>
        """.trimIndent()

        val parsed = IfdbXmlExtrasParser.parse(xml)
        assertEquals("a3ege93gjofe5q0m", parsed.tuid)
        assertEquals("https://ifdb.org/viewgame?id=a3ege93gjofe5q0m", parsed.ifdbUrl)
        assertEquals(240, parsed.playTimeMinutes)
        assertEquals("A knight standing in a misty field.", parsed.coverArtDescription)
        assertEquals(listOf("Magnetic Scrolls", "fantasy"), parsed.tags)
        assertEquals(3, parsed.resources.size)
        assertEquals(GameDocCategory.MANUAL, parsed.resources[0].category)
        assertEquals(GameDocCategory.MAP, parsed.resources[1].category)
        assertEquals(GameDocCategory.WALKTHROUGH, parsed.resources[2].category)
        assertTrue(parsed.resources.all { it.isIfArchive })

        val json = IfdbExtrasJsonCodec.encode(parsed)
        val roundTrip = IfdbExtrasJsonCodec.decode(json)
        assertEquals(parsed, roundTrip)
    }

    @Test
    fun localDocsScanner_discoversCollectionAndGameSpecificDocs() {
        val gameRoot = tempFolder.newFolder("Infocom")
        val story = File(gameRoot, "ZORK1.DAT").apply { writeText("zork") }
        File(gameRoot, "cover.png").apply { writeText("img") }
        val docsDir = File(gameRoot, "DOCS").apply { mkdirs() }
        File(docsDir, "INFOCOM.PDF").apply { writeText("pdf") }
        File(File(docsDir, "MANUALS").apply { mkdirs() }, "MANUAL.PDF").apply { writeText("man") }
        File(File(docsDir, "MAPS").apply { mkdirs() }, "ZORK1_MAP.PDF").apply { writeText("map") }
        File(File(docsDir, "HINTS").apply { mkdirs() }, "HINTS.PDF").apply { writeText("hints") }

        val dataDir = tempFolder.newFolder("GameData_Zork")
        File(File(dataDir, "docs").apply { mkdirs() }, "invisiclues.txt").apply { writeText("clue") }

        val found = LocalGameDocsScanner.scanForGame(story.absolutePath, "Zork I", dataDir)
        assertEquals(5, found.size)
        val specific = found.filter { it.isGameSpecific }
        val collection = found.filterNot { it.isGameSpecific }

        assertTrue(specific.any { it.displayName == "ZORK1_MAP.PDF" && it.category == GameDocCategory.MAP })
        assertTrue(specific.any { it.displayName == "invisiclues.txt" && it.category == GameDocCategory.HINTS })
        assertTrue(collection.any { it.displayName == "MANUAL.PDF" && it.category == GameDocCategory.MANUAL })
        assertTrue(collection.any { it.displayName == "HINTS.PDF" && it.category == GameDocCategory.HINTS })
        assertTrue(collection.any { it.displayName == "INFOCOM.PDF" && it.category == GameDocCategory.COLLECTION })
        assertFalse(found.any { it.displayName == "cover.png" || it.displayName == "ZORK1.DAT" })
    }

    @Test
    fun htmlEntityDecoder_decodesNamedDecimalAndHexEntities() {
        assertEquals(
            "The Hitchhiker's Guide to the Galaxy \u2014 \"42\" & 'Don\u2019t Panic'",
            HtmlEntityDecoder.decode("The Hitchhiker&#039;s Guide to the Galaxy &mdash; &quot;42&quot; &amp; &#x27;Don&rsquo;t Panic&#39;")
        )
    }

    @Test
    fun ifdbXmlParsers_rejectDoctypeXxePayloads() {
        val secretFile = tempFolder.newFile("secret.txt").apply { writeText("TOP_SECRET_VALUE") }
        val xxeXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <!DOCTYPE foo [
              <!ENTITY xxe SYSTEM "${secretFile.toURI()}">
            ]>
            <ifindex version="1.0">
              <story>
                <bibliographic><title>&xxe;</title></bibliographic>
                <ifdb><tuid>&xxe;</tuid></ifdb>
              </story>
            </ifindex>
        """.trimIndent()

        val extras = IfdbXmlExtrasParser.parse(xxeXml)
        assertFalse(extras.tuid.contains("TOP_SECRET_VALUE"))

        var parserRejectedDoctype = false
        try {
            SecureXmlParserFactory.newSecureDocumentBuilder()
                .parse(org.xml.sax.InputSource(java.io.StringReader(xxeXml)))
        } catch (_: Exception) {
            parserRejectedDoctype = true
        }
        assertTrue(parserRejectedDoctype)
    }

    @Test
    fun localDocsScanner_reusesParentCacheAcrossSiblingGames() {
        val sharedDir = tempFolder.newFolder("InfocomShared")
        val trinity = File(sharedDir, "TRINITY.DAT").apply { writeText("trinity") }
        val planetfall = File(sharedDir, "PLANETFALL.DAT").apply { writeText("planetfall") }
        File(sharedDir, "TRINITY_README.TXT").apply { writeText("trinity notes") }
        val docsDir = File(sharedDir, "DOCS").apply { mkdirs() }
        File(docsDir, "INFOCOM.PDF").apply { writeText("collection overview") }
        File(docsDir, "TRINITY_MAP.PDF").apply { writeText("trinity map") }
        File(docsDir, "PLANETFALL_MAP.PDF").apply { writeText("planetfall map") }

        val parentCache = mutableMapOf<String, LocalGameDocsScanner.ParentDirSnapshot>()

        val foundTrinity = LocalGameDocsScanner.scanForGame(
            storyFilePath = trinity.absolutePath,
            gameTitle = "Trinity",
            gameDataDirs = emptyList(),
            parentCache = parentCache
        )
        assertEquals(1, parentCache.size)
        assertTrue(foundTrinity.any { it.displayName == "TRINITY_MAP.PDF" && it.isGameSpecific })
        assertTrue(foundTrinity.any { it.displayName == "TRINITY_README.TXT" && it.isGameSpecific })
        assertTrue(foundTrinity.any { it.displayName == "INFOCOM.PDF" && !it.isGameSpecific && it.category == GameDocCategory.COLLECTION })
        assertFalse(foundTrinity.any { it.displayName == "PLANETFALL_MAP.PDF" && it.isGameSpecific })

        // Add another file after parentCache was populated to verify sibling scan uses cached directory snapshot
        File(docsDir, "PLANETFALL_BONUS.TXT").apply { writeText("added after cache") }

        val foundPlanetfallCached = LocalGameDocsScanner.scanForGame(
            storyFilePath = planetfall.absolutePath,
            gameTitle = "Planetfall",
            gameDataDirs = emptyList(),
            parentCache = parentCache
        )
        assertEquals(1, parentCache.size)
        assertTrue(foundPlanetfallCached.any { it.displayName == "PLANETFALL_MAP.PDF" && it.isGameSpecific })
        assertFalse(foundPlanetfallCached.any { it.displayName == "TRINITY_MAP.PDF" && it.isGameSpecific })
        assertFalse(foundPlanetfallCached.any { it.displayName == "PLANETFALL_BONUS.TXT" })

        // Without cache, newly created file on disk is discovered
        val foundPlanetfallFresh = LocalGameDocsScanner.scanForGame(
            storyFilePath = planetfall.absolutePath,
            gameTitle = "Planetfall",
            gameDataDirs = emptyList(),
            parentCache = null
        )
        assertTrue(foundPlanetfallFresh.any { it.displayName == "PLANETFALL_BONUS.TXT" && it.isGameSpecific })
    }
}
