package com.rchdliang.copymanga_neo.multiplatform.ui.profile

import androidx.compose.runtime.*
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.test.*
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import com.rchdliang.copymanga_neo.domain.repository.*
import com.rchdliang.copymanga_neo.multiplatform.ui.theme.CopyManga_NeoTheme
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.*

@OptIn(ExperimentalTestApi::class)
class ScopedBackupUiTest {
    @Test fun fileControlsAvailableRowsAndReplaceIsConfirmedPerScope() = runSkikoComposeUiTest(size = Size(412f, 860f)) {
        var state by mutableStateOf(SettingsBackupUiState())
        var restored: Map<BackupScope, RestoreMode>? = null
        var exported = false
        setContent {
            CompositionLocalProvider(LocalInspectionMode provides true) {
                CopyManga_NeoTheme(darkTheme=false, dynamicColor=false) {
                    androidx.compose.material3.Surface {
                        ScopedBackupPage(state, {}, { scope ->
                            val set = state.exportScopes
                            state = state.copy(exportScopes = if(scope in set) set-scope else set+scope)
                        }, { scope, mode ->
                            state = state.copy(choices = if(mode == null) state.choices-scope else state.choices+(scope to mode))
                        }, {
                            exported = true
                            state = state.copy(busy = true, exporting = true)
                        }, {
                            val scopes = setOf(BackupScope.PREFERENCES,BackupScope.BOOKMARKS,BackupScope.HISTORY,BackupScope.COMICS)
                            state = state.copy(preview = BackupPreview("sample",scopes), choices=scopes.associateWith { RestoreMode.MERGE })
                        }, { restored = state.choices }, {}, {})
                    }
                }
            }
        }
        onNodeWithText("备份 3 项").performScrollTo().assertIsEnabled()
        save(onRoot(), "backup")
        onNodeWithText("账号登录状态").performClick()
        onNodeWithText("备份 4 项").performScrollTo().assertIsNotEnabled()
        onNodeWithText("账号登录状态").performScrollTo().performClick()
        onNodeWithText("备份 3 项").performScrollTo().performClick()
        assertTrue(exported)
        onNodeWithText("正在导出备份…").assertIsDisplayed()
        onNode(hasProgressBarRangeInfo(ProgressBarRangeInfo.Indeterminate)).assertIsDisplayed()
        onNodeWithText("备份 3 项").assertIsNotEnabled()
        runOnIdle { state = state.copy(busy = false, exporting = false) }
        onNodeWithText("正在导出备份…").assertDoesNotExist()
        onNodeWithText("恢复").performScrollTo().performClick()
        onNodeWithText("选择备份文件").performClick()
        onNodeWithText("已下载轻小说").assertDoesNotExist()
        onNodeWithText("书签与标注").performClick()
        onNodeWithText("替换").performClick()
        onNodeWithText("阅读记录").performClick()
        onNodeWithText("跳过").performClick()
        onNodeWithText("恢复 3 项").performScrollTo().assertIsEnabled()
        save(onRoot(), "restore")
        onNodeWithText("恢复 3 项").performClick()
        onNodeWithText("替换所选数据？").assertIsDisplayed()
        assertNull(restored)
        onNode(hasText("恢复") and hasAnyAncestor(isDialog())).performClick()
        assertEquals(RestoreMode.REPLACE,restored?.get(BackupScope.BOOKMARKS))
        assertFalse(BackupScope.HISTORY in restored.orEmpty())
    }

    @Test fun dataManagementHasOneEntryForBothOperations() = runSkikoComposeUiTest(size = Size(412f, 860f)) {
        var opened by mutableStateOf(false)
        setContent {
            CompositionLocalProvider(LocalInspectionMode provides true) {
                CopyManga_NeoTheme(darkTheme=false, dynamicColor=false) {
                    if (opened) ScopedBackupPage(SettingsBackupUiState(), { opened = false }, {}, { _, _ -> }, {}, {}, {}, {}, {})
                    else DataSettingsPage(onOpenBackup = { opened = true })
                }
            }
        }
        onNodeWithText("用户数据备份").assertDoesNotExist()
        onNodeWithText("设置备份").assertDoesNotExist()
        onNodeWithText("备份与恢复").performScrollTo().performClick()
        onNodeWithText("备份范围").assertIsDisplayed()
        onNodeWithText("恢复").performClick()
        onNodeWithText("选择备份文件").assertIsDisplayed()
    }

    private fun save(node: SemanticsNodeInteraction, name: String) {
        val pixels = node.captureToImage().toPixelMap()
        val image = BufferedImage(pixels.width,pixels.height,BufferedImage.TYPE_INT_ARGB)
        for (y in 0 until pixels.height) for (x in 0 until pixels.width) image.setRGB(x,y,pixels[x,y].toArgb())
        val file = File("build/reports/selective-backup/$name.png")
        file.parentFile.mkdirs()
        ImageIO.write(image,"png",file)
    }
}
