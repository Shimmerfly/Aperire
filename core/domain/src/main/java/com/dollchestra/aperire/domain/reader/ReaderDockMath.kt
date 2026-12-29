package com.dollchestra.aperire.domain.reader

import kotlinx.serialization.Serializable

@Serializable
enum class ReaderDockAction {
    Toc,
    Gallery,
    Bookmark,
    Settings,
    Note,
    Search,
    Brightness,
    ThemeMode,
    ReadAloud,
    AutoTurn,
    PageMode,
    JumpBack,
    BookStyle,
    KeepScreenOn,
    OneHandedMode,
    ScreenOrientation,
    WritingMode,
    ChineseConversion
}

val DEFAULT_DOCK_ACTION_ORDER: List<ReaderDockAction> = ReaderDockAction.entries

object ReaderDockMath {
    /** 底栏主坞固定展示的常驻动作数（第 5 项为固定的“更多”按钮） */
    const val PINNED_SLOT_COUNT = 4

    fun normalizeDockOrder(stored: List<ReaderDockAction>): List<ReaderDockAction> {
        val distinct = stored.distinct()
        val missing = ReaderDockAction.entries.filter { it !in distinct }
        val normalized = distinct + missing
        return if (normalized == stored) stored else normalized
    }
}
