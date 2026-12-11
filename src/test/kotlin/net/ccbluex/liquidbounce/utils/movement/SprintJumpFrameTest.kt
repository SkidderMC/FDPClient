package net.ccbluex.liquidbounce.utils.movement

import net.ccbluex.liquidbounce.utils.rotation.RotationMath
import org.junit.Assert.assertEquals
import org.junit.Test

class SprintJumpFrameTest {

    @Test
    fun `packet yaw alignment is an independent Scaffold option`() {
        val movementPacketYaw = RotationMath.packetYaw(179f, -179f, 0f, 0.15f)

        assertEquals(
            181f,
            SprintJumpFrame.impulseYaw(
                correctedYaw = 0f,
                alignJumpImpulseToPacketYaw = true,
                movementPacketYaw = movementPacketYaw,
            ),
            0f,
        )
    }

    @Test
    fun `ordinary sprint jump preserves movement correction and jump direction adjustment`() {
        assertEquals(
            120f,
            SprintJumpFrame.impulseYaw(
                correctedYaw = MovementCorrection.SILENT.baseYaw(0f, 90f) + 30f,
                alignJumpImpulseToPacketYaw = false,
                movementPacketYaw = 90f,
            ),
            0f,
        )
    }

}
