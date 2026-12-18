/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.ui.client.hud

import net.ccbluex.liquidbounce.ui.client.clickgui.style.styles.nextgen.UiEventSocket
import net.ccbluex.liquidbounce.ui.client.hud.designer.GuiHudDesigner
import net.ccbluex.liquidbounce.ui.client.hud.element.Element
import net.ccbluex.liquidbounce.ui.client.hud.element.ElementInfo
import net.ccbluex.liquidbounce.ui.client.hud.element.elements.*
import net.ccbluex.liquidbounce.utils.client.ClassUtils
import net.ccbluex.liquidbounce.utils.client.ClientUtils.LOGGER
import net.ccbluex.liquidbounce.utils.client.MinecraftInstance
import net.ccbluex.liquidbounce.utils.extensions.component1
import net.ccbluex.liquidbounce.utils.extensions.component2
import net.minecraft.client.gui.ScaledResolution
import org.lwjgl.opengl.GL11.*
import java.util.*
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.max
import kotlin.math.min

object HUD : MinecraftInstance {

  val elements = mutableListOf<Element>()
  val notifications = CopyOnWriteArrayList<Notification>()
  private val notificationLock = Any()
  private const val MAX_NOTIFICATIONS = 20

  @Volatile
  private var hasNotificationElement = false

  val ELEMENTS_CLASSES = ClassUtils.resolvePackage("${HUD::class.java.`package`.name}.element.elements", Element::class.java)
    .toTypedArray()

  val ELEMENTS = ELEMENTS_CLASSES.associateWithTo(IdentityHashMap(ELEMENTS_CLASSES.size)){
    it.getAnnotation(ElementInfo::class.java)
  }


  /** Create default HUD */
  fun setDefault() {
    hasNotificationElement = false
    elements.clear()

    addElement(Watermark())
    addElement(Arraylist())
    addElement(ScoreboardElement())
    addElement(Notifications())
  }

  /** Render all elements */
  fun render(designer: Boolean) {
    elements
      .sortedBy { -it.info.priority }
      .forEach {
        glPushMatrix()

        if (!it.info.disableScale) glScalef(it.scale, it.scale, it.scale)

        glTranslated(it.renderX, it.renderY, 0.0)

        try {
          it.border = it.drawElement()

          if (designer) it.border?.draw()
        } catch (ex: Exception) {
          LOGGER.error("Something went wrong while drawing ${it.name} element in HUD.", ex)
        }

        glPopMatrix()
      }
  }

  /** Update all elements */
  fun update() {
    for (element in elements) element.updateElement()
  }

  /** Handle mouse click */
  fun handleMouseClick(mouseX: Int, mouseY: Int, button: Int) {
    for (element in elements) element.handleMouseClick(
      (mouseX / element.scale) - element.renderX,
      (mouseY / element.scale) - element.renderY,
      button
    )

    if (button == 0) {
      for (element in elements.reversed()) {
        if (!element.isInBorder(
            (mouseX / element.scale) - element.renderX, (mouseY / element.scale) - element.renderY
          )
        )
          continue

        element.drag = true
        elements -= element
        elements += element
        break
      }
    }
  }

  /** Handle released mouse key */
  fun handleMouseReleased() {
    for (element in elements) element.drag = false
  }

  /** Handle mouse move */
  fun handleMouseMove(mouseX: Int, mouseY: Int) {
    if (mc.currentScreen !is GuiHudDesigner) return

    val (scaledWidth, scaledHeight) = ScaledResolution(mc)

    for (element in elements) {
      val scaledX = mouseX / element.scale
      val scaledY = mouseY / element.scale
      val prevMouseX = element.prevMouseX
      val prevMouseY = element.prevMouseY

      element.prevMouseX = scaledX
      element.prevMouseY = scaledY

      if (element.drag) {
        val moveX = scaledX - prevMouseX
        val moveY = scaledY - prevMouseY

        if (moveX == 0F && moveY == 0F) continue

        val border = element.border ?: continue

        val minX = min(border.x, border.x2) + 1
        val minY = min(border.y, border.y2) + 1

        val maxX = max(border.x, border.x2) - 1
        val maxY = max(border.y, border.y2) - 1

        val width = scaledWidth / element.scale
        val height = scaledHeight / element.scale

        if ((element.renderX + minX + moveX >= 0.0 || moveX > 0) &&
          (element.renderX + maxX + moveX <= width || moveX < 0)
        )
          element.renderX = moveX.toDouble()
        if ((element.renderY + minY + moveY >= 0.0 || moveY > 0) &&
          (element.renderY + maxY + moveY <= height || moveY < 0)
        )
          element.renderY = moveY.toDouble()
      }
    }
  }

  /** Handle incoming key */
  fun handleKey(c: Char, keyCode: Int) {
    for (element in elements) element.handleKey(c, keyCode)
  }

  /** Add [element] to HUD */
  fun addElement(element: Element): HUD {
    elements += element
    if (element is Notifications) hasNotificationElement = true

    elements.sortBy { -it.info.priority }

    element.updateElement()
    return this
  }

  /** Remove [element] from HUD */
  fun removeElement(hudDesigner: GuiHudDesigner, element: Element): HUD {
    if (hudDesigner.elementEditableText?.element == element) {
      hudDesigner.elementEditableText = null
    }

    element.destroyElement()
    elements.remove(element)
    if (element is Notifications) hasNotificationElement = elements.any { it is Notifications }
    return this
  }

  /** Clear all elements */
  fun clearElements() {
    hasNotificationElement = false
    for (element in elements) element.destroyElement()

    elements.clear()
  }

  /** Add [notification] or renew an identical notice that is still active. */
  fun addNotification(notification: Notification): Boolean {
    val accepted = synchronized(notificationLock) {
      if (!hasNotificationElement) {
        false
      } else {
        val now = Notification.nowMillis()
        if (notifications.asReversed().none { it.mergeIfActive(notification, now) }) {
          // A caller may reoffer the same instance after expiry; don't give it two rows.
          notifications.remove(notification)
          notification.onEnqueued(now)
          notifications.add(notification)
          if (notifications.size > MAX_NOTIFICATIONS) notifications.removeAt(0)
        }
        true
      }
    }

    // Browser-side grouping is independent of whether the native HUD element is present.
    UiEventSocket.publishHudNotification(notification.title, notification.content, notification.type.name)
    return accepted
  }

  /** Remove [notification] explicitly. */
  fun removeNotification(notification: Notification) = synchronized(notificationLock) {
    notifications.remove(notification)
  }

  internal fun removeFinishedNotification(notification: Notification) {
    synchronized(notificationLock) {
      if (notification.isFinished(Notification.nowMillis())) notifications.remove(notification)
    }
  }
}