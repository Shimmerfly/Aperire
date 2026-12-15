package com.dollchestra.aperire.domain.book

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BookTitleVolumeSuffixTest {

    @Test
    fun `extracts bracketed volume suffixes without extra leading space`() {
        assertEquals(
            BookTitleVolumeSuffix("关于我在无意间被隔壁的天使变成废柴这件事", "（第10卷）", false),
            splitTrailingVolumeSuffix("关于我在无意间被隔壁的天使变成废柴这件事（第10卷）"),
        )
        assertEquals(
            BookTitleVolumeSuffix("Re：从零开始的异世界生活", "(36)", false),
            splitTrailingVolumeSuffix("Re：从零开始的异世界生活 (36)"),
        )
        assertEquals(
            BookTitleVolumeSuffix("无职转生", "[Vol. 12.5]", false),
            splitTrailingVolumeSuffix("无职转生 [Vol. 12.5]"),
        )
        assertEquals(
            BookTitleVolumeSuffix("百年孤独", "（下）", false),
            splitTrailingVolumeSuffix("百年孤独（下）"),
        )
        assertEquals(
            BookTitleVolumeSuffix("某轻小说", "【番外篇】", false),
            splitTrailingVolumeSuffix("某轻小说【番外篇】"),
        )
    }

    @Test
    fun `extracts cjk explicit volume and separated part suffixes`() {
        assertEquals(
            BookTitleVolumeSuffix("无职转生～到了异世界就拿出真本事～", "第18卷", true),
            splitTrailingVolumeSuffix("无职转生～到了异世界就拿出真本事～ 第18卷"),
        )
        assertEquals(
            BookTitleVolumeSuffix("关于我转生变成史莱姆这档事", "第15卷", true),
            splitTrailingVolumeSuffix("关于我转生变成史莱姆这档事第15卷"),
        )
        assertEquals(
            BookTitleVolumeSuffix("三体", "卷二", true),
            splitTrailingVolumeSuffix("三体 卷二"),
        )
        assertEquals(
            BookTitleVolumeSuffix("红楼梦", "上册", true),
            splitTrailingVolumeSuffix("红楼梦上册"),
        )
        assertEquals(
            BookTitleVolumeSuffix("三体", "下", true),
            splitTrailingVolumeSuffix("三体 - 下"),
        )
        assertEquals(
            BookTitleVolumeSuffix("某系列作品", "外传", true),
            splitTrailingVolumeSuffix("某系列作品 外传"),
        )
    }

    @Test
    fun `extracts latin volume markers and bare trailing numbers`() {
        assertEquals(
            BookTitleVolumeSuffix("That Time I Got Reincarnated as a Slime", "Vol. 14", true),
            splitTrailingVolumeSuffix("That Time I Got Reincarnated as a Slime Vol. 14"),
        )
        assertEquals(
            BookTitleVolumeSuffix("Spice and Wolf", "Vol. 1", true),
            splitTrailingVolumeSuffix("Spice and Wolf, Vol. 1"),
        )
        assertEquals(
            BookTitleVolumeSuffix("Overlord", "#16", true),
            splitTrailingVolumeSuffix("Overlord #16"),
        )
        assertEquals(
            BookTitleVolumeSuffix("关于我转生变成史莱姆这档事", "15", true),
            splitTrailingVolumeSuffix("关于我转生变成史莱姆这档事 15"),
        )
        assertEquals(
            BookTitleVolumeSuffix("无职转生", "12.5", true),
            splitTrailingVolumeSuffix("无职转生 - 12.5"),
        )
    }

    @Test
    fun `does not misclassify editions years ordinary endings or mismatched brackets`() {
        assertNull(splitTrailingVolumeSuffix("深入理解计算机系统（原书第3版）"))
        assertNull(splitTrailingVolumeSuffix("百年孤独（50周年纪念典藏版）"))
        assertNull(splitTrailingVolumeSuffix("赛博朋克 2077"))
        assertNull(splitTrailingVolumeSuffix("太空漫游 (2001)"))
        assertNull(splitTrailingVolumeSuffix("The Art of Computer Programming"))
        assertNull(splitTrailingVolumeSuffix("树上的男爵"))
        assertNull(splitTrailingVolumeSuffix("天下第一"))
        assertNull(splitTrailingVolumeSuffix("屋檐下"))
        assertNull(splitTrailingVolumeSuffix("某书名 (12】"))
        assertNull(splitTrailingVolumeSuffix("A 1"))
        assertNull(splitTrailingVolumeSuffix("第 3"))
    }
}
