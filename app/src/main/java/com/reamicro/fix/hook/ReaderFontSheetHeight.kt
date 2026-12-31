package com.reamicro.fix.hook

import com.reamicro.fix.core.HostReaderExtrasBindings
import com.reamicro.fix.core.HostReaderExtrasQueries
import com.reamicro.fix.hook.reader.READER_FONT_SHEET_HEIGHT_DP
import com.reamicro.fix.reload.ModuleResources
import com.reamicro.fix.xposed.HookCallback
import com.reamicro.fix.xposed.HookRuntime
import java.util.ArrayDeque
import kotlin.math.abs

private const val FRAME_KEY = "reamicro.fontSheet.height"

internal fun installReaderFontSheetHeight() {
    val host = requireNotNull(HostReaderExtrasBindings.fontSheetHeight) { "Font sheet height contract unavailable" }
    val status = host.type("status")
    val receiver = host.type("receiver")
    val dp = host.method("dpInt")
    class Sheet(role: String) {
        val method = host.method("body.$role")
        val height = host.index("body.$role.height")
        val state = host.field("body.$role.status")
        val owner = host.field("body.$role.owner")

        fun matches(body: Any) = status.isInstance(state.get(body)) && receiver.isInstance(owner.get(body))
    }

    val frames = ThreadLocal<ArrayDeque<Sheet>>()
    HookRuntime.installBatch {
        // Multiple font selectors can share a single compiled Compose function.
        val sheets = HostReaderExtrasQueries.FONT_SHEETS.map(::Sheet)
        for ((target, candidates) in sheets.groupBy { it.method }) {
            method(target, object : HookCallback() {
                override fun before(param: Call) {
                    val body = param.thisObject ?: return
                    val sheet = candidates.firstOrNull { it.matches(body) } ?: return
                    val stack = frames.get() ?: ArrayDeque<Sheet>().also(frames::set)
                    stack.addLast(sheet)
                    param.setObjectExtra(FRAME_KEY, sheet)
                }

                override fun after(param: Call) {
                    val sheet = param.getObjectExtra(FRAME_KEY) as? Sheet ?: return
                    val stack = frames.get() ?: return
                    if (stack.pollLast() !== sheet) stack.clear()
                    if (stack.isEmpty()) frames.remove()
                }
            })
        }
        HookRuntime.withThreadFilter({ frames.get()?.isNotEmpty() == true }) {
            method(host.method("height"), object : HookCallback() {
                override fun before(param: Call) {
                    val sheet = frames.get()?.peekLast() ?: return
                    val args = param.args ?: return
                    val height = args[1] as? Float ?: return
                    val native = (dp.invoke(null, sheet.height) as Number).toFloat()
                    if (abs(height - native) > 0.01f) return
                    args[1] = (dp.invoke(null, READER_FONT_SHEET_HEIGHT_DP) as Number).toFloat()
                }
            })
        }
        (host.methods("root.") + host.methods("body.")).distinct().forEach { HookRuntime.deoptimize(it) }
    }
    ModuleResources.cleanup { frames.remove() }
}
