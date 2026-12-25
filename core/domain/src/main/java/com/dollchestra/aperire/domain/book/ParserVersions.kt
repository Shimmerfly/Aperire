package com.dollchestra.aperire.domain.book

/**
 * 按格式独立维护的解析与清洗版本号。
 *
 * 仅在落盘缓存结构或元数据/目录/插图提取规则升级时递增对应格式常量，
 * 由单本开书/详情页按需懒刷新，不触发全库扫盘。
 */
object ParserVersions {
    const val EPUB = 1
    const val MOBI = 1
    const val FB2 = 1
    const val TXT = 1
    const val REMOTE_CHAPTER_SANITIZER = 1

    fun currentForFormat(format: String?): Int = when (format?.trim()?.lowercase()) {
        "epub" -> EPUB
        "mobi", "azw3", "azw" -> MOBI
        "fb2", "fb2.zip" -> FB2
        "txt" -> TXT
        else -> 0
    }
}
