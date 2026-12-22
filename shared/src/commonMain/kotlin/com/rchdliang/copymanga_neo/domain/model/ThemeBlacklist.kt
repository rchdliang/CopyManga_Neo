package com.rchdliang.copymanga_neo.domain.model

/** 漫画和轻小说共用标签名单，标识或非空原始名称相同即可命中。 */
fun Theme.matches(other: Theme): Boolean {
    val path = pathWord?.trim()
    return (!path.isNullOrEmpty() && path == other.pathWord?.trim()) ||
        (name.isNotBlank() && name.trim() == other.name.trim())
}

fun List<Theme>.blocks(theme: Theme): Boolean = any { it.matches(theme) }

fun NovelTag.asTheme() = Theme(name, path.takeIf { it.isNotBlank() })

fun novelCardKey(path: String) = "novel:$path"

/** 仅过滤明确命中黑名单的漫画，保留服务端原始顺序。 */
fun List<ComicSummary>.withoutBlockedThemes(blockedThemes: List<Theme>): List<ComicSummary> =
    if (blockedThemes.isEmpty()) this
    else filterNot { comic -> comic.theme.orEmpty().any { blockedThemes.blocks(it) } }
