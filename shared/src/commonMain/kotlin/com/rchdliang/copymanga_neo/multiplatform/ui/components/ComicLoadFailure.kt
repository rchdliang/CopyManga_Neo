package com.rchdliang.copymanga_neo.multiplatform.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.rchdliang.copymanga_neo.multiplatform.ui.theme.CopyManga_NeoTheme

@Composable
internal fun ComicLoadFailure(
    message: String,
    riskControlled: Boolean,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    reader: Boolean = false
) {
    val colors = MaterialTheme.colorScheme
    val foreground = if (reader) Color.White else colors.onSurface
    Box(
        modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier.widthIn(max = 400.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                if (riskControlled) Icons.Default.Block else Icons.Outlined.CloudOff,
                contentDescription = null,
                tint = if (reader) foreground else colors.error,
                modifier = Modifier.size(56.dp)
            )
            Spacer(Modifier.height(20.dp))
            Text(
                if (riskControlled) "触发风控" else "加载失败",
                style = MaterialTheme.typography.headlineSmall,
                color = foreground
            )
            Spacer(Modifier.height(8.dp))
            Text(
                message.ifBlank { if (riskControlled) "访问暂时受限，请稍后重试" else "请稍后重试" },
                style = MaterialTheme.typography.bodyMedium,
                color = if (reader) Color.LightGray else colors.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(24.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onBack,
                    border = BorderStroke(1.dp, if (reader) Color.Gray else colors.outline),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = foreground)
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, null, Modifier.size(ButtonDefaults.IconSize))
                    Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                    Text("返回")
                }
                Button(
                    onClick = loadingAction(onRetry),
                    colors = if (reader) ButtonDefaults.buttonColors(
                        containerColor = Color.White, contentColor = Color.Black
                    ) else ButtonDefaults.buttonColors()
                ) {
                    Icon(Icons.Default.Refresh, null, Modifier.size(ButtonDefaults.IconSize))
                    Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                    Text("重试")
                }
            }
        }
    }
}

@Preview(showBackground = true, name = "漫画详情 - 风控提示")
@Composable
private fun DetailRiskControlPreview() {
    CopyManga_NeoTheme {
        Surface {
            ComicLoadFailure("访问过于频繁，请稍后再试", true, {}, {})
        }
    }
}

@Preview(showBackground = true, name = "阅读器 - 风控提示")
@Composable
private fun ReaderRiskControlPreview() {
    CopyManga_NeoTheme {
        ComicLoadFailure("访问过于频繁，请稍后再试", true, {}, {}, Modifier.background(Color.Black), reader = true)
    }
}
