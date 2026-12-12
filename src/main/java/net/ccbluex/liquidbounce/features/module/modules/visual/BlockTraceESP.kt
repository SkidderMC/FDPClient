/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.visual

import net.ccbluex.liquidbounce.event.*
import net.ccbluex.liquidbounce.features.module.Category
import net.ccbluex.liquidbounce.features.module.Module
import net.ccbluex.liquidbounce.utils.pathfinding.GraphSearch
import net.ccbluex.liquidbounce.utils.pathfinding.SearchLimits
import net.ccbluex.liquidbounce.utils.pathfinding.WeightedEdge
import net.ccbluex.liquidbounce.utils.render.Render3D
import net.minecraft.block.Block
import net.minecraft.util.BlockPos
import net.minecraft.util.Vec3
import java.awt.Color
import kotlin.math.sqrt

internal object BlockTracePathFinder {
    fun route(start: BlockPos, goal: BlockPos, radius: Int, clear: (BlockPos) -> Boolean,
              floor: (BlockPos) -> Boolean): List<BlockPos> {
        fun valid(pos: BlockPos) = start.distanceSq(pos) <= radius * radius &&
            clear(pos) && clear(pos.up()) && floor(pos.down())
        val result = GraphSearch.aStar(start,
            isGoal = { it.distanceSq(goal) <= 2.0 },
            edges = { from ->
                listOf(from.north(), from.south(), from.east(), from.west()).mapNotNull { next ->
                    val pos = when {
                        valid(next) -> next
                        clear(from.up(2)) && valid(next.up()) -> next.up()
                        clear(next.up()) && valid(next.down()) -> next.down()
                        else -> return@mapNotNull null
                    }
                    WeightedEdge(pos, if (pos.y == from.y) 1.0 else 1.5)
                }
            },
            heuristic = { (sqrt(it.distanceSq(goal)) - sqrt(2.0)).coerceAtLeast(0.0) },
            limits = SearchLimits(radius * 3.0, 1800)
        )
        return if (result.reachedGoal) result.nodes else emptyList()
    }
}

object BlockTraceESP : Module("BlockTraceESP", Category.VISUAL, Category.SubCategory.RENDER_OVERLAY, gameDetecting = false) {
    private val source by choices("Source", arrayOf("Markers", "Block"), "Markers")
        .describe("Trace to the nearest point in BlockMarker's profile or a selected block ID.")
    private val block by block("Block", 26) { source == "Block" }.describe("Target block type.")
    private val radius by int("Radius", 12, 3..24).describe("Search distance in blocks.")
    private val tint by color("RouteColor", Color(117, 214, 255, 190)).describe("Route and destination color.")
    private var route = emptyList<Vec3>()
    private var destination: BlockPos? = null
    private var ticks = 0

    override val tag get() = when {
        destination == null -> "No target"
        route.isEmpty() -> "No route"
        else -> (route.size - 1).toString() + " steps"
    }

    private fun nearest(start: BlockPos): BlockPos? {
        val world = mc.theWorld ?: return null
        if (source == "Markers") return BlockMarker.points().filter {
            start.distanceSq(it) <= radius * radius && world.isBlockLoaded(it)
        }.minByOrNull { start.distanceSq(it) }
        val target = Block.getBlockById(block) ?: return null
        var best: BlockPos? = null
        var distance = (radius * radius + 1).toDouble()
        for (pos in BlockPos.getAllInBoxMutable(start.add(-radius, -radius, -radius), start.add(radius, radius, radius))) {
            val d = start.distanceSq(pos)
            if (d >= distance) continue
            if (pos.y in 0..255 && world.isBlockLoaded(pos) && world.getBlockState(pos).block === target) {
                best = BlockPos(pos.x, pos.y, pos.z)
                distance = d
            }
        }
        return best
    }

    val onUpdate = handler<UpdateEvent> {
        if (ticks++ % 12 != 0) return@handler
        val world = mc.theWorld ?: return@handler
        val start = BlockPos(mc.thePlayer)
        route = emptyList()
        destination = nearest(start)
        val goal = destination ?: return@handler
        route = BlockTracePathFinder.route(start, goal, radius,
            clear = { it.y in 1..255 && world.isBlockLoaded(it) && world.isAirBlock(it) },
            floor = { world.isBlockLoaded(it) && world.getBlockState(it).block.isFullCube }
        ).map { Vec3(it.x + 0.5, it.y + 0.12, it.z + 0.5) }
    }

    val onRender = handler<Render3DEvent> {
        destination?.let { Render3D.drawBlockBox(it, tint, true) }
        Render3D.drawWorldPolyline(route, tint, 2.5f)
    }

    override fun onDisable() {
        ticks = 0
        route = emptyList()
        destination = null
    }
    val onWorld = handler<WorldEvent> { onDisable() }
}
