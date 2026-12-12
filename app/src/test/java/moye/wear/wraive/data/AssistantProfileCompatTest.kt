package moye.wear.wraive.data

import com.google.gson.GsonBuilder
import moye.wear.wraive.model.AssistantProfile
import moye.wear.wraive.model.ReasoningEffort
import moye.wear.wraive.model.normalized
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

/**
 * Regression coverage for rows persisted before AssistantProfile gained
 * reasoning fields: Gson bypasses Kotlin defaults, copy() then crashes on the
 * null enum. See the "创建助手" crash (NPE in AssistantProfile.copy).
 */
class AssistantProfileCompatTest {

    private val gson = GsonBuilder().serializeNulls().create()

    @Test
    fun legacyPayloadWithoutReasoningEffortCrashesRawCopy() {
        val raw = gson.fromJson(LEGACY_JSON, AssistantProfile::class.java)

        assertNull(raw.reasoningEffort)
        assertNull(raw.description)
        assertThrows(NullPointerException::class.java) { raw.copy(name = "新助手") }
    }

    @Test
    fun normalizedRepairsEveryFieldMissingFromLegacyPayload() {
        val repaired = gson.fromJson(LEGACY_JSON, AssistantProfile::class.java).normalized()

        assertEquals("legacy-1", repaired.id)
        assertEquals("老助手", repaired.name)
        assertEquals("", repaired.description)
        assertEquals("", repaired.systemPrompt)
        assertEquals(ReasoningEffort.HIGH, repaired.reasoningEffort)
        assertEquals(emptySet<String>(), repaired.worldBookIds)
        assertEquals(emptySet<String>(), repaired.mcpServerIds)
        assertEquals(emptyMap<String, String>(), repaired.customHeaders)
        assertEquals(emptyMap<String, Any?>(), repaired.customBody)
        assertEquals("1024x1024", repaired.imageSize)
        assertEquals("auto", repaired.imageQuality)
        assertEquals(1, repaired.imageCount)
    }

    @Test
    fun normalizedKeepsExplicitEffort() {
        // Seed the explicit effort in the legacy payload before deserializing.
        // Calling copy() before normalized() crashes on unrelated missing fields,
        // preventing this test from reaching the behavior it is meant to verify.
        val payload = com.google.gson.JsonParser.parseString(LEGACY_JSON).asJsonObject.apply {
            addProperty("reasoningEffort", ReasoningEffort.MAX.name)
        }
        val repaired = gson.fromJson(payload, AssistantProfile::class.java).normalized()

        assertEquals(ReasoningEffort.MAX, repaired.reasoningEffort)
    }

    private companion object {
        // Payload shape written by releases that predate reasoningEffort.
        const val LEGACY_JSON = """
            {
              "id": "legacy-1",
              "name": "老助手",
              "avatarUri": null,
              "model": null,
              "temperature": 0.7,
              "topP": 1.0,
              "maxOutputTokens": null,
              "reasoningEnabled": true,
              "webSearchEnabled": false,
              "searchProviderId": null,
              "memoryEnabled": true,
              "autoMemoryExtraction": false,
              "sortOrder": 0
            }
        """
    }
}
