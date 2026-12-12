package tr.cevre

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import okio.Buffer
import org.junit.Assert.*
import org.junit.Test

class WalkProposalTest {
    private fun car(impact: String = "partial", detail: String = "Kaldırımda bir araç var") =
        Finding("araç", Relation.path, false, null,
            spatial = SpatialRole(Priority.P1, "orta", detail, 1, "occupies", impact))

    private val wall = Finding("duvar", Relation.other, false, null,
        spatial = SpatialRole(Priority.P2, "sağ", "Sağda duvar var", 1, "bounds"))

    private fun view(vararg findings: Finding) = Scene(true, "", findings.toList())

    @Test fun reserveUntilCompletionAndRetryOnlyAfterAFreshObservation() {
        val memory = SceneMemory()
        val scene = view(wall, car())
        val first = requireNotNull(memory.propose(scene, 1000))
        assertTrue(first.urgent)
        assertEquals("Kaldırımda bir araç var. Sağda duvar var.", first.text)
        assertNull(memory.propose(scene, 2000))
        first.finish(false)
        assertFalse(first.current)
        assertNull(memory.propose(scene, 2000))
        val retry = requireNotNull(memory.propose(scene, 3000))
        first.finish(true)
        assertTrue(retry.current)
        retry.finish(true)
        retry.finish(false)
        assertNull(memory.propose(scene, 4000))
    }

    @Test fun escalationInvalidatesOldDeliveryWithoutRepeatingForWordingChanges() {
        val memory = SceneMemory()
        val initial = requireNotNull(memory.propose(view(car()), 1000))
        val blocked = view(car("full", "Araç geçişi tamamen kaplıyor"))
        val new = requireNotNull(memory.propose(blocked, 2000))
        assertFalse(initial.current)
        initial.finish(true)
        assertTrue(new.current)
        new.finish(false)
        val retry = requireNotNull(memory.propose(blocked, 3000))
        retry.finish(true)
        assertNull(memory.propose(view(car("unknown")), 4000))
        assertNull(memory.propose(view(car("full", "Geçişte araç bulunuyor")), 5000))
        assertNull(memory.propose(view(car("partial")), 6000))
        assertNotNull(memory.propose(blocked, 7000))
    }

    @Test fun missingItemsInvalidateReservationsAndConfirmedItemsRequireTwoMisses() {
        val memory = SceneMemory()
        val scene = view(car())
        val first = requireNotNull(memory.propose(scene, 1000))
        assertNull(memory.propose(view(), 2000))
        assertFalse(first.current)
        val next = requireNotNull(memory.propose(scene, 3000))
        first.finish(true)
        assertTrue(next.current)
        next.finish(true)
        assertNull(memory.propose(view(), 4000))
        assertNull(memory.propose(scene, 5000))
        assertNull(memory.propose(view(), 6000))
        assertNull(memory.propose(view(), 7000))
        assertNotNull(memory.propose(scene, 8000))
    }

    @Test fun weakerEvidenceWithdrawsAnUnspokenStrongAssertion() {
        val memory = SceneMemory()
        val full = requireNotNull(memory.propose(view(car("full", "Araç geçişi tamamen kaplıyor")), 1000))
        val partial = requireNotNull(memory.propose(view(car()), 2000))
        assertFalse(full.current)
        val uncertain = requireNotNull(memory.propose(view(car().copy(uncertain = true)), 3000))
        assertFalse(partial.current)
        assertTrue(uncertain.text.contains("Belirsiz"))
        full.finish(true)
        partial.finish(true)
        assertTrue(uncertain.current)
    }

    @Test fun unclearFramesAlsoRespectDeliveryAndCancelOldFindings() {
        val memory = SceneMemory()
        val scene = view(car())
        val stale = requireNotNull(memory.propose(scene, 1000))
        val poor = Scene(false, "", emptyList())
        val notice = requireNotNull(memory.propose(poor, 2000))
        assertFalse(stale.current)
        assertFalse(notice.urgent)
        notice.finish(false)
        requireNotNull(memory.propose(poor, 3000)).finish(true)
        assertNull(memory.propose(poor, 4000))
        assertTrue(requireNotNull(memory.propose(scene, 5000)).urgent)
    }

    @Test fun neverTruncateOrConfirmAnOmittedFinding() {
        val memory = SceneMemory()
        val detail = "Kaldırımın bir bölümünü araç kaplıyor. ".repeat(3).trim()
        val boundary = wall.copy(spatial = wall.spatial!!.copy(
            detail = "Sağ tarafta uzanan yüksek duvar geçiş alanını sınırlıyor"))
        val scene = view(boundary, car(detail = detail))
        val direct = requireNotNull(memory.propose(scene, 1000))
        assertEquals(detail, direct.text)
        direct.finish(true)
        val context = requireNotNull(memory.propose(scene, 2000))
        assertFalse(context.urgent)
        assertEquals(boundary.spatial!!.detail + ".", context.text)
        context.finish(true)
        assertNull(memory.propose(scene, 3000))
    }

    @Test fun impactIsJourneySpecificOnRestAndLiveAndLegacyRepliesStillParse() {
        val options = SpatialOptions(journey = true)
        val provider = Gemini("fixture", Model.LITE, Model.LITE.level).apply { this.options = options }
        val request = provider.request(byteArrayOf(1), Mode.AUTO, "test")
        val buffer = Buffer()
        request.body!!.writeTo(buffer)
        val config = Json.parseToJsonElement(buffer.readUtf8()).jsonObject.getValue("generationConfig").jsonObject
        assertEquals(SpatialPrompt.schema(false, true), config["responseJsonSchema"])
        assertTrue(config.toString().contains("\"impact\""))
        assertTrue(LiveWire.setup(options).toString().contains("\"impact\""))
        assertFalse(LiveWire.setup(SpatialOptions()).toString().contains("\"impact\""))
        val legacy = """{"version":"3","visibility":"good","objects":[{"p":"P1","zone":"orta","name":"araç","count":1,"detail":"Önde araç var","link":"occupies","uncertain":false}]}"""
        val full = legacy.replace("\"count\":1", "\"count\":1,\"impact\":\"full\"")
        assertEquals("unknown", SceneParser.parse(legacy).items.single().spatial!!.impact)
        assertEquals("full", SceneParser.parse(full).items.single().spatial!!.impact)
        assertTrue(runCatching { SceneParser.parse(full.replace("full", "invalid")) }.isFailure)
    }
}
