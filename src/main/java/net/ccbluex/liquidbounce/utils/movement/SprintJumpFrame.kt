package net.ccbluex.liquidbounce.utils.movement

object SprintJumpFrame {
    /** Selects the corrected movement yaw or this update's serialized packet yaw for the impulse. */
    @JvmStatic
    fun impulseYaw(
        correctedYaw: Float,
        alignJumpImpulseToPacketYaw: Boolean,
        movementPacketYaw: Float,
    ): Float = if (alignJumpImpulseToPacketYaw) movementPacketYaw else correctedYaw
}
