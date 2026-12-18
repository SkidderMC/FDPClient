/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.combat

import net.ccbluex.liquidbounce.config.Configurable
import net.ccbluex.liquidbounce.event.EventState
import net.ccbluex.liquidbounce.event.MotionEvent
import net.ccbluex.liquidbounce.event.handler
import net.ccbluex.liquidbounce.features.module.Category
import net.ccbluex.liquidbounce.features.module.Module
import net.ccbluex.liquidbounce.file.FileManager
import net.ccbluex.liquidbounce.utils.attack.EntityUtils.isSelected
import net.ccbluex.liquidbounce.utils.client.chat
import net.ccbluex.liquidbounce.utils.extensions.center
import net.ccbluex.liquidbounce.utils.extensions.getDistanceToEntityBox
import net.ccbluex.liquidbounce.utils.extensions.hitBox
import net.ccbluex.liquidbounce.utils.extensions.rotation
import net.ccbluex.liquidbounce.utils.rotation.AlwaysRotationSettings
import net.ccbluex.liquidbounce.utils.rotation.RotationUtils
import net.ccbluex.liquidbounce.utils.rotation.RotationUtils.currentRotation
import net.ccbluex.liquidbounce.utils.rotation.RotationUtils.performAngleChange
import net.ccbluex.liquidbounce.utils.rotation.RotationUtils.rotationDifference
import net.ccbluex.liquidbounce.utils.rotation.ai.NeuralRotationProvider
import net.minecraft.entity.EntityLivingBase
import net.ccbluex.liquidbounce.utils.io.DirectoryWatchService
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

object AiAim : Module("AiAim", Category.COMBAT, Category.SubCategory.COMBAT_LEGIT) {

    private val modelsDirectory = File(FileManager.dir, "neural-models")

    private val modelValue = choices("Model", arrayOf("None"), "None")
        .describe("ONNX rotation model paired with a normalization JSON file.")
    private val model by modelValue

    private val refreshModelsValue = boolean("RefreshModels", false)
        .describe("Rescan the models folder on the next tick.")
    private val refreshModels by refreshModelsValue
    private val range by float("Range", 4.4f, 1f..8f)
        .describe("Maximum distance to neural-aim a target.")
    private val fov by float("FOV", 180f, 1f..180f)
        .describe("Field of view that still counts as a valid target.")
    private val horizontalAim by boolean("HorizontalAim", true)
    private val verticalAim by boolean("VerticalAim", true)
    private val fallbackLinear by boolean("FallbackLinear", true)
        .describe("Use linear rotations when the ONNX model is unavailable.")
    private val showStatus by boolean("ShowStatus", false)
        .describe("Print provider status when the model is not ready.")

    private val rotationOptions = AlwaysRotationSettings(this) { horizontalAim || verticalAim }.apply {
        applyServerSideValue.excludeWithState(false)
        keepRotationValue.excludeWithState(false)
        resetTicksValue.excludeWithState(1)
    }

    private val modelsGroup = Configurable("Models")
    private val aimGroup = Configurable("Aim")

    init {
        moveValues(modelsGroup, "Model", "RefreshModels", "ShowStatus", "FallbackLinear")
        rotationOptions.nestInto(aimGroup)
        moveValues(aimGroup, "Range", "FOV", "HorizontalAim", "VerticalAim")
        addValues(listOf(modelsGroup, aimGroup))
    }

    private var lastTarget: EntityLivingBase? = null
    private val needsRefresh = AtomicBoolean()
    private var watcher: DirectoryWatchService? = null
    private var lastPrintedStatus: String? = null

    fun discoverModels() {
        NeuralRotationProvider.refreshModels(modelsDirectory)
        syncModelChoices()
    }

    override fun onEnable() {
        watcher = runCatching {
            DirectoryWatchService(modelsDirectory, setOf("onnx", "json")) { needsRefresh.set(true) }
        }.getOrNull()
        discoverModels()
        NeuralRotationProvider.ensureModelLoaded(model)
    }

    fun closeModels() {
        watcher?.close()
        watcher = null
        NeuralRotationProvider.unloadModel()
    }

    override fun onDisable() {
        closeModels()
        lastTarget = null
        RotationUtils.aimTargetEntity = null
    }

    val onMotion = handler<MotionEvent> { event ->
        if (event.eventState != EventState.POST) {
            return@handler
        }

        if (needsRefresh.getAndSet(false) || refreshModels) {
            if (refreshModels) {
                refreshModelsValue.set(false)
            }
            discoverModels()
        }

        NeuralRotationProvider.ensureModelLoaded(model)

        val player = mc.thePlayer ?: return@handler
        val world = mc.theWorld ?: return@handler

        val target = world.loadedEntityList
            .asSequence()
            .filterIsInstance<EntityLivingBase>()
            .filter {
                isSelected(it, true) &&
                    player.canEntityBeSeen(it) &&
                    player.getDistanceToEntityBox(it) <= range &&
                    rotationDifference(it) <= fov
            }
            .minByOrNull { player.getDistanceToEntityBox(it) } ?: run {
                if (lastTarget != null) {
                    lastTarget = null
                    RotationUtils.aimTargetEntity = null
                }
                return@handler
            }

        if (lastTarget?.entityId != target.entityId) {
            NeuralRotationProvider.onTargetChanged(target)
            lastTarget = target
        }
        RotationUtils.aimTargetEntity = target

        if (!NeuralRotationProvider.isReady()) {
            if (showStatus) {
                val status = NeuralRotationProvider.status()
                if (status != lastPrintedStatus) {
                    chat("§7[AiAim]§f $status")
                    lastPrintedStatus = status
                }
            }
            if (!fallbackLinear || !applyLinearFallback(target)) {
                return@handler
            }
            return@handler
        }

        val baseRotation = currentRotation ?: player.rotation
        val stepped = NeuralRotationProvider.applyNeuralStep(baseRotation, target) ?: return@handler
        val rotation = performAngleChange(baseRotation, stepped, rotationOptions)
        rotation.toPlayer(player, horizontalAim, verticalAim)
    }

    private fun applyLinearFallback(target: EntityLivingBase): Boolean {
        val player = mc.thePlayer ?: return false
        val destination = RotationUtils.toRotation(target.hitBox.center, true)
        val rotation = performAngleChange(player.rotation, destination, rotationOptions)
        rotation.toPlayer(player, horizontalAim, verticalAim)
        return true
    }

    private fun syncModelChoices() {
        val choices = NeuralRotationProvider.registry.displayChoices()
        modelValue.updateValues(choices)
        if (choices.none { it.equals(model, ignoreCase = true) }) {
            modelValue.set(choices.first())
        }
    }
}