package com.rchdliang.copymanga_neo.multiplatform.ui.profile

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import com.rchdliang.copymanga_neo.domain.model.StorageUsage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

@OptIn(ExperimentalTestApi::class)
class StorageUsageCardTest {
    @Test fun barUsesTheWholeVolumeAndOmitsUnknownCapacity() = runSkikoComposeUiTest(size = Size(320f, 240f)) {
        var usage by mutableStateOf(StorageUsage(200, 300, 9000, capacityBytes = 10000, appUsedBytes = 500))
        setContent { MaterialTheme { StorageUsageCard(usage, loading = false) } }
        val range = SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo)
        assertEquals(.1f, onNode(range).fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo].current, .0001f)
        onNodeWithText("总空间 10.0 KB").assertExists()
        onNode(hasText("App 已用") and hasText("500 B")).assertExists()
        onNode(hasText("剩余空间") and hasText("9.00 KB")).assertExists()
        runOnIdle { usage = usage.copy(availableBytes = 0) }
        assertEquals(1f, onNode(range).fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo].current)
        runOnIdle { usage = usage.copy(availableBytes = 10000) }
        assertEquals(0f, onNode(range).fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo].current)
        runOnIdle { usage = usage.copy(capacityBytes = null) }
        onNode(range).assertDoesNotExist()
        onNodeWithText("剩余空间").assertExists()
        assertNull(usage.copy(capacityBytes = 0).usedBytes)
        assertNull(usage.copy(capacityBytes = 5).usedBytes)
    }
}
