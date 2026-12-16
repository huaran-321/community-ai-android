package com.community.gov.feature.module

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.community.gov.core.model.Modules
import com.community.gov.ui.components.GovTopBar
import com.community.gov.ui.components.SectionCard
import com.community.gov.ui.components.SoftHint
import com.community.gov.ui.theme.PageBackground
import com.community.gov.ui.theme.TextSecondary
import com.community.gov.ui.theme.TextTertiary

@Composable
fun ModulePlaceholderScreen(moduleKey: String, onBack: () -> Unit) {
    val spec = Modules.byKey(moduleKey)
    Scaffold(
        containerColor = PageBackground,
        topBar = {
            GovTopBar(
                title = spec?.title ?: "模块",
                subtitle = spec?.subtitle,
                onBack = onBack,
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(14.dp),
        ) {
            SectionCard(title = "本模块待建页面") {
                spec?.screens?.forEachIndexed { index, screen ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            (index + 1).toString().padStart(2, '0'),
                            style = MaterialTheme.typography.labelMedium,
                            color = TextTertiary,
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(screen, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            SectionCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Outlined.Schedule,
                        contentDescription = null,
                        tint = TextSecondary,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Column {
                        Text("页面骨架待接口文档接入", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "字段、状态机与权限由后端契约决定，先不写死。",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                        )
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            SoftHint("占位页：路由、返回栈与视觉规范已就绪，接口到位后逐页替换为真实业务页。")
            Spacer(Modifier.height(24.dp))
        }
    }
}
