package top.yukonga.scripta.editor.menu

import androidx.compose.ui.platform.Clipboard
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import top.yukonga.scripta.editor.EditorEngine
import top.yukonga.scripta.editor.input.plainText
import top.yukonga.scripta.editor.input.plainTextClipEntry

internal class EditorClipboardActions(
    private val engine: EditorEngine,
    private val clipboard: Clipboard,
    private val scope: CoroutineScope,
    private val readOnly: () -> Boolean,
) {
    fun perform(action: EditorContextAction) {
        when (action) {
            EditorContextAction.Undo -> if (!readOnly()) engine.undo()

            EditorContextAction.Redo -> if (!readOnly()) engine.redo()

            EditorContextAction.Copy -> copySelection(cut = false)
            EditorContextAction.Cut -> if (!readOnly()) copySelection(cut = true)
            EditorContextAction.Paste -> if (!readOnly()) withClipboard { canEdit ->
                val text = clipboard.getClipEntry()?.plainText()
                if (!text.isNullOrEmpty() && canEdit()) engine.insert(text)
            }

            EditorContextAction.SelectAll -> engine.selectAll()
        }
    }

    private fun copySelection(cut: Boolean) {
        val text = engine.selectedText() ?: return
        withClipboard { canEdit ->
            clipboard.setClipEntry(plainTextClipEntry(text))
            if (cut && canEdit()) engine.replaceSelection("")
        }
    }

    private fun withClipboard(action: suspend (canEdit: () -> Boolean) -> Unit) {
        val version = engine.buffer.version
        val selection = engine.selection
        scope.launch {
            try {
                action { !readOnly() && engine.buffer.version == version && engine.selection == selection }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: RuntimeException) {
                // Android may reject oversized clips or access after losing focus.
            }
        }
    }
}
