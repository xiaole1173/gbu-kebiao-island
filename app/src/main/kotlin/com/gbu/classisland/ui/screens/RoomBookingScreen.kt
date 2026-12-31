package com.gbu.classisland.ui.screens

import android.app.DatePickerDialog
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.gbu.classisland.edu.ACADEMIC_ZONE
import com.gbu.classisland.edu.BookingApplication
import com.gbu.classisland.edu.BookingDraft
import com.gbu.classisland.edu.BookingOverview
import com.gbu.classisland.edu.BookingQuery
import com.gbu.classisland.edu.BookingRoom
import com.gbu.classisland.edu.BookingRooms
import com.gbu.classisland.ui.appearance.AppearanceCard
import com.gbu.classisland.ui.appearance.LocalAppearance
import com.gbu.classisland.ui.appearance.SimpleDropdown
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

@Composable
fun RoomBookingScreen(onOpenSettings: () -> Unit, viewModel: BookingViewModel = viewModel()) {
    val state by viewModel.state.collectAsState()
    val app = LocalAppearance.current
    val fg = app.pageForeground(MaterialTheme.colorScheme.onSurface)
    val accent = app.pageAccent(MaterialTheme.colorScheme.primary)
    var history by rememberSaveable { mutableStateOf(false) }
    val overview = state.overview
    LaunchedEffect(Unit) { viewModel.refresh() }
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(horizontal=16.dp)) {
            AcademicPageHeader("教室预约", overview?.semester?.label ?: "场地借用", null, state.loading,fg,accent,{ viewModel.refresh() },false)
            Row(Modifier.fillMaxWidth(), horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                AcademicSegmentedTab("预约教室",!history,{ history=false },fg,accent,Modifier.weight(1f))
                AcademicSegmentedTab("我的申请",history,{ history=true },fg,accent,Modifier.weight(1f))
            }
        }
        if (overview==null && state.loading) Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center) { CircularProgressIndicator() }
        else if (overview==null) {
            state.error?.let { Column(Modifier.padding(16.dp)) { AcademicErrorBanner(it,{viewModel.refresh()},onOpenSettings,accent) } }
        } else if(history) {
            LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
                item { AppearanceCard(app) { SimpleDropdown("学期",overview.semesters,overview.semester,{it.label}){ viewModel.refresh(it) } } }
                state.error?.let { item { AcademicErrorBanner(it,{viewModel.refresh()},onOpenSettings,accent) } }
                if(overview.applications.items.isEmpty()) item { AppearanceCard(app) { Text("该学期暂无教室借用申请") } }
                items(overview.applications.items,key={it.id}){ BookingApplicationCard(it) }
                if(overview.applications.hasMore) item { TextButton(viewModel::loadMoreApplications,Modifier.fillMaxWidth(),enabled=!state.loading){Text("加载更多申请")} }
            }
        } else BookingSearch(overview,state,viewModel,onOpenSettings)
    }
    state.message?.let { message -> AlertDialog(onDismissRequest={viewModel.dismissMessage();history=true},title={Text("教务反馈")},text={Text(message)},confirmButton={TextButton({viewModel.dismissMessage();history=true}){Text("查看申请")}}) }
}

@Composable
private fun BookingSearch(overview: BookingOverview,state: BookingUiState,viewModel: BookingViewModel,onOpenSettings: ()->Unit) {
    val app=LocalAppearance.current
    val accent=app.pageAccent(MaterialTheme.colorScheme.primary)
    val context=LocalContext.current
    val today=LocalDate.now(ACADEMIC_ZONE)
    val ranges=overview.ranges
    val initialDate=remember(overview.semester.id,ranges) {
        val tomorrow=today.plusDays(1)
        ranges.firstOrNull { tomorrow<=it.end }?.let { maxOf(tomorrow,it.start) } ?: today
    }
    var day by rememberSaveable(overview.semester.id) { mutableStateOf(initialDate.toString()) }
    var campusCode by rememberSaveable(overview.semester.id) { mutableStateOf(overview.campuses.firstOrNull()?.code.orEmpty()) }
    var start by rememberSaveable(overview.semester.id) { mutableIntStateOf(overview.periods.firstOrNull()?.number ?: 1) }
    var end by rememberSaveable(overview.semester.id) { mutableIntStateOf(overview.periods.firstOrNull()?.number ?: 1) }
    var people by rememberSaveable(overview.semester.id) { mutableStateOf("10") }
    var keyword by rememberSaveable(overview.semester.id) { mutableStateOf("") }
    val campus=overview.campuses.firstOrNull{it.code==campusCode} ?: overview.campuses.firstOrNull()
    val date=runCatching{LocalDate.parse(day)}.getOrNull()
    val count=people.toIntOrNull()
    val validDate=date!=null && date>=today && ranges.any{date in it.start..it.end}
    val periods = overview.periods
    val startPeriod = periods.firstOrNull { it.number == start } ?: periods.firstOrNull()
    val endPeriod = periods.firstOrNull { it.number == end && it.number >= (startPeriod?.number ?: 1) } ?: startPeriod
    val query=if(campus!=null && date!=null && validDate && count!=null && count>0 && startPeriod!=null && endPeriod!=null) {
        BookingQuery(overview.semester,date,startPeriod.number,endPeriod.number,count,campus,keyword.trim())
    } else null
    val result=state.result?.takeIf { it.query==query }
    var chosenRoom by remember(result?.query) { mutableStateOf<BookingRoom?>(null) }
    LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
        state.error?.let { error -> item { AcademicErrorBanner(error,{if(query!=null) viewModel.search(query) else viewModel.refresh()},onOpenSettings,accent) } }
        item {
            AppearanceCard(app) {
                Column(verticalArrangement=Arrangement.spacedBy(12.dp)) {
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically) {
                        Text("预约条件",style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.SemiBold)
                        Text(if(overview.accepting) "开放申请" else "暂停申请",style=MaterialTheme.typography.labelLarge,color=if(overview.accepting) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
                    }
                    SimpleDropdown("学期",overview.semesters,overview.semester,{it.label}){viewModel.refresh(it)}
                    if(campus!=null) SimpleDropdown("校区",overview.campuses,campus,{it.name}) {campusCode=it.code}
                    OutlinedButton(onClick={
                        val selected=date ?: initialDate
                        DatePickerDialog(context,{_,y,m,d -> day=LocalDate.of(y,m+1,d).toString()},selected.year,selected.monthValue-1,selected.dayOfMonth).apply {
                            val zone=ZoneId.systemDefault()
                            val minimum=maxOf(today,ranges.minOfOrNull{it.start} ?: today)
                            val maximum=ranges.maxOfOrNull{it.end}
                            datePicker.minDate=minimum.atStartOfDay(zone).toInstant().toEpochMilli()
                            if(maximum!=null && maximum>=minimum) datePicker.maxDate=maximum.atStartOfDay(zone).toInstant().toEpochMilli()
                        }.show()
                    },modifier=Modifier.fillMaxWidth(),enabled=ranges.any{it.end>=today}) {
                        Text("借用日期  $day ${date?.dayOfWeek?.getDisplayName(TextStyle.FULL, Locale.CHINA).orEmpty()}")
                    }
                    if(!validDate) Text("请选择教务开放的教学日历日期",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.error)
                    if(startPeriod!=null && endPeriod!=null) {
                        SimpleDropdown("开始节次", periods, startPeriod, { overview.schedule.label(it,date) }) {
                            start=it.number
                            if(endPeriod.number<start) end=start
                        }
                        SimpleDropdown("结束节次", periods.filter{it.number>=startPeriod.number}, endPeriod,
                            { overview.schedule.label(it,date) }) { end=it.number }
                        if (date != null) {
                            overview.schedule.range(date,startPeriod.number,endPeriod.number)?.let {
                                Text("借用时段  $it",style=MaterialTheme.typography.titleSmall,color=accent)
                            }
                            Text(overview.schedule.source(date),style=MaterialTheme.typography.bodySmall,
                                color=MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    } else {
                        Text("教务未返回可选节次",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.error)
                    }
                    OutlinedTextField(people,{people=it.filter(Char::isDigit).take(4)},Modifier.fillMaxWidth(),label={Text("使用人数")},singleLine=true,keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number))
                    OutlinedTextField(keyword,{keyword=it},Modifier.fillMaxWidth(),label={Text("教室名称（可选）")},singleLine=true)
                    Button({if(query!=null)viewModel.search(query)},Modifier.fillMaxWidth(),enabled=query!=null && !state.loading) { Text(if(state.loading) "查询中" else "查询可借教室") }
                }
            }
        }
        if(result!=null) {
            item {
                val q = result.query
                val time = overview.schedule.range(q.date,q.start,q.end).orEmpty()
                Text("${q.date} · 第${q.start}-${q.end}节 $time · ${result.rooms.total} 间教室",color=app.pageForeground(MaterialTheme.colorScheme.onSurface),style=MaterialTheme.typography.bodyMedium)
            }
            if(result.rooms.items.isEmpty()) item { AppearanceCard(app){Text("该时段暂无符合条件的教室")} }
            items(result.rooms.items,key={it.code}) {room ->
                AppearanceCard(app) {
                    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                        Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(4.dp)) {
                            Text(room.name,style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.SemiBold)
                            Text(listOf(room.building,room.category,room.seats?.let{"$it 座"}.orEmpty()).filter{it.isNotBlank()}.joinToString(" · "),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Button({chosenRoom=room},enabled=room.available && overview.accepting && !state.loading && state.error==null){Text(if(room.available) "预约" else "不可用")}
                    }
                }
            }
            if(result.rooms.hasMore) item {TextButton(viewModel::loadMoreRooms,Modifier.fillMaxWidth(),enabled=!state.loading){Text("加载更多场地")}}
        }
    }
    val room=chosenRoom
    if(room!=null && result!=null) BookingConfirmDialog(overview,result,room,onDismiss={chosenRoom=null}) { draft -> chosenRoom=null;viewModel.submit(draft) }
}

@Composable
private fun BookingConfirmDialog(overview: BookingOverview,rooms: BookingRooms,room:BookingRoom,onDismiss:()->Unit,onSubmit:(BookingDraft)->Unit) {
    var reason by rememberSaveable {mutableStateOf("")}
    var contact by rememberSaveable {mutableStateOf(overview.profile.phone)}
    var equipment by rememberSaveable {mutableStateOf(true)}
    val query=rooms.query
    AlertDialog(onDismissRequest=onDismiss,title={Text("确认预约 ${room.name}")},text={
        Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(12.dp)) {
            val time = overview.schedule.range(query.date,query.start,query.end).orEmpty()
            Text("${query.campus.name} · ${query.date}\n第${query.start}-${query.end}节 $time · ${query.people}人",style=MaterialTheme.typography.bodyLarge)
            if(query.date.dayOfWeek.value >= 6) Text(overview.schedule.source(query.date),style=MaterialTheme.typography.bodySmall)
            if(overview.profile.name.isNotBlank()) Text("申请人 ${overview.profile.name}",style=MaterialTheme.typography.bodyMedium)
            OutlinedTextField(contact,{contact=it},Modifier.fillMaxWidth(),label={Text("联系电话")},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Phone),singleLine=true)
            OutlinedTextField(reason,{reason=it},Modifier.fillMaxWidth(),label={Text("借用原因")},minLines=2,maxLines=5)
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically) {
                Text("使用教室设备");Switch(equipment,{equipment=it})
            }
            Text("提交后可在我的申请查看审核进度。",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
        }
    },confirmButton={Button({onSubmit(BookingDraft(room,rooms,reason.trim(),contact.trim(),equipment))},enabled=reason.isNotBlank() && contact.isNotBlank() && overview.profile.id.isNotBlank()){Text("提交申请")}},dismissButton={TextButton(onDismiss){Text("取消")}})
}

@Composable
private fun BookingApplicationCard(application: BookingApplication) {
    AppearanceCard(LocalAppearance.current) {
        Column(verticalArrangement=Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.Top) {
                Text(application.locations.ifBlank{"场地借用申请"},Modifier.weight(1f),style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.SemiBold)
                Text(application.status,style=MaterialTheme.typography.labelLarge,color=MaterialTheme.colorScheme.primary)
            }
            Text(listOf(application.date,application.time,"${application.people}人").filter{it.isNotBlank()}.joinToString(" · "),style=MaterialTheme.typography.bodyMedium)
            if(application.reason.isNotBlank()) Text(application.reason,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
