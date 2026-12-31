package com.gbu.classisland.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.gbu.classisland.R
import com.gbu.classisland.navigation.Screen
import com.gbu.classisland.ui.appearance.AppearanceSurface
import com.gbu.classisland.ui.appearance.LocalAppearance

@Composable
fun MoreScreen(onOpen: (String) -> Unit) {
    val app = LocalAppearance.current
    val fg = app.pageForeground(MaterialTheme.colorScheme.onSurface)
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Text("更多", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold, color = fg)
        }
        item { MoreEntry(Screen.Academic, R.drawable.lucide_graduation_cap, "考试安排、总评与期中成绩", onOpen) }
        item { MoreEntry(Screen.CourseSelection, R.drawable.lucide_book_open, "查看选课安排、课程与已选结果", onOpen, testBadge = true) }
        item { MoreEntry(Screen.RoomBooking, R.drawable.lucide_door_open, "场地借用、可用时段与申请进度", onOpen, testBadge = true) }
        item { MoreEntry(Screen.Appearance, R.drawable.lucide_palette, "主题颜色、背景与底部菜单", onOpen) }
    }
}

/** 测试功能胶囊标签，默认蓝色。 */
@Composable
private fun TestBadge() {
    Box(
        Modifier.background(Color(0xFF1E88E5), RoundedCornerShape(50))
            .padding(horizontal = 8.dp, vertical = 2.dp)
    ) {
        Text("测试", color = Color.White, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun MoreEntry(screen: Screen, icon: Int, description: String, onOpen: (String) -> Unit, testBadge: Boolean = false) {
    AppearanceSurface(appearance = LocalAppearance.current, modifier = Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().clickable { onOpen(screen.route) }.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Icon(painterResource(icon), null, Modifier.size(26.dp), tint = MaterialTheme.colorScheme.primary)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(screen.label, style = MaterialTheme.typography.titleMedium)
                    if (testBadge) TestBadge()
                }
                Text(description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(painterResource(R.drawable.lucide_chevron_right), null, Modifier.size(20.dp))
        }
    }
}

@Composable
fun MoreSubpage(title: String, onBack: () -> Unit, content: @Composable () -> Unit) {
    val fg = LocalAppearance.current.pageForeground(MaterialTheme.colorScheme.onSurface)
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(painterResource(R.drawable.lucide_arrow_left), contentDescription = "返回更多", tint = fg)
            }
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, color = fg)
        }
        Box(Modifier.weight(1f).fillMaxWidth()) { content() }
    }
}
