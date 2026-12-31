package com.gbu.classisland.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.gbu.classisland.edu.SelectionCourse
import com.gbu.classisland.edu.SelectionRule
import com.gbu.classisland.ui.appearance.AppearanceCard
import com.gbu.classisland.ui.appearance.LocalAppearance
import com.gbu.classisland.ui.appearance.SimpleDropdown
import kotlinx.coroutines.delay

private fun countdownText(ms: Long): String {
    val seconds = (ms.coerceAtLeast(0)+999)/1000
    val days = seconds/86400; val h = seconds%86400/3600; val m = seconds%3600/60; val s = seconds%60
    return if (days>0) "${days}天 ${h}小时 ${m}分 ${s}秒" else "${h}小时 ${m}分 ${s}秒"
}

@Composable
fun CourseSelectionScreen(onOpenSettings: () -> Unit, viewModel: SelectionViewModel = viewModel()) {
    val state by viewModel.state.collectAsState()
    val app = LocalAppearance.current
    val context = LocalContext.current
    val fg = app.pageForeground(MaterialTheme.colorScheme.onSurface)
    val accent = app.pageAccent(MaterialTheme.colorScheme.primary)
    val overview = state.overview
    val result = state.result
    val rule = result?.rule ?: overview?.rules?.firstOrNull()
    val selected = state.selectedCourses
    val availableListState = rememberLazyListState()
    val selectedListState = rememberLazyListState()
    var tab by rememberSaveable { mutableStateOf(false) }
    var keyword by rememberSaveable(state.keyword) { mutableStateOf(state.keyword) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var details by remember(overview, result) { mutableStateOf<SelectionCourse?>(null) }
    var showTestReminder by rememberSaveable {
        mutableStateOf(!context.getSharedPreferences(TEST_REMINDER_PREFS, android.content.Context.MODE_PRIVATE)
            .getBoolean(KEY_TEST_REMINDER_DONT_SHOW, false))
    }
    var dontShowTestReminder by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) { viewModel.refresh() }
    LaunchedEffect(rule) { while (true) { now = System.currentTimeMillis(); delay(1000) } }

    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(horizontal = 16.dp)) {
            AcademicPageHeader("抢课", "${overview?.term?.semester?.label ?: "教务选课"} · 先到先得", null, state.loading, fg, accent, viewModel::refresh, false)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AcademicSegmentedTab("可选课程", !tab, { tab = false }, fg, accent, Modifier.weight(1f))
                AcademicSegmentedTab("已选 ${selected.size}", tab, { tab = true }, fg, accent, Modifier.weight(1f))
            }
        }
        if (overview == null && state.loading) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        } else LazyColumn(
            modifier = Modifier.fillMaxSize(), state = if (tab) selectedListState else availableListState,
            contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            state.error?.let { error -> item(key = "error") { AcademicErrorBanner(error,viewModel::refresh,onOpenSettings,accent) } }
            if (overview != null && !tab) {
                if (rule != null) item(key = "round") {
                    AppearanceCard(app) {
                        if (overview.rules.size > 1) SimpleDropdown("选课轮次",overview.rules,overview.rules.firstOrNull { it.id==rule.id } ?: rule,{ it.name }) {
                            if (!state.loading) { keyword=""; viewModel.search(it,"") }
                        }
                        SelectionWindow(rule,now)
                    }
                } else item(key = "no_round") { AppearanceCard(app) { Text("教务暂未发布选课轮次",style=MaterialTheme.typography.bodyLarge) } }
                if (rule != null) {
                    item(key = "search") {
                        AppearanceCard(app) {
                            OutlinedTextField(keyword,{ keyword=it },Modifier.fillMaxWidth(),label={Text("课程名称或课程代码")},singleLine=true)
                            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically) {
                                Text(result?.let { "共 ${it.courses.total} 门任务" } ?: "查询教务课程",style=MaterialTheme.typography.bodySmall)
                                TextButton({ viewModel.search(rule,keyword.trim()) },enabled=!state.loading) { Text("查询") }
                            }
                        }
                    }
                    if (result != null && result.courses.items.isEmpty() && !state.loading) item(key = "no_courses") { AppearanceCard(app) { Text("没有符合条件的可选任务") } }
                    if (result != null) items(state.availableCourses, key = { "available:${it.id}" }) { course ->
                        val pending = state.pendingFor(course)
                        SelectionCourseCard(course,rule.isOpen(now) && rule.mode=="1" && !rule.grouped && !state.loading && state.error==null && pending==null,{ details=course },pending = pending)
                    }
                    if (result?.courses?.hasMore==true) item(key = "load_more") {
                        TextButton(viewModel::loadMore,Modifier.fillMaxWidth(),enabled=!state.loading) { Text("加载更多课程") }
                    }
                }
            }
            if (overview != null && tab) {
                if (selected.isEmpty() && !state.loading) item(key = "no_selected") { AppearanceCard(app) { Text("当前选课学期还没有已选课程") } }
                items(selected,key={ "selected:${it.id}" }) { course -> SelectionCourseCard(course,false,{ details=course },true,state.pendingFor(course)) }
            }
        }
    }
    details?.let { course ->
        val pending = state.pendingFor(course)
        val canSelect = !course.selected && rule?.isOpen(now)==true && rule.mode=="1" && !rule.grouped && !state.loading && state.error==null && pending==null
        val canWithdraw = course.canWithdraw && !state.loading && state.error==null && pending==null
        AlertDialog(
            onDismissRequest={ details=null }, title={ Text(course.name) },
            text={ Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
                Text(listOf(course.code,course.task,"${course.credits} 学分").filter { it.isNotBlank() }.joinToString(" · "))
                if (course.teacher.isNotBlank()) Text("教师 ${course.teacher}")
                if (course.schedule.isNotBlank()) Text(course.schedule)
                if (course.conflict.isNotBlank()) Text(course.conflict,color=MaterialTheme.colorScheme.error)
                if (pending != null) Text(if (pending.confirmed) "教务已确认操作成功，记录正在同步。" else "该课程的提交结果待核实，请刷新后查看。")
                if (canSelect) Text("确认后立即向教务提交本课程的选课请求。")
                if (canWithdraw) Text("确认后向教务提交退课请求。")
            } },
            confirmButton={
                if (canSelect || canWithdraw) Button(onClick={ details=null; viewModel.changeCourse(course,canWithdraw) }) { Text(if(canWithdraw) "确认退课" else "确认选课") }
                else TextButton({ details=null }) { Text("关闭") }
            }, dismissButton={ if(canSelect || canWithdraw) TextButton({details=null}) {Text("取消")} }
        )
    }
    state.message?.let { message -> AlertDialog(onDismissRequest=viewModel::dismissMessage,title={Text("教务反馈")},text={Text(message)},confirmButton={TextButton(viewModel::dismissMessage){Text("确定")}}) }
    if (showTestReminder) {
        val closeReminder = {
            if (dontShowTestReminder) {
                context.getSharedPreferences(TEST_REMINDER_PREFS, android.content.Context.MODE_PRIVATE)
                    .edit().putBoolean(KEY_TEST_REMINDER_DONT_SHOW, true).apply()
            }
            showTestReminder = false
        }
        AlertDialog(
            onDismissRequest = closeReminder,
            title = { Text("提醒") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("「抢课」功能仍然在测试中，请不要把它当成抢课的唯一入口！否则，如果出现由于App的未知bug导致抢课失败的情况，您需要自行承担后果！")
                    Row(
                        Modifier.fillMaxWidth().clickable { dontShowTestReminder = !dontShowTestReminder },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(checked = dontShowTestReminder, onCheckedChange = { dontShowTestReminder = it })
                        Text("不再弹出此提醒")
                    }
                }
            },
            confirmButton = { TextButton(onClick = closeReminder) { Text("我知道了") } }
        )
    }
}

private const val TEST_REMINDER_PREFS = "course_selection"
private const val KEY_TEST_REMINDER_DONT_SHOW = "test_reminder_dont_show"

@Composable
private fun SelectionWindow(rule: SelectionRule, now: Long) {
    val serverNow=rule.now(now)
    val open=rule.isOpen(now)
    val starts=rule.startsAt
    val ends=rule.endsAt
    val status=when { open -> "选课进行中"; starts!=null && serverNow<starts -> "等待开放"; ends!=null && serverNow>ends -> "本轮已结束"; else -> "暂未开放" }
    Column(verticalArrangement=Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically) {
            Text(rule.name,style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.SemiBold)
            Text(status,color=if(open) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,style=MaterialTheme.typography.labelLarge)
        }
        val remaining=if(open&&ends!=null) ends-serverNow else if(starts!=null && starts>serverNow) starts-serverNow else null
        if(remaining!=null) {
            Text(if(open) "距结束" else "距开放",style=MaterialTheme.typography.bodySmall)
            Text(countdownText(remaining),style=MaterialTheme.typography.headlineSmall,fontWeight=FontWeight.Medium,color=MaterialTheme.colorScheme.primary)
        }
        Text("${rule.startText}\n至 ${rule.endText}",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
        if(rule.mode!="1" || rule.grouped) Text("该轮次暂不支持原生提交",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.error)
        if(rule.note.isNotBlank()) Text(rule.note,style=MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun SelectionCourseCard(course: SelectionCourse, selectable: Boolean, onDetails: () -> Unit, selectedTab: Boolean=false, pending: PendingSelectionChange? = null) {
    AppearanceCard(LocalAppearance.current) {
        Column(verticalArrangement=Arrangement.spacedBy(5.dp)) {
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    Text(course.name.ifBlank { "未命名课程" },style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.SemiBold)
                    Text(listOf(course.code,course.task,course.category).filter { it.isNotBlank() }.distinct().joinToString(" · "),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if(course.credits.isNotBlank()) Text("${course.credits} 学分",style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.primary)
            }
            if(course.teacher.isNotBlank()) Text(course.teacher,style=MaterialTheme.typography.bodyMedium)
            if(course.schedule.isNotBlank()) Text(course.schedule,style=MaterialTheme.typography.bodySmall,maxLines=4,overflow=TextOverflow.Ellipsis)
            if(course.conflict.isNotBlank()) Text("时间冲突 · ${course.conflict}",style=MaterialTheme.typography.bodySmall,maxLines=2,overflow=TextOverflow.Ellipsis,color=MaterialTheme.colorScheme.error)
            Spacer(Modifier.height(2.dp))
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween) {
                Text(if(selectedTab) "已选课程" else if(course.capacity.isNotBlank()) "本科已选 ${course.enrolled.ifBlank { "—" }} / ${course.capacity}" else "容量待公布",style=MaterialTheme.typography.bodySmall)
                if(selectable && !course.selected) Button(onDetails) { Text("选课") }
                else TextButton(onDetails) {
                    Text(when {
                        pending != null -> if (pending.confirmed) "待同步 · 详情" else "待核实 · 详情"
                        selectedTab && course.canWithdraw -> "详情 / 退课"
                        course.selected -> "已选 · 详情"
                        else -> "详情"
                    })
                }
            }
        }
    }
}
