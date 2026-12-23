package com.dollchestra.aperire.domain.system

enum class AppIcon(val aliasClassName: String) {
    Light("MainActivityLight"),
    Dark("MainActivityDark"),
    Christmas("MainActivityChristmas"),
    Monet("MainActivityMonet"),
    Sepia("MainActivitySepia"),
    Wisteria("MainActivityWisteria"),
    Porcelain("MainActivityPorcelain"),
    Paper("MainActivityPaper"),
    Botanical("MainActivityBotanical");

    companion object {
        val Default: AppIcon = Light
    }
}
