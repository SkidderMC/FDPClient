package net.ccbluex.liquidbounce.utils.rotation.ai

import net.ccbluex.liquidbounce.utils.io.DirectoryWatchService
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.Base64
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class OnnxModelTest {
    @get:Rule val directory = TemporaryFolder()

    // Generated with ONNX helper, opset 13. Flatten(frames) -> Gather(axis=1, indices=[0,1]).
    private val sequence = "CAg6nAEKFwoGZnJhbWVzEgRmbGF0IgdGbGF0dGVuCi4KBGZsYXQKB2luZGljZXMSCHJvdGF0aW9uIgZHYXRoZXIqCwoEYXhpcxgBoAECEgR0ZXN0KhEIAhAHOgIAAUIHaW5kaWNlc1ocCgZmcmFtZXMSEgoQCAESDAoCCAEKAggKCgIIHGIaCghyb3RhdGlvbhIOCgwIARIICgIIAQoCCAJCBAoAEA0="
    private val flat = "CAg6mQEKFwoGZnJhbWVzEgRmbGF0IgdGbGF0dGVuCi4KBGZsYXQKB2luZGljZXMSCHJvdGF0aW9uIgZHYXRoZXIqCwoEYXhpcxgBoAECEgR0ZXN0KhEIAhAHOgIAAUIHaW5kaWNlc1oZCgZmcmFtZXMSDwoNCAESCQoCCAEKAwiYAmIaCghyb3RhdGlvbhIOCgwIARIICgIIAQoCCAJCBAoAEA0="
    private val wrong = "CAg6mAEKFwoGZnJhbWVzEgRmbGF0IgdGbGF0dGVuCi4KBGZsYXQKB2luZGljZXMSCHJvdGF0aW9uIgZHYXRoZXIqCwoEYXhpcxgBoAECEgR0ZXN0KhEIAhAHOgIAAUIHaW5kaWNlc1oYCgZmcmFtZXMSDgoMCAESCAoCCAEKAggMYhoKCHJvdGF0aW9uEg4KDAgBEggKAggBCgIIAkIECgAQDQ=="

    private fun model(data: String) = directory.newFile().apply { writeBytes(Base64.getDecoder().decode(data)) }

    @Test fun nativeInferenceAcceptsBothLayoutsAndDiscoversTheInputName() {
        for (graph in listOf(sequence, flat)) {
            val session = NeuralOnnxModel(model(graph))
            try {
                assertTrue(session.getLoadError(), session.isLoaded)
                val input = FloatArray(280) { it.toFloat() - 0.5f }
                assertArrayEquals(floatArrayOf(-0.5f, 0.5f), session.runInference(input), 0f)
                input[0] = Float.NaN
                assertNull(session.runInference(input))
            } finally {
                session.close()
            }
            assertFalse(session.isLoaded)
        }
    }

    @Test fun rejectsInvalidShapeAndBadNormalizationWithoutCrashing() {
        val incompatible = NeuralOnnxModel(model(wrong))
        assertFalse(incompatible.isLoaded)
        assertNotNull(incompatible.getLoadError())
        val json = directory.newFile("bad.json")
        for (body in listOf("broken", "{}", """{"features":[{}],"targets":[]}""",
            """{"features":{"a":1},"targets":[]}""", """{"features":[],"targets":[]}""")) {
            json.writeText(body)
            val predictor = NeuralRotationPredictor(model(sequence), json)
            try {
                assertFalse(predictor.isReady())
                assertTrue(predictor.getLoadError().orEmpty().contains("normalization"))
            } finally {
                predictor.close()
            }
        }
    }

    @Test fun watcherDiscoversASecondFileAndRegistryRetainsItsActualName() {
        val registry = NeuralModelRegistry()
        directory.newFile("demo.JSON")
        registry.setModelsDirectory(directory.root)
        assertTrue(registry.getModelNames().isEmpty())
        val changed = CountDownLatch(1)
        DirectoryWatchService(directory.root, setOf("json", "onnx")) { changed.countDown() }.use {
            val file = directory.newFile("Demo.ONNX")
            assertTrue(changed.await(5, TimeUnit.SECONDS))
            registry.refresh()
            assertEquals(file, registry.getModelFile("demo"))
            assertEquals("demo.JSON", registry.getNormalizationFile("demo").name)
            assertFalse(registry.contains("../demo"))
            assertTrue(file.delete())
            registry.refresh()
            assertArrayEquals(arrayOf("None"), registry.displayChoices())
        }
    }
}
