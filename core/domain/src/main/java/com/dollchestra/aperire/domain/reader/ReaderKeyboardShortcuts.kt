package com.dollchestra.aperire.domain.reader

import kotlinx.serialization.Serializable

/**
 * 与 Android `KeyEvent.KEYCODE_*` 一一对应的纯 JVM 键码常量，供领域层快捷键解析与测试使用。
 */
object ReaderKeyCodes {
    const val HOME = 3
    const val BACK = 4
    const val DPAD_UP = 19
    const val DPAD_DOWN = 20
    const val DPAD_LEFT = 21
    const val DPAD_RIGHT = 22
    const val DPAD_CENTER = 23
    const val VOLUME_UP = 24
    const val VOLUME_DOWN = 25
    const val POWER = 26
    const val A = 29
    const val B = 30
    const val C = 31
    const val F = 34
    const val J = 38
    const val K = 39
    const val M = 41
    const val R = 46
    const val S = 47
    const val T = 48
    const val ALT_LEFT = 57
    const val ALT_RIGHT = 58
    const val SHIFT_LEFT = 59
    const val SHIFT_RIGHT = 60
    const val SPACE = 62
    const val ENTER = 66
    const val LEFT_BRACKET = 71
    const val RIGHT_BRACKET = 72
    const val SLASH = 76
    const val PAGE_UP = 92
    const val PAGE_DOWN = 93
    const val ESCAPE = 111
    const val CTRL_LEFT = 113
    const val CTRL_RIGHT = 114
    const val CAPS_LOCK = 115
    const val SCROLL_LOCK = 116
    const val META_LEFT = 117
    const val META_RIGHT = 118
    const val FUNCTION = 119
    const val NUMPAD_ENTER = 160
    const val VOLUME_MUTE = 164
    const val APP_SWITCH = 187
}

@Serializable
enum class ReaderShortcutAction {
    NextPage,
    PrevPage,
    NextChapter,
    PrevChapter,
    ToggleControls,
    ToggleBookmark,
    OpenSearch,
    OpenToc,
    OpenSettings,
    ToggleTts,
    ToggleAutoTurn;

    val allowsRepeat: Boolean
        get() = this == NextPage || this == PrevPage
}

@Serializable
data class KeyShortcutBinding(
    val keyCode: Int,
    val shift: Boolean = false,
    val ctrl: Boolean = false,
)

data class ShortcutBindResult(
    val overrides: Map<ReaderShortcutAction, List<KeyShortcutBinding>>,
    val reassignedFrom: ReaderShortcutAction? = null,
)

object ReaderKeyboardShortcuts {
    const val MAX_BINDINGS_PER_ACTION = 6

    private val NON_CAPTURABLE_KEY_CODES = setOf(
        0,
        ReaderKeyCodes.HOME,
        ReaderKeyCodes.BACK,
        ReaderKeyCodes.POWER,
        ReaderKeyCodes.VOLUME_UP,
        ReaderKeyCodes.VOLUME_DOWN,
        ReaderKeyCodes.VOLUME_MUTE,
        ReaderKeyCodes.ESCAPE,
        ReaderKeyCodes.APP_SWITCH,
        ReaderKeyCodes.ALT_LEFT,
        ReaderKeyCodes.ALT_RIGHT,
        ReaderKeyCodes.SHIFT_LEFT,
        ReaderKeyCodes.SHIFT_RIGHT,
        ReaderKeyCodes.CTRL_LEFT,
        ReaderKeyCodes.CTRL_RIGHT,
        ReaderKeyCodes.META_LEFT,
        ReaderKeyCodes.META_RIGHT,
        ReaderKeyCodes.CAPS_LOCK,
        ReaderKeyCodes.SCROLL_LOCK,
        ReaderKeyCodes.FUNCTION,
    )

    fun isCapturableKeyCode(keyCode: Int): Boolean =
        keyCode > 0 && keyCode !in NON_CAPTURABLE_KEY_CODES

    fun defaultBindings(
        action: ReaderShortcutAction,
        isRtlProgression: Boolean = false,
    ): List<KeyShortcutBinding> = when (action) {
        ReaderShortcutAction.NextPage -> listOf(
            KeyShortcutBinding(if (isRtlProgression) ReaderKeyCodes.DPAD_LEFT else ReaderKeyCodes.DPAD_RIGHT),
            KeyShortcutBinding(ReaderKeyCodes.DPAD_DOWN),
            KeyShortcutBinding(ReaderKeyCodes.PAGE_DOWN),
            KeyShortcutBinding(ReaderKeyCodes.SPACE),
            KeyShortcutBinding(ReaderKeyCodes.J),
        )
        ReaderShortcutAction.PrevPage -> listOf(
            KeyShortcutBinding(if (isRtlProgression) ReaderKeyCodes.DPAD_RIGHT else ReaderKeyCodes.DPAD_LEFT),
            KeyShortcutBinding(ReaderKeyCodes.DPAD_UP),
            KeyShortcutBinding(ReaderKeyCodes.PAGE_UP),
            KeyShortcutBinding(ReaderKeyCodes.SPACE, shift = true),
            KeyShortcutBinding(ReaderKeyCodes.K),
        )
        ReaderShortcutAction.NextChapter -> listOf(
            KeyShortcutBinding(ReaderKeyCodes.RIGHT_BRACKET),
            KeyShortcutBinding(
                keyCode = if (isRtlProgression) ReaderKeyCodes.DPAD_LEFT else ReaderKeyCodes.DPAD_RIGHT,
                ctrl = true,
            ),
        )
        ReaderShortcutAction.PrevChapter -> listOf(
            KeyShortcutBinding(ReaderKeyCodes.LEFT_BRACKET),
            KeyShortcutBinding(
                keyCode = if (isRtlProgression) ReaderKeyCodes.DPAD_RIGHT else ReaderKeyCodes.DPAD_LEFT,
                ctrl = true,
            ),
        )
        ReaderShortcutAction.ToggleControls -> listOf(
            KeyShortcutBinding(ReaderKeyCodes.ENTER),
            KeyShortcutBinding(ReaderKeyCodes.NUMPAD_ENTER),
            KeyShortcutBinding(ReaderKeyCodes.DPAD_CENTER),
            KeyShortcutBinding(ReaderKeyCodes.M),
        )
        ReaderShortcutAction.ToggleBookmark -> listOf(KeyShortcutBinding(ReaderKeyCodes.B))
        ReaderShortcutAction.OpenSearch -> listOf(
            KeyShortcutBinding(ReaderKeyCodes.F),
            KeyShortcutBinding(ReaderKeyCodes.F, ctrl = true),
            KeyShortcutBinding(ReaderKeyCodes.SLASH),
        )
        ReaderShortcutAction.OpenToc -> listOf(KeyShortcutBinding(ReaderKeyCodes.T))
        ReaderShortcutAction.OpenSettings -> listOf(KeyShortcutBinding(ReaderKeyCodes.S))
        ReaderShortcutAction.ToggleTts -> listOf(KeyShortcutBinding(ReaderKeyCodes.R))
        ReaderShortcutAction.ToggleAutoTurn -> listOf(KeyShortcutBinding(ReaderKeyCodes.A))
    }

    fun effectiveBindings(
        action: ReaderShortcutAction,
        overrides: Map<ReaderShortcutAction, List<KeyShortcutBinding>>,
        isRtlProgression: Boolean = false,
    ): List<KeyShortcutBinding> =
        overrides[action] ?: defaultBindings(action, isRtlProgression)

    fun resolveImmersiveAction(
        binding: KeyShortcutBinding,
        overrides: Map<ReaderShortcutAction, List<KeyShortcutBinding>>,
        isRtlProgression: Boolean = false,
    ): ReaderShortcutAction? {
        for (action in ReaderShortcutAction.entries) {
            if (binding in effectiveBindings(action, overrides, isRtlProgression)) {
                return action
            }
        }
        return null
    }

    fun sanitizeOverrides(
        raw: Map<ReaderShortcutAction, List<KeyShortcutBinding>>,
    ): Map<ReaderShortcutAction, List<KeyShortcutBinding>> {
        if (raw.isEmpty()) return emptyMap()
        val result = linkedMapOf<ReaderShortcutAction, List<KeyShortcutBinding>>()
        for (action in ReaderShortcutAction.entries) {
            val custom = raw[action] ?: continue
            result[action] = custom
                .filter { isCapturableKeyCode(it.keyCode) }
                .distinct()
                .take(MAX_BINDINGS_PER_ACTION)
        }
        return result
    }

    fun normalizeOverrides(
        raw: Map<ReaderShortcutAction, List<KeyShortcutBinding>>,
        isRtlProgression: Boolean = false,
    ): Map<ReaderShortcutAction, List<KeyShortcutBinding>> {
        if (raw.isEmpty()) return emptyMap()
        val result = linkedMapOf<ReaderShortcutAction, List<KeyShortcutBinding>>()
        for (action in ReaderShortcutAction.entries) {
            val custom = raw[action] ?: continue
            val sanitized = custom
                .filter { isCapturableKeyCode(it.keyCode) }
                .distinct()
                .take(MAX_BINDINGS_PER_ACTION)
            if (sanitized != defaultBindings(action, isRtlProgression)) {
                result[action] = sanitized
            }
        }
        return result
    }

    fun bindShortcut(
        overrides: Map<ReaderShortcutAction, List<KeyShortcutBinding>>,
        targetAction: ReaderShortcutAction,
        binding: KeyShortcutBinding,
        isRtlProgression: Boolean = false,
    ): ShortcutBindResult {
        if (!isCapturableKeyCode(binding.keyCode)) {
            return ShortcutBindResult(overrides = overrides)
        }
        val effective = ReaderShortcutAction.entries.associateWith { action ->
            effectiveBindings(action, overrides, isRtlProgression).toMutableList()
        }.toMutableMap()

        var reassignedFrom: ReaderShortcutAction? = null
        for ((action, list) in effective) {
            if (action != targetAction && list.remove(binding)) {
                reassignedFrom = action
            }
        }

        val targetList = effective.getValue(targetAction)
        if (binding !in targetList) {
            if (targetList.size >= MAX_BINDINGS_PER_ACTION) {
                targetList.removeAt(0)
            }
            targetList.add(binding)
        }

        return ShortcutBindResult(
            overrides = normalizeOverrides(effective, isRtlProgression),
            reassignedFrom = reassignedFrom,
        )
    }

    fun removeShortcut(
        overrides: Map<ReaderShortcutAction, List<KeyShortcutBinding>>,
        targetAction: ReaderShortcutAction,
        binding: KeyShortcutBinding,
        isRtlProgression: Boolean = false,
    ): Map<ReaderShortcutAction, List<KeyShortcutBinding>> {
        val current = effectiveBindings(targetAction, overrides, isRtlProgression)
        if (binding !in current) return overrides
        val next = overrides.toMutableMap()
        next[targetAction] = current.filterNot { it == binding }
        return normalizeOverrides(next, isRtlProgression)
    }
}
