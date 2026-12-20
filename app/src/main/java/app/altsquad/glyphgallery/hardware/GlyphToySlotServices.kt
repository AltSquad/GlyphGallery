package app.altsquad.glyphgallery.hardware

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager

class GlyphToySlot1Service : GlyphToyService(fixedSlotIndex = 0)
class GlyphToySlot2Service : GlyphToyService(fixedSlotIndex = 1)
class GlyphToySlot3Service : GlyphToyService(fixedSlotIndex = 2)
class GlyphToySlot4Service : GlyphToyService(fixedSlotIndex = 3)
class GlyphToySlot5Service : GlyphToyService(fixedSlotIndex = 4)
class GlyphToySlot6Service : GlyphToyService(fixedSlotIndex = 5)
class GlyphToySlot7Service : GlyphToyService(fixedSlotIndex = 6)
class GlyphToySlot8Service : GlyphToyService(fixedSlotIndex = 7)
class GlyphToySlot9Service : GlyphToyService(fixedSlotIndex = 8)
class GlyphToySlot10Service : GlyphToyService(fixedSlotIndex = 9)
class GlyphToySlot11Service : GlyphToyService(fixedSlotIndex = 10)
class GlyphToySlot12Service : GlyphToyService(fixedSlotIndex = 11)

object GlyphToySlotsController {
    private val serviceClasses = listOf(
        GlyphToySlot1Service::class.java,
        GlyphToySlot2Service::class.java,
        GlyphToySlot3Service::class.java,
        GlyphToySlot4Service::class.java,
        GlyphToySlot5Service::class.java,
        GlyphToySlot6Service::class.java,
        GlyphToySlot7Service::class.java,
        GlyphToySlot8Service::class.java,
        GlyphToySlot9Service::class.java,
        GlyphToySlot10Service::class.java,
        GlyphToySlot11Service::class.java,
        GlyphToySlot12Service::class.java
    )

    const val MAX_SYSTEM_TOY_SLOTS = 12

    /** Enables only the first [activeCount] system Glyph Toy services so Nothing OS stays clean. */
    fun syncEnabledSlots(context: Context, activeCount: Int) {
        val pm = context.packageManager
        val count = activeCount.coerceIn(1, serviceClasses.size)
        serviceClasses.forEachIndexed { idx, cls ->
            val target = if (idx < count) {
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            } else {
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            }
            runCatching {
                pm.setComponentEnabledSetting(
                    ComponentName(context, cls),
                    target,
                    PackageManager.DONT_KILL_APP
                )
            }
        }
    }
}
