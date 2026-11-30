package com.luxlunae.fabularium.play

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.file.Files

class GueMapCodecTest {

    @Test
    fun codec_roundTripsRoomsCornersEdgesAndPages() {
        val original = GueMapDocument(
            name = "Zork I — Above Ground",
            note = "CP1252 check: café / Prüfung\nSecond line",
            rooms = listOf(
                GueMapRoom(col = 10, row = 10, name = "West of\nHouse", note = "White house mailbox", flags = GueRoomFlags.BORDER),
                GueMapRoom(col = 15, row = 10, name = "Behind House", note = "", flags = GueRoomFlags.BORDER),
                GueMapRoom(col = 16, row = 5, name = "", note = "", flags = GueRoomFlags.CORNER),
                GueMapRoom(col = 10, row = 6, name = "North of House", note = "Brittle?\nNo.", flags = GueRoomFlags.BORDER or 0),
                GueMapRoom(col = 5, row = 10, name = "Dark Forest", note = "Tree", flags = 0)
            ),
            edges = listOf(
                // Bidirectional E<->W between West of House and Behind House
                GueMapEdge(room1 = 0, room2 = 1, end1 = GueRoomCorner.E, end2 = GueRoomCorner.W),
                // Bend edge: Behind House N -> Corner 2 -> North of House E (one-way & UP marker)
                GueMapEdge(
                    room1 = 1,
                    room2 = 2,
                    end1 = GueRoomCorner.N,
                    end2 = GueRoomCorner.CORNER,
                    type1 = GueEdgeFlags.UP or GueEdgeFlags.ONE_WAY,
                    type2 = GueEdgeFlags.NORMAL
                ),
                GueMapEdge(
                    room1 = 2,
                    room2 = 3,
                    end1 = GueRoomCorner.CORNER,
                    end2 = GueRoomCorner.E,
                    type1 = GueEdgeFlags.ONE_WAY,
                    type2 = GueEdgeFlags.NORMAL
                ),
                // Obstructed In/Out connection
                GueMapEdge(
                    room1 = 0,
                    room2 = 4,
                    end1 = GueRoomCorner.W,
                    end2 = GueRoomCorner.E,
                    type1 = GueEdgeFlags.OBSTRUCTED or GueEdgeFlags.IN,
                    type2 = GueEdgeFlags.OUT
                ),
                // Unexplored & NoExit stubs
                GueMapEdge(
                    room1 = 0,
                    room2 = 0,
                    end1 = GueRoomCorner.S,
                    end2 = GueRoomCorner.N,
                    type1 = GueEdgeFlags.UNEXPLORED
                ),
                GueMapEdge(
                    room1 = 4,
                    room2 = 0,
                    end1 = GueRoomCorner.NNE,
                    end2 = GueRoomCorner.N,
                    type1 = GueEdgeFlags.NO_EXIT
                )
            ),
            pages = listOf(GueMapPage(col = 0, row = 0), GueMapPage(col = 42, row = 0))
        )

        val encoded = GueMapCodec.encode(original)
        assertEquals(0xC7.toByte(), encoded[0])
        assertEquals(0x0D.toByte(), encoded[7])

        val decoded = GueMapCodec.decode(encoded)
        assertEquals(original, decoded)
    }

    @Test
    fun codec_handlesOver255RoomsAndSkippedUnknownFields() {
        val rooms = (0 until 270).map { i ->
            GueMapRoom(col = (i % 20) * 4, row = (i / 20) * 4 + 4, name = "Room $i")
        }
        val doc = GueMapDocument(
            name = "Large World",
            rooms = rooms,
            edges = listOf(
                GueMapEdge(room1 = 265, room2 = 269, end1 = GueRoomCorner.SE, end2 = GueRoomCorner.NW)
            )
        )

        val encoded = GueMapCodec.encode(doc)
        val decoded = GueMapCodec.decode(encoded)
        assertEquals(270, decoded.rooms.size)
        assertEquals(1, decoded.edges.size)
        assertEquals(265, decoded.edges[0].room1)
        assertEquals(269, decoded.edges[0].room2)
        assertEquals(GueRoomCorner.SE, decoded.edges[0].end1)
        assertEquals(GueRoomCorner.NW, decoded.edges[0].end2)
    }

    @Test(expected = IOException::class)
    fun codec_rejectsInvalidHeader() {
        val baos = ByteArrayOutputStream()
        baos.write("NOTGUEMAP".toByteArray())
        GueMapCodec.decode(baos.toByteArray())
    }

    @Test
    fun pathfinder_resolvesThroughCornersAndHonorsOneWay() {
        val doc = GueMapDocument(
            name = "Test Route",
            rooms = listOf(
                GueMapRoom(col = 2, row = 10, name = "West of House"),
                GueMapRoom(col = 7, row = 10, name = "Hall"),
                GueMapRoom(col = 8, row = 6, name = "", flags = GueRoomFlags.CORNER),
                GueMapRoom(col = 2, row = 5, name = "Tower"),
                GueMapRoom(col = 2, row = 15, name = "Cellar")
            ),
            edges = listOf(
                GueMapEdge(room1 = 0, room2 = 1, end1 = GueRoomCorner.E, end2 = GueRoomCorner.W),
                GueMapEdge(room1 = 1, room2 = 2, end1 = GueRoomCorner.N, end2 = GueRoomCorner.CORNER),
                GueMapEdge(room1 = 2, room2 = 3, end1 = GueRoomCorner.CORNER, end2 = GueRoomCorner.E),
                GueMapEdge(
                    room1 = 0,
                    room2 = 4,
                    end1 = GueRoomCorner.S,
                    end2 = GueRoomCorner.N,
                    type1 = GueEdgeFlags.ONE_WAY or GueEdgeFlags.DOWN
                ),
                GueMapEdge(
                    room1 = 0,
                    room2 = 0,
                    end1 = GueRoomCorner.W,
                    end2 = GueRoomCorner.E,
                    type1 = GueEdgeFlags.NO_EXIT
                )
            )
        )

        val routeToTower = GueMapPathfinder.findShortestPath(doc, 0, 3)
        assertEquals(2, routeToTower.size)
        assertEquals(0 to 1, routeToTower[0].fromRoom to routeToTower[0].toRoom)
        assertEquals("e", routeToTower[0].command)
        assertEquals(1 to 3, routeToTower[1].fromRoom to routeToTower[1].toRoom)
        assertEquals("n", routeToTower[1].command)

        // One-way down edge blocks returning from Cellar (4) to West of House (0)
        assertTrue(GueMapPathfinder.findShortestPath(doc, 4, 0).isEmpty())

        val stepNorthFromHall = GueMapPathfinder.stepFromRoom(doc, 1, "north")
        assertEquals(3, stepNorthFromHall?.toRoom)

        val exitsFromStart = GueMapPathfinder.outgoingExits(doc, 0)
        assertEquals(setOf(GueRoomCorner.E, GueRoomCorner.DOWN), exitsFromStart.map { it.direction }.toSet())
    }

    @Test
    fun followStateJson_and_autoFollowEngine_and_scanner() {
        val state = GueMapFollowState(
            activeMapPath = "C:\\Maps\\Zork \"GUE\"\\zork1.gmp",
            currentRoomIndex = 4,
            visitedRooms = setOf(0, 1, 4),
            autoFollowEnabled = true
        )
        val decoded = GueMapFollowStateJson.decode(GueMapFollowStateJson.encode(state))
        assertEquals(state, decoded)

        val doc = GueMapDocument(
            rooms = listOf(
                GueMapRoom(col = 2, row = 6, name = "West of House"),
                GueMapRoom(col = 7, row = 6, name = "Clearing")
            ),
            edges = listOf(
                GueMapEdge(room1 = 0, room2 = 1, end1 = GueRoomCorner.E, end2 = GueRoomCorner.W)
            )
        )

        val moved = GueMapAutoFollowEngine.evaluateTurn(doc, 0, "east", "Clearing\nSunlight filters down.")
        assertTrue(moved is GueMapAutoFollowEngine.FollowDecision.Moved)
        assertEquals(1, (moved as GueMapAutoFollowEngine.FollowDecision.Moved).newRoomIndex)

        val blocked = GueMapAutoFollowEngine.evaluateTurn(doc, 0, "e", "You can't go that way.")
        assertEquals(GueMapAutoFollowEngine.FollowDecision.Blocked, blocked)

        val ignored = GueMapAutoFollowEngine.evaluateTurn(doc, 0, "look", "West of House")
        assertEquals(GueMapAutoFollowEngine.FollowDecision.Ignored, ignored)

        assertEquals(0, GueMapAutoFollowEngine.suggestRoomFromStatus(doc, listOf("West of House   Score: 0  Moves: 1")))
        assertNull(GueMapAutoFollowEngine.suggestRoomFromStatus(doc, listOf("Unknown Room")))

        // Scanner classifies .gmp inside GameData/<ifid>/maps/ as GameDocCategory.MAP
        val tempRoot = Files.createTempDirectory("guemap_scan").toFile()
        try {
            val gameFile = File(tempRoot, "games/zork1.z5").apply {
                parentFile?.mkdirs()
                writeText("stub")
            }
            val dataDir = File(tempRoot, "gamedata/ZORK1")
            val gmpFile = File(dataDir, "maps/Zork1_GUE.gmp").apply {
                parentFile?.mkdirs()
                writeBytes(GueMapCodec.encode(doc))
            }
            val found = LocalGameDocsScanner.scanForGame(gameFile.absolutePath, "Zork I", dataDir)
            assertEquals(1, found.size)
            assertEquals(gmpFile.canonicalPath, File(found[0].filePath).canonicalPath)
            assertEquals(GameDocCategory.MAP, found[0].category)

            // Cross-map matching picks Zork1_House.gmp when status bar says West of House
            val houseDoc = GueMapDocument(
                name = "Around the House",
                rooms = listOf(
                    GueMapRoom(col = 2, row = 6, name = "West of\nHouse"),
                    GueMapRoom(col = 7, row = 6, name = "to Cellar")
                )
            )
            val gueDoc = GueMapDocument(
                name = "GUE",
                rooms = listOf(
                    GueMapRoom(col = 2, row = 6, name = "Cellar")
                )
            )
            val gueFile = File(dataDir, "docs/Zork1_GUE.gmp").apply {
                parentFile?.mkdirs()
                writeBytes(GueMapCodec.encode(gueDoc))
            }
            val houseFile = File(dataDir, "docs/Zork1_House.gmp").apply {
                writeBytes(GueMapCodec.encode(houseDoc))
            }
            val candidates = listOf(
                LocalGameDoc(gueFile.absolutePath, gueFile.name, "Zork1_GUE.gmp", GameDocCategory.MAP, 100L, true),
                LocalGameDoc(houseFile.absolutePath, houseFile.name, "Zork1_House.gmp", GameDocCategory.MAP, 100L, true)
            )
            val pickedHouse = GueMapSessionStore.findBestMapMatchForStatus(
                maps = candidates,
                statusLines = listOf("West of House  Score: 0  Moves: 0")
            )
            assertEquals(houseFile.absolutePath, pickedHouse?.file?.absolutePath)
            assertEquals(0, pickedHouse?.matchedRoomIndex)
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun followState_defaultsToVisitedOnlyAndRoundTripsShowFullMap() {
        val defaults = GueMapFollowState()
        assertFalse(defaults.showFullMap)

        val fullState = GueMapFollowState(
            activeMapPath = "/tmp/Zork1_House.gmp",
            currentRoomIndex = 2,
            visitedRooms = setOf(0, 2),
            autoFollowEnabled = true,
            showFullMap = true
        )
        val encoded = GueMapFollowStateJson.encode(fullState)
        val decoded = GueMapFollowStateJson.decode(encoded)
        assertTrue(decoded.showFullMap)
        assertEquals(setOf(0, 2), decoded.visitedRooms)
        assertEquals(2, decoded.currentRoomIndex)

        val legacyJson = """{"activeMapPath":"/tmp/Zork1_House.gmp","currentRoomIndex":0,"visitedRooms":[0]}"""
        val decodedLegacy = GueMapFollowStateJson.decode(legacyJson)
        assertFalse(decodedLegacy.showFullMap)
    }

    @Test
    fun fogHelper_andPathfinder_respectVisitedRoomsOnly() {
        val doc = GueMapDocument(
            name = "Fog Test",
            rooms = listOf(
                GueMapRoom(col = 0, row = 0, name = "West of House"),
                GueMapRoom(col = 4, row = 0, name = "", flags = GueRoomFlags.CORNER),
                GueMapRoom(col = 4, row = 4, name = "Behind House"),
                GueMapRoom(col = 8, row = 4, name = "", flags = GueRoomFlags.CORNER),
                GueMapRoom(col = 8, row = 8, name = "Dark Forest"),
                GueMapRoom(col = 0, row = 4, name = "Kitchen")
            ),
            edges = listOf(
                // 0 (West) -> corner 1 -> 2 (Behind House)
                GueMapEdge(room1 = 0, room2 = 1, end1 = GueRoomCorner.E, end2 = GueRoomCorner.CORNER),
                GueMapEdge(room1 = 1, room2 = 2, end1 = GueRoomCorner.CORNER, end2 = GueRoomCorner.N),
                // 2 (Behind House) -> corner 3 -> 4 (Dark Forest, unvisited)
                GueMapEdge(room1 = 2, room2 = 3, end1 = GueRoomCorner.E, end2 = GueRoomCorner.CORNER),
                GueMapEdge(room1 = 3, room2 = 4, end1 = GueRoomCorner.CORNER, end2 = GueRoomCorner.N),
                // 2 (Behind House) -> 5 (Kitchen, unvisited)
                GueMapEdge(room1 = 2, room2 = 5, end1 = GueRoomCorner.W, end2 = GueRoomCorner.E)
            )
        )

        val visited = setOf(0, 2)
        val visible = GueMapFogHelper.computeVisibleGraph(doc, visited)
        assertEquals(setOf(0, 1, 2), visible.visibleRooms)
        assertEquals(setOf(0, 1), visible.visibleEdgeIndices)

        val visitedExits = GueMapPathfinder.outgoingExits(doc, 2, allowedRooms = visited)
        assertEquals(1, visitedExits.size)
        assertEquals(0, visitedExits[0].toRoom)

        val fullExits = GueMapPathfinder.outgoingExits(doc, 2, allowedRooms = null)
        assertEquals(setOf(0, 4, 5), fullExits.map { it.toRoom }.toSet())

        val visitedRoute = GueMapPathfinder.findShortestPath(doc, 0, 2, allowedRooms = visited)
        assertEquals(1, visitedRoute.size)
        assertEquals(2, visitedRoute[0].toRoom)

        val blockedRoute = GueMapPathfinder.findShortestPath(doc, 0, 5, allowedRooms = visited)
        assertTrue(blockedRoute.isEmpty())

        // Routing between two visited rooms must not pass through an unvisited middle room
        val visitedWithoutMiddle = setOf(0, 5)
        val bypassedRoute = GueMapPathfinder.findShortestPath(doc, 0, 5, allowedRooms = visitedWithoutMiddle)
        assertTrue(bypassedRoute.isEmpty())
    }
}
