package com.rchdliang.copymanga_neo.multiplatform.ui.reader

import okio.Path

internal actual fun openReaderTileSource(path: Path): ReaderTileSource? =
    openSkiaReaderTileSource(path, maxCachedRasterPixels = 32_000_000L)
