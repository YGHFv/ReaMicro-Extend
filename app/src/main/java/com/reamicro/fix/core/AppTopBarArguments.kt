package com.reamicro.fix.core

internal enum class AppTopBarArguments(val composer: Int) {
    WithTitleContent(8),
    WithoutTitleContent(7);

    val back = composer - 4
    val insets = back - 2
    val icon = back - 1
    val color = composer - 3
    val actions = composer - 1
    val changed = composer + 1
    val defaults = composer + 2

    fun plan(title: String, hostComposer: Any, onBack: Any?, navIcon: Any?, windowInsets: Any?, actionContent: Any?): Array<Any?> =
        arrayOfNulls<Any?>(defaults + 1).also { args ->
            var mask = 254
            args[0] = title
            if (windowInsets != null) { args[insets] = windowInsets; mask = mask and 4.inv() }
            if (navIcon != null) { args[icon] = navIcon; mask = mask and 8.inv() }
            if (onBack != null) { args[back] = onBack; mask = mask and 16.inv() }
            if (actionContent != null) { args[actions] = actionContent; mask = mask and ACTIONS_DEFAULT.inv() }
            args[color] = 0L
            args[composer] = hostComposer
            args[changed] = 0
            args[defaults] = mask
        }

    fun setTitle(args: Array<Any?>, title: String) {
        args[0] = title
        args[changed] = ((args[changed] as Int) and 15.inv()) or 4
        args[defaults] = (args[defaults] as Int) and 1.inv()
    }

    fun explicitActions(args: Array<Any?>): Any? = args[actions].takeIf { (args[defaults] as Int) and ACTIONS_DEFAULT == 0 }

    fun setActions(args: Array<Any?>, content: Any) {
        args[actions] = content
        args[defaults] = (args[defaults] as Int) and ACTIONS_DEFAULT.inv()
        args[changed] = ((args[changed] as Int) and ((14 shl 21) or 1).inv()) or (4 shl 21)
    }

    companion object {
        private const val ACTIONS_DEFAULT = 1 shl 7

        fun matches(types: List<String>, composer: String, back: String? = null): Boolean {
            if (types.size !in 10..11) return false
            val layout = forCount(types.size)
            return types.first() == "java.lang.String" && types[layout.color] == "long" &&
                (back == null || types[layout.back] == back) && types.takeLast(3) == listOf(composer, "int", "int")
        }

        fun forCount(count: Int): AppTopBarArguments = when (count) {
            11 -> WithTitleContent
            10 -> WithoutTitleContent
            else -> error("Unknown host top bar parameter count: $count")
        }
    }
}
