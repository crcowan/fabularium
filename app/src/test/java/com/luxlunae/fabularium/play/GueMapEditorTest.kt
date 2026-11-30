package com.luxlunae.fabularium.play

import com.luxlunae.glk.GLKConstants
import com.luxlunae.glk.repository.GlkMapperTelemetry
import com.luxlunae.glk.repository.GlkStyledRun
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class GueMapEditorTest {

    @Test
    fun createAddMoveConnectAndSave_roundTripsValidGmpFile() {
        var doc = GueMapEditor.createEmpty("Custom Zork", "Built on touch tablet")
        val (d1, r0) = GueMapEditor.addRoom(doc, col = 10, row = 10, name = "West of House", note = "Mailbox")
        val (d2, r1) = GueMapEditor.addRoom(d1, col = 15, row = 10, name = "Behind House")
        val (d3, r2) = GueMapEditor.addRoom(d2, col = 19, row = 6, name = "Attic")
        doc = d3

        // Add stub first, then verify connectRooms in same direction replaces the stub
        doc = GueMapEditor.addStubEdge(doc, fromRoom = r0, direction = GueRoomCorner.E, stubType = GueEdgeFlags.UNEXPLORED)
        assertTrue(doc.edges.any { it.isUnexplored && it.room1 == r0 })

        doc = GueMapEditor.connectRooms(doc, fromRoom = r0, toRoom = r1, direction = GueRoomCorner.E)
        assertFalse(doc.edges.any { it.isUnexplored && it.room1 == r0 })

        doc = GueMapEditor.connectRooms(
            doc = doc,
            fromRoom = r1,
            toRoom = r2,
            direction = GueRoomCorner.UP,
            oneWay = true,
            obstructed = true
        )
        doc = GueMapEditor.addStubEdge(doc, fromRoom = r2, direction = GueRoomCorner.W, stubType = GueEdgeFlags.NO_EXIT)
        doc = GueMapEditor.moveRoom(doc, r2, newCol = 20, newRow = 5)

        val tempDir = Files.createTempDirectory("guemap_editor_test").toFile()
        try {
            val mapFile = File(tempDir, "custom.gmp")
            val savedDoc = GueMapSessionStore.saveMapDocument(mapFile, doc)
            assertFalse(File(tempDir, "custom.gmp.tmp").exists())
            assertTrue(mapFile.isFile)

            val decoded = mapFile.inputStream().use { GueMapCodec.read(it) }
            assertEquals("Custom Zork", decoded.name)
            assertEquals(3, decoded.rooms.size)
            assertEquals("Attic", decoded.rooms[2].singleLineTitle)
            assertEquals(savedDoc.rooms[2].col, decoded.rooms[2].col)
            assertEquals(savedDoc.rooms[2].row, decoded.rooms[2].row)
            assertEquals(3, decoded.edges.size)

            val upEdge = decoded.edges[1]
            assertTrue(upEdge.isOneWay)
            assertTrue(upEdge.isObstructed)
            assertEquals(GueRoomCorner.UP, upEdge.effectiveDirection1)

            val stubEdge = decoded.edges[2]
            assertTrue(stubEdge.isNoExit)
            assertTrue(stubEdge.hasNoTarget)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun insertCornerOnEdge_preservesPathfindingAcrossBend() {
        var doc = GueMapEditor.createEmpty("Bend Test")
        val (d1, r0) = GueMapEditor.addRoom(doc, col = 6, row = 10, name = "Entry")
        val (d2, r1) = GueMapEditor.addRoom(d1, col = 16, row = 10, name = "Hall")
        doc = GueMapEditor.connectRooms(d2, fromRoom = r0, toRoom = r1, direction = GueRoomCorner.E)

        val inserted = GueMapEditor.insertCornerOnEdge(doc, edgeIndex = 0)
        assertNotNull(inserted)
        val (withCorner, cornerIdx) = inserted!!
        assertEquals(3, withCorner.rooms.size)
        assertTrue(withCorner.rooms[cornerIdx].isCorner)
        assertEquals(2, withCorner.edges.size)

        val exitsFromZero = GueMapPathfinder.outgoingExits(withCorner, r0)
        assertEquals(1, exitsFromZero.size)
        assertEquals(r1, exitsFromZero[0].toRoom)
        assertEquals(GueRoomCorner.E, exitsFromZero[0].direction)

        val route = GueMapPathfinder.findShortestPath(withCorner, r0, r1)
        assertEquals(1, route.size)
        assertEquals(r1, route[0].toRoom)
    }

    @Test
    fun deleteRoom_removesIncidentEdgesAndRemapsRemainingIndices() {
        var doc = GueMapEditor.createEmpty("Delete Test")
        val (d1, r0) = GueMapEditor.addRoom(doc, 5, 5, "Room 0")
        val (d2, r1) = GueMapEditor.addRoom(d1, 10, 5, "Room 1")
        val (d3, r2) = GueMapEditor.addRoom(d2, 15, 5, "Room 2")
        val (d4, r3) = GueMapEditor.addRoom(d3, 20, 5, "Room 3")
        doc = GueMapEditor.connectRooms(d4, r0, r1, GueRoomCorner.E)
        doc = GueMapEditor.connectRooms(doc, r1, r2, GueRoomCorner.E)
        doc = GueMapEditor.connectRooms(doc, r2, r3, GueRoomCorner.E)
        doc = GueMapEditor.addStubEdge(doc, fromRoom = r3, direction = GueRoomCorner.S, stubType = GueEdgeFlags.UNEXPLORED)

        val deleted = GueMapEditor.deleteRoom(
            doc = doc,
            roomIndex = r1,
            currentRoomIndex = r3,
            visitedRooms = setOf(r0, r1, r3)
        )

        assertEquals(listOf("Room 0", "Room 2", "Room 3"), deleted.document.rooms.map { it.singleLineTitle })
        assertEquals(2, deleted.document.edges.size)
        // Old r2 -> r3 edge must now be 1 -> 2
        val remappedEdge = deleted.document.edges[0]
        assertEquals(1, remappedEdge.room1)
        assertEquals(2, remappedEdge.room2)
        // Old stub on r3 must now belong to room 2 with room2 = 0
        val remappedStub = deleted.document.edges[1]
        assertTrue(remappedStub.hasNoTarget)
        assertEquals(2, remappedStub.room1)
        assertEquals(0, remappedStub.room2)
        // Tracking state remapped safely
        assertEquals(2, deleted.currentRoomIndex)
        assertEquals(setOf(0, 2), deleted.visitedRooms)

        val deletedCurrent = GueMapEditor.deleteRoom(
            doc = deleted.document,
            roomIndex = 2,
            currentRoomIndex = 2,
            visitedRooms = setOf(0, 2)
        )
        assertNull(deletedCurrent.currentRoomIndex)
        assertEquals(setOf(0), deletedCurrent.visitedRooms)
    }

    @Test
    fun findFreeGridPosition_andNormalizePositiveCoords_handleCollisionsAndNegativeOffsets() {
        var doc = GueMapEditor.createEmpty("Grid Test")
        doc = GueMapEditor.addRoom(doc, 10, 10, "A").first
        doc = GueMapEditor.addRoom(doc, 15, 10, "B").first

        val (freeC, freeR) = GueMapEditor.findFreeGridPosition(doc, desiredCol = 15, desiredRow = 10, stepCol = 5, stepRow = 0)
        assertEquals(20, freeC)
        assertEquals(10, freeR)

        val withNegative = doc.copy(
            rooms = doc.rooms + GueMapRoom(col = -3, row = -2, name = "NegRoom"),
            pages = listOf(GueMapPage(col = 1, row = 1))
        )
        val normalized = GueMapEditor.normalizePositiveCoords(withNegative)
        assertTrue(normalized.rooms.all { it.col >= 4 && it.topGrid >= 4 })
        // Page coordinate shifts by exact same delta as rooms
        val deltaCol = normalized.rooms[0].col - withNegative.rooms[0].col
        val deltaRow = normalized.rooms[0].row - withNegative.rooms[0].row
        assertEquals(1 + deltaCol, normalized.pages[0].col)
        assertEquals(1 + deltaRow, normalized.pages[0].row)
    }

    @Test
    fun extractRoomTitle_supportsStatusLinesAndStyledTextRuns() {
        assertEquals(
            "West of House",
            GueMapEditor.extractRoomTitle(
                statusLines = listOf("West of House          Score: 0    Moves: 1")
            )
        )
        assertEquals(
            "Living Room",
            GueMapEditor.extractRoomTitle(
                statusLines = listOf("   Living Room  10/25 ")
            )
        )
        // Falls back to styled Glk subheader/bold TextBuffer run when status grid has nothing
        val styledRuns = listOf(
            GlkStyledRun(
                text = "Score: 10",
                styleId = GLKConstants.style_Normal,
                textColor = 0xFF000000.toInt()
            ),
            GlkStyledRun(
                text = "The Enchanted Kitchen",
                styleId = GLKConstants.style_Subheader,
                textColor = 0xFF000000.toInt(),
                isBold = true
            ),
            GlkStyledRun(
                text = "A gleaming copper kettle hangs over the hearth.",
                styleId = GLKConstants.style_Normal,
                textColor = 0xFF000000.toInt()
            )
        )
        assertEquals(
            "The Enchanted Kitchen",
            GueMapEditor.extractRoomTitle(statusLines = emptyList(), deltaRuns = styledRuns)
        )
    }

    @Test
    fun autoMapStep_createsMovesUpgradesPlaceholderAndRelinksLoops() {
        var (doc, startIdx) = GueMapEditor.addRoom(
            GueMapEditor.createEmpty("AutoMap Test"),
            col = 10,
            row = 10,
            name = "West of House"
        )

        // 1. Blocked turn does not create any room
        val blocked = GueMapEditor.autoMapStep(
            doc = doc,
            currentRoomIndex = startIdx,
            command = "north",
            transcriptDelta = "You can't go that way.",
            statusLines = listOf("West of House  Score: 0")
        )
        assertEquals(GueMapEditor.AutoMapOutcome.Blocked, blocked)

        // 2. Successful unmapped movement creates Room 1 ("North of House")
        val stepNorth = GueMapEditor.autoMapStep(
            doc = doc,
            currentRoomIndex = startIdx,
            command = "n",
            transcriptDelta = "North of House\nYou are facing the north side of a white house.",
            statusLines = listOf("North of House  Score: 0")
        )
        assertTrue(stepNorth is GueMapEditor.AutoMapOutcome.CreatedRoom)
        val createdNorth = stepNorth as GueMapEditor.AutoMapOutcome.CreatedRoom
        assertEquals("North of House", createdNorth.title)
        assertEquals(1, createdNorth.newRoomIndex)
        assertNull(createdNorth.duplicateExistingRoomIndex)
        doc = createdNorth.updatedDoc

        // 3. Moving back South uses existing bidirectional edge cleanly
        val stepBackSouth = GueMapEditor.autoMapStep(
            doc = doc,
            currentRoomIndex = 1,
            command = "s",
            transcriptDelta = "West of House",
            statusLines = listOf("West of House  Score: 0")
        )
        assertTrue(stepBackSouth is GueMapEditor.AutoMapOutcome.MovedExisting)
        val movedBack = stepBackSouth as GueMapEditor.AutoMapOutcome.MovedExisting
        assertEquals(0, movedBack.newRoomIndex)
        assertNull(movedBack.updatedDoc)

        // 4. Placeholder title ("Room #2") gets upgraded when stepping into it with a status title
        doc = GueMapEditor.updateRoomMetadata(doc, 1, "Room #2", "", hasBorder = true)
        val moveIntoPlaceholder = GueMapEditor.autoMapStep(
            doc = doc,
            currentRoomIndex = 0,
            command = "n",
            transcriptDelta = "North of House",
            statusLines = listOf("North of House  Score: 0")
        )
        assertTrue(moveIntoPlaceholder is GueMapEditor.AutoMapOutcome.MovedExisting)
        val upgraded = moveIntoPlaceholder as GueMapEditor.AutoMapOutcome.MovedExisting
        val upgradedDoc = requireNotNull(upgraded.updatedDoc)
        assertEquals("North of House", upgradedDoc.rooms[1].singleLineTitle)
        doc = upgradedDoc

        // 5. Loop closure detection: move East from room 1 into "West of House" (duplicate of room 0)
        val loopStep = GueMapEditor.autoMapStep(
            doc = doc,
            currentRoomIndex = 1,
            command = "e",
            transcriptDelta = "West of House",
            statusLines = listOf("West of House  Score: 0")
        )
        assertTrue(loopStep is GueMapEditor.AutoMapOutcome.CreatedRoom)
        val createdLoop = loopStep as GueMapEditor.AutoMapOutcome.CreatedRoom
        assertEquals(0, createdLoop.duplicateExistingRoomIndex)

        val relinked = GueMapEditor.relinkCreatedRoomToExisting(
            doc = createdLoop.updatedDoc,
            fromRoomIndex = 1,
            createdRoomIndex = createdLoop.newRoomIndex,
            existingTargetRoomIndex = 0,
            direction = createdLoop.direction,
            visitedRooms = setOf(0, 1, createdLoop.newRoomIndex)
        )
        assertEquals(2, relinked.document.rooms.size)
        assertEquals(0, relinked.currentRoomIndex)
        val eastExit = GueMapPathfinder.outgoingExits(relinked.document, 1).firstOrNull { it.direction == GueRoomCorner.E }
        assertNotNull(eastExit)
        assertEquals(0, eastExit!!.toRoom)
    }

    @Test
    fun followStateJson_roundTripsAutoMapEnabledFlag() {
        assertFalse(GueMapFollowState().autoMapEnabled)
        val state = GueMapFollowState(
            activeMapPath = "/tmp/custom.gmp",
            currentRoomIndex = 3,
            visitedRooms = setOf(0, 1, 3),
            autoFollowEnabled = true,
            showFullMap = false,
            autoMapEnabled = true
        )
        val decoded = GueMapFollowStateJson.decode(GueMapFollowStateJson.encode(state))
        assertTrue(decoded.autoMapEnabled)
        assertFalse(decoded.showFullMap)
        assertEquals(3, decoded.currentRoomIndex)

        val withoutAutoMapKey = """{"activeMapPath":"/tmp/a.gmp","currentRoomIndex":0,"visitedRooms":[0]}"""
        assertFalse(GueMapFollowStateJson.decode(withoutAutoMapKey).autoMapEnabled)
    }

    @Test
    fun fromCommand_recognizesNaturalEntryExitPhrasesAndIgnoresNonMovement() {
        assertEquals(GueRoomCorner.IN, GueRoomCorner.fromCommand("enter window"))
        assertEquals(GueRoomCorner.IN, GueRoomCorner.fromCommand("go through the window"))
        assertEquals(GueRoomCorner.IN, GueRoomCorner.fromCommand("climb through window"))
        assertEquals(GueRoomCorner.IN, GueRoomCorner.fromCommand("climb in window"))
        assertEquals(GueRoomCorner.IN, GueRoomCorner.fromCommand("enter house"))
        assertEquals(GueRoomCorner.IN, GueRoomCorner.fromCommand("get in boat"))
        assertEquals(GueRoomCorner.OUT, GueRoomCorner.fromCommand("get out"))
        assertEquals(GueRoomCorner.OUT, GueRoomCorner.fromCommand("exit house"))
        assertEquals(GueRoomCorner.OUT, GueRoomCorner.fromCommand("go outside"))
        assertEquals(GueRoomCorner.UP, GueRoomCorner.fromCommand("climb tree"))
        assertEquals(GueRoomCorner.W, GueRoomCorner.fromCommand("walk west"))

        assertNull(GueRoomCorner.fromCommand("open window"))
        assertNull(GueRoomCorner.fromCommand("look in mailbox"))
        assertNull(GueRoomCorner.fromCommand("get lamp"))
        assertNull(GueRoomCorner.fromCommand("put sword in case"))
        assertNull(GueRoomCorner.fromCommand("leave knife"))
    }

    @Test
    fun autoFollowAndAutoMap_zorkEnterWindowTransitionsAcrossEdgeVariants() {
        // Case 1: Existing Zork map connects Behind House -> Kitchen via West edge
        val docWest = GueMapDocument(
            name = "Zork 1",
            rooms = listOf(
                GueMapRoom(col = 15, row = 10, name = "Behind House"),
                GueMapRoom(col = 10, row = 10, name = "Kitchen")
            ),
            edges = listOf(
                GueMapEdge(room1 = 0, room2 = 1, end1 = GueRoomCorner.W, end2 = GueRoomCorner.E)
            )
        )

        // Opening the window does not advance the map
        val openDecision = GueMapAutoFollowEngine.evaluateTurn(
            doc = docWest,
            currentRoomIndex = 0,
            command = "open window",
            transcriptDelta = "With great effort, you open the window far enough to allow entry.",
            statusLines = listOf("Behind House   Score: 0   Moves: 3")
        )
        assertEquals(GueMapAutoFollowEngine.FollowDecision.Ignored, openDecision)

        // Closed window blocks movement
        val blockedDecision = GueMapAutoFollowEngine.evaluateTurn(
            doc = docWest,
            currentRoomIndex = 0,
            command = "enter window",
            transcriptDelta = "The kitchen window is closed.",
            statusLines = listOf("Behind House   Score: 0   Moves: 3")
        )
        assertEquals(GueMapAutoFollowEngine.FollowDecision.Blocked, blockedDecision)

        // Entering through open window via "enter window" follows the West edge to Kitchen
        val enterDecision = GueMapAutoFollowEngine.evaluateTurn(
            doc = docWest,
            currentRoomIndex = 0,
            command = "enter window",
            transcriptDelta = "Kitchen\nYou are in the kitchen of the white house.",
            statusLines = listOf("Kitchen   Score: 10   Moves: 4")
        )
        assertTrue(enterDecision is GueMapAutoFollowEngine.FollowDecision.Moved)
        assertEquals(1, (enterDecision as GueMapAutoFollowEngine.FollowDecision.Moved).newRoomIndex)

        // Works even when no direct edge connects Behind House -> Kitchen (status bar match)
        val unlinkedDoc = docWest.copy(edges = emptyList())
        val unlinkedDecision = GueMapAutoFollowEngine.evaluateTurn(
            doc = unlinkedDoc,
            currentRoomIndex = 0,
            command = "go through window",
            transcriptDelta = "Kitchen",
            statusLines = listOf("Kitchen   Score: 10   Moves: 4")
        )
        assertTrue(unlinkedDecision is GueMapAutoFollowEngine.FollowDecision.Moved)
        assertEquals(1, (unlinkedDecision as GueMapAutoFollowEngine.FollowDecision.Moved).newRoomIndex)

        // Auto-Map creates Kitchen via IN when unmapped, or moves if already adjacent via West
        val autoFollowExisting = GueMapEditor.autoMapStep(
            doc = docWest,
            currentRoomIndex = 0,
            command = "enter window",
            transcriptDelta = "Kitchen",
            statusLines = listOf("Kitchen   Score: 10   Moves: 4")
        )
        assertTrue(autoFollowExisting is GueMapEditor.AutoMapOutcome.MovedExisting)
        assertEquals(1, (autoFollowExisting as GueMapEditor.AutoMapOutcome.MovedExisting).newRoomIndex)

        val autoCreateKitchen = GueMapEditor.autoMapStep(
            doc = docWest.copy(rooms = listOf(docWest.rooms[0]), edges = emptyList()),
            currentRoomIndex = 0,
            command = "enter window",
            transcriptDelta = "Kitchen",
            statusLines = listOf("Kitchen   Score: 10   Moves: 4")
        )
        assertTrue(autoCreateKitchen is GueMapEditor.AutoMapOutcome.CreatedRoom)
        assertEquals("Kitchen", (autoCreateKitchen as GueMapEditor.AutoMapOutcome.CreatedRoom).title)
        assertEquals(GueRoomCorner.IN, autoCreateKitchen.direction)
    }

    @Test
    fun vehicleAndPostureSuffixes_stripCleanlyAcrossStatusAndAutoMap() {
        val doc = GueMapDocument(
            name = "Zork River",
            rooms = listOf(
                GueMapRoom(col = 10, row = 10, name = "Dam Base"),
                GueMapRoom(col = 10, row = 15, name = "Frigid River"),
                GueMapRoom(col = 15, row = 15, name = "Clearing, Near House"),
                GueMapRoom(col = 15, row = 20, name = "River Bank")
            )
        )

        val boatMatch = GueMapAutoFollowEngine.matchRoomFromStatus(
            doc = doc,
            statusLines = listOf("Dam Base, in the magic boat   Score: 0   Moves: 15")
        )
        assertNotNull(boatMatch)
        assertEquals(0, boatMatch!!.roomIndex)
        assertTrue(boatMatch.isExact)

        val parenMatch = GueMapAutoFollowEngine.matchRoomFromStatus(
            doc = doc,
            statusLines = listOf("River Bank (in the canoe)   Score: 5   Moves: 22")
        )
        assertNotNull(parenMatch)
        assertEquals(3, parenMatch!!.roomIndex)

        val commaRoomMatch = GueMapAutoFollowEngine.matchRoomFromStatus(
            doc = doc,
            statusLines = listOf("Clearing, Near House   Score: 5   Moves: 25")
        )
        assertNotNull(commaRoomMatch)
        assertEquals(2, commaRoomMatch!!.roomIndex)

        assertEquals(
            "Dam Base",
            GueMapEditor.extractRoomTitle(listOf("Dam Base, in the magic boat   Score: 0   Moves: 15"))
        )
        assertEquals(
            "Kitchen",
            GueMapEditor.extractRoomTitle(listOf("Kitchen (on the wooden stool)"))
        )
    }

    @Test
    fun telemetryFollowAndAutoMap_disambiguateDuplicatesBlockUnmovedAndAllowDarkEntry() {
        val doc = GueMapDocument(
            name = "Zork Forest & Cellar",
            rooms = listOf(
                GueMapRoom(col = 5, row = 5, name = "Forest"),
                GueMapRoom(col = 10, row = 5, name = "Clearing"),
                GueMapRoom(col = 15, row = 5, name = "Forest"),
                GueMapRoom(col = 10, row = 10, name = "Cellar")
            ),
            edges = listOf(
                GueMapEdge(room1 = 0, room2 = 1, end1 = GueRoomCorner.E, end2 = GueRoomCorner.W),
                GueMapEdge(room1 = 1, room2 = 2, end1 = GueRoomCorner.E, end2 = GueRoomCorner.W),
                GueMapEdge(room1 = 1, room2 = 3, end1 = GueRoomCorner.DOWN, end2 = GueRoomCorner.UP)
            )
        )

        val caps = GlkMapperTelemetry.CAP_ROOM_ID or GlkMapperTelemetry.CAP_ROOM_NAME or GlkMapperTelemetry.CAP_EPOCH_COUNTS
        val bindings = mapOf("z:92" to 0, "z:95" to 1, "z:105" to 2, "z:194" to 3)

        // 1. Telemetry roomKey distinguishes duplicate "Forest" z:105 from z:92 even without direct edge
        val moveDupForest = GueMapAutoFollowEngine.evaluateTurn(
            doc = doc,
            currentRoomIndex = 0,
            command = "s",
            transcriptDelta = "Forest\nThis is a dimly lit forest.",
            statusLines = listOf("Forest"),
            telemetry = GlkMapperTelemetry(
                capabilities = caps,
                roomId = 105,
                roomKey = "z:105",
                roomName = "Forest"
            ),
            roomKeyToIndex = bindings,
            previousRoomKey = "z:92"
        )
        assertTrue(moveDupForest is GueMapAutoFollowEngine.FollowDecision.Moved)
        assertEquals(2, (moveDupForest as GueMapAutoFollowEngine.FollowDecision.Moved).newRoomIndex)

        // 2. Unchanged VM roomKey blocks non-standard refusal text in both Follow and Auto-Map
        val customRefusal = "A spectral warden silently bars your passage east."
        val sameKeyTelemetry = GlkMapperTelemetry(
            capabilities = caps,
            roomId = 92,
            roomKey = "z:92",
            roomName = "Forest"
        )
        val blockedFollow = GueMapAutoFollowEngine.evaluateTurn(
            doc = doc,
            currentRoomIndex = 0,
            command = "e",
            transcriptDelta = customRefusal,
            statusLines = listOf("Forest"),
            telemetry = sameKeyTelemetry,
            roomKeyToIndex = bindings,
            previousRoomKey = "z:92"
        )
        assertEquals(GueMapAutoFollowEngine.FollowDecision.Blocked, blockedFollow)

        val blockedAutoMap = GueMapEditor.autoMapStep(
            doc = doc,
            currentRoomIndex = 0,
            command = "n",
            transcriptDelta = customRefusal,
            statusLines = listOf("Forest"),
            telemetry = sameKeyTelemetry,
            roomKeyToIndex = bindings,
            previousRoomKey = "z:92"
        )
        assertEquals(GueMapEditor.AutoMapOutcome.Blocked, blockedAutoMap)

        // 3. Entering pitch darkness changes VM roomKey, so "pitch dark" does not falsely block movement
        val darkRoomMove = GueMapAutoFollowEngine.evaluateTurn(
            doc = doc,
            currentRoomIndex = 1,
            command = "d",
            transcriptDelta = "It is pitch dark. You are likely to be eaten by a grue.",
            statusLines = listOf("Darkness"),
            telemetry = GlkMapperTelemetry(
                capabilities = caps,
                roomId = 194,
                roomKey = "z:194",
                roomName = "Cellar"
            ),
            roomKeyToIndex = bindings,
            previousRoomKey = "z:95"
        )
        assertTrue(darkRoomMove is GueMapAutoFollowEngine.FollowDecision.Moved)
        assertEquals(3, (darkRoomMove as GueMapAutoFollowEngine.FollowDecision.Moved).newRoomIndex)

        // 4. Auto-Map uses roomKeyToIndex to flag loops back to known duplicate room index
        val autoMapLoop = GueMapEditor.autoMapStep(
            doc = doc,
            currentRoomIndex = 0,
            command = "n",
            transcriptDelta = "Forest",
            statusLines = listOf("Forest"),
            telemetry = GlkMapperTelemetry(
                capabilities = caps,
                roomId = 105,
                roomKey = "z:105",
                roomName = "Forest"
            ),
            roomKeyToIndex = bindings,
            previousRoomKey = "z:92"
        )
        assertTrue(autoMapLoop is GueMapEditor.AutoMapOutcome.CreatedRoom)
        assertEquals(2, (autoMapLoop as GueMapEditor.AutoMapOutcome.CreatedRoom).duplicateExistingRoomIndex)
    }

    @Test
    fun followStateAndSaveSlotsJson_preservePrefsBindingsAndResetEphemeralProgress() {
        val state = GueMapFollowState(
            activeMapPath = "/storage/emulated/0/Fabularium/Zork/maps/zork1.gmp",
            currentRoomIndex = 7,
            visitedRooms = setOf(0, 2, 7),
            autoFollowEnabled = true,
            showFullMap = true,
            autoMapEnabled = false,
            roomKeyBindings = mapOf("z:180" to 0, "z:194" to 7)
        )
        val encoded = GueMapFollowStateJson.encode(state)
        val decoded = GueMapFollowStateJson.decode(encoded)
        assertEquals(state, decoded)

        val cleared = decoded.clearSessionProgress()
        assertNull(cleared.currentRoomIndex)
        assertTrue(cleared.visitedRooms.isEmpty())
        assertEquals(state.activeMapPath, cleared.activeMapPath)
        assertEquals(state.showFullMap, cleared.showFullMap)
        assertEquals(state.roomKeyBindings, cleared.roomKeyBindings)

        val slots = listOf(
            GueMapSaveSlotSnapshot(
                saveKey = "quick_save.glksave",
                mapPath = "/maps/zork1.gmp",
                currentRoomIndex = 4,
                visitedRooms = setOf(0, 1, 4),
                roomKey = "z:172"
            ),
            GueMapSaveSlotSnapshot(
                saveKey = "endgame.glksave",
                mapPath = "/maps/zork_end.gmp",
                currentRoomIndex = 2,
                visitedRooms = setOf(0, 2),
                roomKey = ""
            )
        )
        val decodedSlots = GueMapSaveSlotsJson.decode(GueMapSaveSlotsJson.encode(slots))
        assertEquals(slots, decodedSlots)
        assertEquals("quick_save.glksave", GueMapSaveSlotsJson.normalizeSaveKey("/data/user/0/app/QUICK_SAVE.glksave"))
    }

    @Test
    fun multiLineGueMapTitlesAndConstantG0Safety_followCleanlyAndGateWritability() {
        val doc = GueMapDocument(
            name = "Zork Multi-Line Map",
            rooms = listOf(
                GueMapRoom(col = 5, row = 10, name = "West of House\n(Mailbox)"),
                GueMapRoom(col = 10, row = 10, name = "Kitchen\n(Window)"),
                GueMapRoom(col = 10, row = 5, name = "Attic\n(Rope, Knife)")
            ),
            edges = listOf(
                GueMapEdge(room1 = 0, room2 = 1, end1 = GueRoomCorner.E, end2 = GueRoomCorner.W),
                GueMapEdge(room1 = 1, room2 = 2, end1 = GueRoomCorner.UP, end2 = GueRoomCorner.DOWN)
            )
        )

        // Short multi-line room name ("Attic", 5 chars) and long multi-line title both match line 1 as exact
        val westMatch = GueMapAutoFollowEngine.matchRoomFromStatus(doc, listOf("West of House   Score: 0   Moves: 1"))
        assertNotNull(westMatch)
        assertEquals(0, westMatch!!.roomIndex)
        assertTrue(westMatch.isExact)

        val atticMatch = GueMapAutoFollowEngine.matchRoomFromStatus(doc, listOf("Attic   Score: 10   Moves: 5"))
        assertNotNull(atticMatch)
        assertEquals(2, atticMatch!!.roomIndex)
        assertTrue(atticMatch.isExact)

        // Even when a Z5 story's Global 0 holds a non-room constant ("z:15"), status change still advances the map
        val constantG0 = GlkMapperTelemetry(
            capabilities = GlkMapperTelemetry.CAP_ROOM_ID or GlkMapperTelemetry.CAP_ROOM_NAME,
            roomId = 15,
            roomKey = "z:15",
            roomName = "Adventurer"
        )
        val decision = GueMapAutoFollowEngine.evaluateTurn(
            doc = doc,
            currentRoomIndex = 1,
            command = "u",
            transcriptDelta = "Attic\nThis is the attic.",
            statusLines = listOf("Attic   Score: 10   Moves: 6"),
            telemetry = constantG0,
            roomKeyToIndex = mapOf("z:15" to 0),
            previousRoomKey = "z:15"
        )
        assertTrue(decision is GueMapAutoFollowEngine.FollowDecision.Moved)
        assertEquals(2, (decision as GueMapAutoFollowEngine.FollowDecision.Moved).newRoomIndex)

        val decisionNoPrevKey = GueMapAutoFollowEngine.evaluateTurn(
            doc = doc,
            currentRoomIndex = 1,
            command = "u",
            transcriptDelta = "Attic\nThis is the attic.",
            statusLines = listOf("Attic   Score: 10   Moves: 6"),
            telemetry = constantG0,
            roomKeyToIndex = mapOf("z:15" to 0),
            previousRoomKey = ""
        )
        assertTrue(decisionNoPrevKey is GueMapAutoFollowEngine.FollowDecision.Moved)
        assertEquals(2, (decisionNoPrevKey as GueMapAutoFollowEngine.FollowDecision.Moved).newRoomIndex)

        // Writability helper gates edit mode cleanly
        assertFalse(GueMapSessionStore.isMapFileEditable(null))
        val tmp = Files.createTempDirectory("gmp_writable_test").toFile()
        try {
            val writable = File(tmp, "custom.gmp").apply { writeBytes(byteArrayOf(1, 2, 3)) }
            assertTrue(GueMapSessionStore.isMapFileEditable(writable))
        } finally {
            tmp.deleteRecursively()
        }
    }

    @Test
    fun saveAsForDownloadedMap_writesCopyToMapsDirWithoutModifyingOriginal() {
        val tmpRoot = Files.createTempDirectory("gmp_save_as_test").toFile()
        try {
            val docsDir = File(tmpRoot, "docs/Zork_Trilogy").apply { mkdirs() }
            val mapsDir = File(tmpRoot, "maps").apply { mkdirs() }
            val originalFile = File(docsDir, "Zork1_House.gmp")
            val originalDoc = GueMapDocument(
                name = "Zork I",
                rooms = listOf(GueMapRoom(col = 5, row = 5, name = "West of House", note = "Mailbox")),
                edges = emptyList()
            )
            val persistedOriginal = GueMapSessionStore.saveMapDocument(originalFile, originalDoc)
            val originalBytes = originalFile.readBytes()

            // Downloaded maps in docs/ are protected originals; files in maps/ are custom-owned
            assertFalse(GueMapSessionStore.isMapFileInsideMapsDirs(originalFile, listOf(mapsDir)))

            val editedDoc = GueMapEditor.updateRoomMetadata(
                doc = persistedOriginal,
                roomIndex = 0,
                name = "West of House",
                note = "Mailbox with leaflet",
                hasBorder = true
            )
            val suggestedName = GueMapSessionStore.suggestSaveAsFileName(originalFile, editedDoc, "Zork I")
            assertEquals("Zork1_House_custom.gmp", suggestedName)

            val (copy1, savedDoc1) = GueMapSessionStore.writeUniqueMapFileInDir(
                targetDir = mapsDir,
                requestedName = suggestedName,
                mapTitle = "Zork I (Custom)",
                initialDoc = editedDoc
            )
            assertEquals("Zork1_House_custom.gmp", copy1.name)
            assertTrue(GueMapSessionStore.isMapFileInsideMapsDirs(copy1, listOf(mapsDir)))
            assertEquals("Zork I (Custom)", savedDoc1.name)
            assertEquals("Mailbox with leaflet", savedDoc1.rooms[0].note)

            // Saving again with same suggested name creates a unique file instead of clobbering
            val (copy2, _) = GueMapSessionStore.writeUniqueMapFileInDir(
                targetDir = mapsDir,
                requestedName = suggestedName,
                mapTitle = "Zork I (Custom)",
                initialDoc = editedDoc
            )
            assertEquals("Zork1_House_custom_2.gmp", copy2.name)

            // Original downloaded file stays byte-for-byte unchanged
            assertTrue(originalBytes.contentEquals(originalFile.readBytes()))
        } finally {
            tmpRoot.deleteRecursively()
        }
    }

    @Test
    fun findBestMapMatchForStatus_usesCachedParseAndRefreshesAfterSave() {
        val tmpRoot = Files.createTempDirectory("gmp_cache_test").toFile()
        try {
            val mapFile = File(tmpRoot, "cached_map.gmp")
            val initialDoc = GueMapDocument(
                name = "Zork I",
                rooms = listOf(GueMapRoom(col = 4, row = 4, name = "West of House", note = "Mailbox")),
                edges = emptyList()
            )
            GueMapSessionStore.saveMapDocument(mapFile, initialDoc)
            val docInfo = LocalGameDoc(
                filePath = mapFile.absolutePath,
                displayName = mapFile.name,
                relativePath = mapFile.name,
                category = GameDocCategory.MAP,
                sizeBytes = mapFile.length(),
                isGameSpecific = true
            )

            val match1 = GueMapSessionStore.findBestMapMatchForStatus(
                maps = listOf(docInfo),
                statusLines = listOf("West of House   Score: 0")
            )
            val match2 = GueMapSessionStore.findBestMapMatchForStatus(
                maps = listOf(docInfo),
                statusLines = listOf("West of House   Score: 0")
            )
            assertNotNull(match1)
            assertNotNull(match2)
            assertEquals(0, match1!!.matchedRoomIndex)
            assertTrue(match1.isExactMatch)
            assertEquals("Mailbox", match1.document.rooms[0].note)
            org.junit.Assert.assertSame(match1.document, match2!!.document)

            val updatedDoc = initialDoc.copy(
                rooms = initialDoc.rooms + GueMapRoom(col = 8, row = 4, name = "Attic", note = "Darkness")
            )
            GueMapSessionStore.saveMapDocument(mapFile, updatedDoc)
            val match3 = GueMapSessionStore.findBestMapMatchForStatus(
                maps = listOf(docInfo.copy(sizeBytes = mapFile.length())),
                statusLines = listOf("Attic   Score: 10")
            )
            assertNotNull(match3)
            assertEquals(1, match3!!.matchedRoomIndex)
            assertTrue(match3.isExactMatch)
            assertEquals("Darkness", match3.document.rooms[1].note)
        } finally {
            tmpRoot.deleteRecursively()
        }
    }
}
