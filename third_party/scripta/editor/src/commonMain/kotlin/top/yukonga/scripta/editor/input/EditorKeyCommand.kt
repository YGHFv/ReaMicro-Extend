package top.yukonga.scripta.editor.input

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key

enum class EditorKeyCommand {
    SelectAll, Copy, Cut, Paste, Undo, Redo,
    Find, Replace, FindNext, FindPrev, GotoLine, ToggleComment,
    WordLeft, WordRight, LineStart, LineEnd, DocStart, DocEnd, PageUp, PageDown,
}

internal fun resolveCtrlBased(e: KeyEvent): EditorKeyCommand? {
    if (e.isAltPressed) return null
    val ctrl = e.isCtrlPressed
    return when (e.key) {
        Key.Copy -> EditorKeyCommand.Copy
        Key.Cut -> EditorKeyCommand.Cut
        Key.Paste -> EditorKeyCommand.Paste
        Key.A -> if (ctrl) EditorKeyCommand.SelectAll else null
        Key.C -> if (ctrl) EditorKeyCommand.Copy else null
        Key.X -> if (ctrl) EditorKeyCommand.Cut else null
        Key.V -> if (ctrl) EditorKeyCommand.Paste else null
        Key.Z -> if (ctrl) (if (e.isShiftPressed) EditorKeyCommand.Redo else EditorKeyCommand.Undo) else null
        Key.Y -> if (ctrl) EditorKeyCommand.Redo else null
        Key.F -> if (ctrl) EditorKeyCommand.Find else null
        Key.H -> if (ctrl) EditorKeyCommand.Replace else null
        Key.G -> if (ctrl) EditorKeyCommand.GotoLine else null
        Key.Slash -> if (ctrl) EditorKeyCommand.ToggleComment else null
        Key.F3 -> if (e.isShiftPressed) EditorKeyCommand.FindPrev else EditorKeyCommand.FindNext
        Key.DirectionLeft -> if (ctrl) EditorKeyCommand.WordLeft else null
        Key.DirectionRight -> if (ctrl) EditorKeyCommand.WordRight else null
        Key.MoveHome -> if (ctrl) EditorKeyCommand.DocStart else EditorKeyCommand.LineStart
        Key.MoveEnd -> if (ctrl) EditorKeyCommand.DocEnd else EditorKeyCommand.LineEnd
        Key.PageUp -> EditorKeyCommand.PageUp
        Key.PageDown -> EditorKeyCommand.PageDown
        else -> null
    }
}

expect fun resolveEditorKeyCommand(event: KeyEvent): EditorKeyCommand?
