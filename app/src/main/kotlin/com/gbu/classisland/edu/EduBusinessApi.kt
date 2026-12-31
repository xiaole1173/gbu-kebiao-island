package com.gbu.classisland.edu

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import com.gbu.classisland.model.DefaultSections
import com.gbu.classisland.model.SectionTime
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter

private val businessJson = Json { ignoreUnknownKeys = true }
private val serverDateTime = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")

private fun JsonObject.text(key: String): String = (get(key) as? JsonPrimitive)?.contentOrNull.orEmpty()
private fun JsonObject.obj(key: String): JsonObject? = get(key) as? JsonObject
private fun JsonObject.rows(key: String): List<JsonObject> = (get(key) as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()
private fun JsonElement.asObject(): JsonObject = this as? JsonObject ?: throw AcademicException(AcademicErrorKind.PARSE)
private fun JsonElement.asRows(): List<JsonObject> = (this as? JsonArray)?.mapNotNull { it as? JsonObject }
    ?: throw AcademicException(AcademicErrorKind.PARSE)
private fun date(value: String): LocalDate? = runCatching { LocalDate.parse(value.take(10)) }.getOrNull()
private fun epoch(value: String): Long? = runCatching {
    LocalDateTime.parse(value, serverDateTime).atZone(ACADEMIC_ZONE).toInstant().toEpochMilli()
}.getOrNull()

data class BusinessPage<T>(val items: List<T>, val total: Int, val page: Int, val pageSize: Int) {
    val hasMore get() = page * pageSize < total
}

data class SelectionTerm(val semester: SemesterInfo, internal val fields: Map<String, String>)

data class SelectionRule(
    val id: String, val name: String, val mode: String, val openFlag: Boolean,
    val startsAt: Long?, val endsAt: Long?, val serverNow: Long?, val observedAt: Long,
    val startText: String, val endText: String, val note: String, val grouped: Boolean, val conflictCheck: Boolean
) {
    fun now(deviceNow: Long = System.currentTimeMillis()): Long = serverNow?.let { it + (deviceNow - observedAt) } ?: deviceNow
    fun isOpen(deviceNow: Long = System.currentTimeMillis()): Boolean {
        val now = now(deviceNow)
        return openFlag && startsAt != null && endsAt != null && now in startsAt..endsAt
    }
}

data class SelectionCourse(
    val id: String, val code: String, val name: String, val task: String, val teacher: String,
    val schedule: String, val credits: String, val category: String,
    val capacity: String, val enrolled: String, val conflict: String, val selected: Boolean,
    val canWithdraw: Boolean, val ruleId: String, val selectedId: String, val withdrawnUntil: String
)

data class SelectionOverview(val term: SelectionTerm, val rules: List<SelectionRule>, val selected: List<SelectionCourse>)
data class SelectionResult(val rule: SelectionRule, val courses: BusinessPage<SelectionCourse>, val selected: List<SelectionCourse>)

/** 写请求可能已经在教务执行，但没有收到可判定的业务反馈。 */
class SelectionSubmissionUncertainException(cause: Throwable? = null) : Exception("提交结果暂无法确认", cause)

data class BookingCampus(val code: String, val name: String)
data class BookingPeriod(val number: Int, val label: String)

/** 教务课表结构可提供各小节时间；按日期选择作息，周末无独立数据时显式标为参考。 */
data class BookingSchedule(val officialByDay: Map<Int, List<SectionTime>> = emptyMap()) {
    private fun section(date: LocalDate, number: Int): SectionTime? {
        val day = date.dayOfWeek.value
        return officialByDay[day]?.firstOrNull { it.section == number }
            ?: DefaultSections.forDay(day).firstOrNull { it.section == number }
    }

    fun label(period: BookingPeriod, date: LocalDate?): String {
        val time = date?.let { section(it, period.number) }
        return if (time == null) period.label else "${period.label}  ${time.start}–${time.end}"
    }

    fun range(date: LocalDate, start: Int, end: Int): String? {
        val first = section(date, start) ?: return null
        val last = section(date, end) ?: return null
        return "${first.start}–${last.end}"
    }

    fun source(date: LocalDate): String = when {
        date.dayOfWeek.value in officialByDay -> "时间来自教务作息"
        date.dayOfWeek.value >= 6 -> "周末作息未单独公布，时间参考周一三五，请以教务安排为准"
        else -> "时间来自学校工作日作息表"
    }
}

internal fun parseBookingSchedule(raw: JsonElement): List<SectionTime> {
    val rows = (raw as? JsonObject)?.takeIf { it.text("code") == "200" }?.rows("content").orEmpty()
    return rows.mapNotNull { row ->
        val number = row.text("xj").toIntOrNull()?.takeIf { it > 0 } ?: return@mapNotNull null
        val start = runCatching { LocalTime.parse(row.text("kssj")) }.getOrNull() ?: return@mapNotNull null
        val end = runCatching { LocalTime.parse(row.text("jssj")) }.getOrNull() ?: return@mapNotNull null
        if (end <= start) null else SectionTime(number, start.toString(), end.toString())
    }.distinctBy { it.section }.sortedBy { it.section }
}
data class BookingDateRange(val start: LocalDate, val end: LocalDate)
data class BookingProfile(val id: String, val name: String, val nameEn: String, val department: String,
                          val departmentEn: String, val departmentCode: String, val phone: String)
data class BookingApplication(val id: String, val status: String, val people: Int, val date: String,
                              val locations: String, val time: String, val reason: String)
data class BookingOverview(val semester: SemesterInfo, val semesters: List<SemesterInfo>, val campuses: List<BookingCampus>,
                           val periods: List<BookingPeriod>, val ranges: List<BookingDateRange>, val accepting: Boolean,
                            val profile: BookingProfile, val applications: BusinessPage<BookingApplication>,
                            val schedule: BookingSchedule = BookingSchedule())
data class BookingQuery(val semester: SemesterInfo, val date: LocalDate, val start: Int, val end: Int,
                        val people: Int, val campus: BookingCampus, val keyword: String = "")
data class BookingRoom(val code: String, val name: String, val building: String, val category: String,
                       val seats: Int?, val available: Boolean)
data class BookingRooms(val query: BookingQuery, val weekBits: String, val weekLabel: String, val rooms: BusinessPage<BookingRoom>)
data class BookingDraft(val room: BookingRoom, val search: BookingRooms, val reason: String,
                        val contact: String, val usesEquipment: Boolean)

private fun JsonObject.rule(): SelectionRule = SelectionRule(
    id = text("xkfsdm"), name = text("xkfsmc"), mode = text("xkms"), openFlag = text("sfkf") == "1" && text("sfkx") == "1",
    startsAt = epoch(text("ksrq")), endsAt = epoch(text("jsrq")), serverNow = epoch(text("dqsj")), observedAt = System.currentTimeMillis(),
    startText = text("ksrq"), endText = text("jsrq"), note = plainTextFromHtml(text("wxtsnr")),
    grouped = text("lbxsxs") == "3", conflictCheck = text("ctssftsxksq") == "1"
)

private fun JsonObject.course(selected: Boolean): SelectionCourse = SelectionCourse(
    id = text("id"), code = text("kcdm"), name = text("kcmc"), task = text("rwmc").ifBlank { text("kxh") },
    teacher = plainTextFromHtml(text("dgjsmc")), schedule = plainTextFromHtml(text("pkjgmx")).ifBlank { text("sksj") },
    credits = text("xf"), category = text("kclbmc"), capacity = text("bksrl"), enrolled = text("bksyxrs"),
    conflict = plainTextFromHtml(text("ctkcxx")), selected = selected,
    canWithdraw = selected && text("sfkt") == "1" && text("sfzktsjn") == "1",
    ruleId = text("xkfsdm"), selectedId = text("rwh"), withdrawnUntil = text("tkjstime")
)

/** 教务原生业务会话。读请求可在会话过期时重登一次，提交请求始终只发送一次。 */
class EduBusinessRepository(baseUrl: String, authBaseUrl: String, private val user: String, private val password: String) {
    private val client = EduApi.defaultClient().newBuilder().retryOnConnectionFailure(false).build()
    private val api = EduApi(authBaseUrl, baseUrl, client)
    private var loggedIn = false
    private val selectionReferer = "/Xsxk/query/1"
    private val bookingReferer = "/cdjy/query/1/sq"

    private suspend fun login() {
        if (loggedIn) return
        when (api.login(user, password)) {
            EduApi.LoginResult.Success -> loggedIn = true
            is EduApi.LoginResult.WrongCredentials -> throw AcademicException(AcademicErrorKind.AUTH)
            is EduApi.LoginResult.NetworkError -> throw AcademicException(AcademicErrorKind.NETWORK)
        }
    }

    private suspend fun request(path: String, form: Map<String, String> = emptyMap(), body: JsonElement? = null,
                                referer: String = selectionReferer, write: Boolean = false): JsonElement {
        login()
        suspend fun call(): JsonElement {
            val raw = api.postForAcademic(path, form, body?.toString(), roleCode = "01", refererPath = referer, write = write)
            return try { businessJson.parseToJsonElement(raw) }
            catch (e: IllegalArgumentException) { throw AcademicException(AcademicErrorKind.PARSE, cause = e) }
        }
        return try { call() } catch (e: AcademicException) {
            if (write && (e.kind == AcademicErrorKind.NETWORK || e.kind == AcademicErrorKind.PARSE || e.kind == AcademicErrorKind.SERVER)) {
                throw AcademicException(AcademicErrorKind.SERVER,"提交结果暂无法确认，请刷新教务记录确认状态后再操作",e)
            }
            if (e.kind != AcademicErrorKind.AUTH) throw e
            loggedIn = false
            if (write) throw e
            login()
            call()
        }
    }

    private fun failure(response: JsonObject, fallback: String): Nothing = throw AcademicException(
        AcademicErrorKind.SERVER, plainTextFromHtml(response.text("message").ifBlank { response.text("msg") }).take(300).ifBlank { fallback }
    )

    private fun requireCode(response: JsonObject, success: String, fallback: String): JsonObject {
        if (response.text("code") != success) failure(response, fallback)
        return response
    }

    private fun selectionForm(term: SelectionTerm? = null, rule: String = "yixuan", keyword: String = "", page: Int = 1) =
        mapOf("p_pylx" to "1", "mxpylx" to "1", "p_sfgldjr" to "0", "p_sfredis" to "0", "p_sfsyxkgwc" to "0",
            "p_xkfsdm" to rule, "p_gjz" to keyword, "pageNum" to "$page", "pageSize" to "30", "p_sfhlctkc" to "0",
            "p_sfhllrlkc" to "0", "p_skjs" to "", "p_xiaoqu" to "", "p_kkyx" to "", "p_kclb" to "",
            "p_kxsj_xqj" to "", "p_kxsj_ksjc" to "", "p_kxsj_jsjc" to "", "p_kcdm_cxrw" to "", "p_kcdm_cxrw_zckc" to "",
            "p_kc_gjz" to "") + (term?.fields ?: emptyMap())

    suspend fun selectionOverview(): SelectionOverview {
        val raw = request("Xsxk/queryXkdqXnxq", selectionForm()).asObject()
        val xn = raw.text("p_xn"); val xq = raw.text("p_xq")
        if (xn.isBlank() || xq.isBlank()) failure(raw, "教务系统未返回选课学期")
        val fields = listOf("p_xn", "p_xq", "p_xnxq", "p_dqxn", "p_dqxq", "p_dqxnxq", "cxsfmt").associateWith(raw::text)
        val term = SelectionTerm(SemesterInfo(semesterIdFor(xn, xq), xn, xq, semesterLabelFor(xn, xq)), fields)
        return selectionStatus(term)
    }

    /** 查询同一选课学期的本人记录和轮次，用于提交后的快速核实。 */
    suspend fun selectionStatus(term: SelectionTerm): SelectionOverview {
        val result = request("Xsxk/queryYxkc", selectionForm(term)).asObject()
        if (result["yxkcList"] !is JsonArray || result["xkgzszList"] !is JsonArray) failure(result, "无法查询选课轮次")
        return SelectionOverview(term, result.rows("xkgzszList").map { it.rule() }.filter { it.id.isNotBlank() },
            result.rows("yxkcList").map { it.course(true) })
    }

    private suspend fun selectionWrite(path: String, form: Map<String,String>): JsonObject {
        val response = try {
            request(path, form, write = true).asObject()
        } catch (e: AcademicException) {
            throw SelectionSubmissionUncertainException(e)
        }
        if (response.text("jg").isBlank()) throw SelectionSubmissionUncertainException()
        return response
    }

    suspend fun courses(term: SelectionTerm, rule: SelectionRule, keyword: String, page: Int = 1): SelectionResult {
        val result = request("Xsxk/queryKxrw", selectionForm(term, rule.id, keyword, page)).asObject()
        if (result.text("jg") != "1") failure(result, "课程查询失败")
        val pageObj = result.obj("kxrwList") ?: throw AcademicException(AcademicErrorKind.PARSE)
        val latestRule = result.obj("xsxkPage")?.obj("xkgzszOne")?.rule()?.takeIf { it.id == rule.id } ?: rule
        if (result["yxkcList"] !is JsonArray || pageObj["list"] !is JsonArray) throw AcademicException(AcademicErrorKind.PARSE)
        val selected = result.rows("yxkcList").map { it.course(true) }
        val selectedTasks = selected.map { it.selectedId }.filter { it.isNotBlank() }.toSet()
        val courses = pageObj.rows("list").map { row -> row.course(false).copy(
            selected = row.text("xkzt") == "已选" || row.text("rwh") in selectedTasks
        ) }
            .filter { it.id.isNotBlank() }.distinctBy { it.id }
        return SelectionResult(latestRule, BusinessPage(courses, pageObj.text("total").toIntOrNull() ?: courses.size, page, 30), selected)
    }

    suspend fun select(term: SelectionTerm, rule: SelectionRule, course: SelectionCourse): String {
        if (!rule.isOpen() || rule.mode != "1" || rule.grouped || course.selected || course.id.isBlank()) {
            throw AcademicException(AcademicErrorKind.SERVER,"当前课程或选课轮次已不可提交，请刷新后查看最新状态")
        }
        val form = selectionForm(term, rule.id) + mapOf("p_id" to course.id, "p_xktjz" to "rwtjzyx", "p_xkxs" to "")
        if (rule.conflictCheck || course.conflict.isNotBlank()) {
            val check = request("Xsxk/cxmtctPd", form).asObject()
            if (check.text("jg") == "-9" && rule.conflictCheck) {
                throw AcademicException(AcademicErrorKind.SERVER,"该课程需要通过教务系统提交冲突选课申请")
            }
            if (check.text("jg") != "1") failure(check, "教务提示选课存在冲突，请核对后再操作")
        }
        if (!rule.isOpen()) throw AcademicException(AcademicErrorKind.SERVER,"选课窗口已关闭，请刷新后查看最新轮次")
        val result = selectionWrite("Xsxk/addGouwuche", form)
        if (result.text("jg") != "1") failure(result, "选课未成功")
        return plainTextFromHtml(result.text("message")).ifBlank { "选课成功" }
    }

    suspend fun withdraw(term: SelectionTerm, course: SelectionCourse): String {
        require(course.canWithdraw && course.id.isNotBlank())
        val result = selectionWrite("Xsxk/tuike", selectionForm(term, "yixuan") + ("p_id" to course.id))
        if (result.text("jg") != "1") failure(result, "退课未成功")
        return plainTextFromHtml(result.text("message")).ifBlank { "退课成功" }
    }

    private fun bookingForm(semester: SemesterInfo, page: Int) =
        listOf("xqj", "ksrq", "jsrq", "xiaoqu", "jxl", "sjjc", "sqsj", "sqsj1", "zc", "qsjsz", "cd", "syr", "yt",
            "ksjc", "jsjc", "syryxdw", "sjzt", "myorder").associateWith { "" } + mapOf(
            "xn" to semester.xn, "xq" to semester.xq, "flag" to "sq", "shzt" to "A", "pageNum" to "$page", "pageSize" to "30")

    suspend fun bookingOverview(chosen: SemesterInfo? = null): BookingOverview {
        login()
        val term = request("component/querydangqianxnxq", referer = bookingReferer).asObject()
        val xn = term.text("XN"); val xq = term.text("XQ")
        if (xn.isBlank() || xq.isBlank()) throw AcademicException(AcademicErrorKind.PARSE)
        val current = SemesterInfo(semesterIdFor(xn, xq), xn, xq, semesterLabelFor(xn, xq), true)
        val semesters = request("component/queryxnxqdata", referer = bookingReferer).asRows().mapNotNull {
            val y = it.text("XN"); val q = it.text("XQ")
            if (y.isBlank() || q.isBlank()) null else SemesterInfo(semesterIdFor(y,q), y,q, semesterLabelFor(y,q), y==xn && q==xq)
        }.distinctBy { it.id }.ifEmpty { listOf(current) }
        val semester = semesters.firstOrNull { it.id == chosen?.id } ?: current
        val profile = request("user/me", referer = bookingReferer).asObject().let {
            BookingProfile(it.text("yhdm"), it.text("xm"), it.text("xm_en"), it.text("bmmc"), it.text("bmmc_en"), it.text("bmdm"), it.text("lxdh"))
        }
        val campuses = requireCode(request("component/queryXiaoqu?pylx=1", referer = bookingReferer).asObject(), "200", "无法查询校区")
            .rows("content").map { BookingCampus(it.text("dm"), it.text("mc")) }.filter { it.code.isNotBlank() }
        val periods = request("cdjy/queryjtsj", referer = bookingReferer).asRows().mapNotNull {
            it.text("XJ").toIntOrNull()?.takeIf { n -> n > 0 }
                ?.let { n -> BookingPeriod(n,it.text("XJMS").ifBlank { "第${n}节" }) }
        }.distinctBy { it.number }.sortedBy { it.number }
        // jglx=1 returns the 35-minute undergraduate timetable. The server currently ignores
        // weekday filters, so its generic two-section structure applies only to Mon/Wed/Fri.
        val officialSections = try {
            parseBookingSchedule(request("component/queryKbjg", mapOf(
                "xn" to semester.xn, "xq" to semester.xq, "jglx" to "1"
            ), referer = bookingReferer))
        } catch (e: AcademicException) {
            emptyList()
        }
        val schedule = if (periods.isNotEmpty() && periods.all { period -> officialSections.any { it.section == period.number } }) {
            BookingSchedule(listOf(1, 3, 5).associateWith { officialSections })
        } else BookingSchedule()
        val ranges = request("component/queryJxrlKsJsRq", mapOf("xn" to semester.xn, "xq" to semester.xq), referer = bookingReferer).asRows().mapNotNull {
            val start = date(it.text("ksrq")); val end = date(it.text("jsrq"))
            if (start != null && end != null && start <= end) BookingDateRange(start,end) else null
        }.sortedBy { it.start }
        val status = requireCode(request("cdjy/queryKgzt", bookingForm(semester,1), referer = bookingReferer).asObject(), "0", "无法查询场地借用开放状态")
        val accepting = status.obj("content")?.text("kgzt") == "1"
        return BookingOverview(semester,semesters,campuses,periods,ranges,accepting,profile,applications(semester),schedule)
    }

    suspend fun applications(semester: SemesterInfo, page: Int = 1): BusinessPage<BookingApplication> {
        val result = requireCode(request("cdjy/queryChangDiJieYong/1", bookingForm(semester,page), referer = bookingReferer).asObject(), "0", "预约记录查询失败")
        val payload = result.obj("content") ?: throw AcademicException(AcademicErrorKind.PARSE)
        val items = payload.rows("list").map { row ->
            val details = row.rows("xuhs")
            BookingApplication(row.text("id"), row.text("yshjdztxsmc").ifBlank { "待处理" }, row.text("rs").toIntOrNull() ?: 0,
                details.map { if (it.text("ksrq") == it.text("jsrq")) it.text("ksrq") else "${it.text("ksrq")} ~ ${it.text("jsrq")}" }.distinct().joinToString("、"),
                details.flatMap { it.rows("cds") }.map { it.text("cdmc") }.distinct().joinToString("、"),
                details.flatMap { it.rows("sjs") }.map { "第${it.text("ksjc")}-${it.text("jsjc")}节" }.distinct().joinToString("、"),
                details.map { plainTextFromHtml(it.text("jyyy")) }.distinct().joinToString("、"))
        }
        return BusinessPage(items,payload.text("total").toIntOrNull() ?: items.size,page,30)
    }

    suspend fun rooms(query: BookingQuery, page: Int = 1): BookingRooms {
        require(query.start > 0 && query.end >= query.start && query.people > 0 && query.campus.code.isNotBlank())
        val day = query.date.toString(); val xn = query.semester.xn; val xq = query.semester.xq
        val days = query.date.dayOfWeek.value.toString()
        val calendar = request("component/queryZcByRiQiAndXqj", mapOf("xn" to xn,"xq" to xq,"ksrq" to day,"jsrq" to day,"xqjList" to "[$days]"), referer = bookingReferer)
        val values = calendar as? JsonArray ?: failure(calendar.asObject(),"该日期不在教务日历内")
        val bits = (values.getOrNull(0) as? JsonPrimitive)?.contentOrNull.orEmpty()
        val label = (values.getOrNull(1) as? JsonPrimitive)?.contentOrNull.orEmpty()
        if ('1' !in bits || bits.any { it != '0' && it != '1' }) throw AcademicException(AcademicErrorKind.SERVER,"该日期不在可借用教学周内")
        val form = mapOf("pageNum" to "$page","pageSize" to "40","xn" to xn,"xq" to xq,"key" to query.keyword,
            "kkyx" to "","jxl" to "","hlct" to "0","lc" to "","sfjtjs" to "2","zysfkyd" to "2","pylx" to "1","jslx" to "",
            "zws" to query.people.toString(),"kszws" to "0","sfjysy" to "1","sfpksy" to "","xiaoqu" to query.campus.code,"sybm" to "",
            "ttbkid" to "","ksrq" to day,"jsrq" to day,"enabled_cdsjkg" to "1","bjrs" to "false","displaytopbc" to "0","show2query" to "0",
            "order_text" to "dm asc","order_keys" to "","jxldefaultval" to "","cdlbdefaultval" to "") +
            mapOf("xn" to xn,"xq" to xq,"zc" to bits,"xqj" to days,"ksjc" to query.start.toString(),"jsjc" to query.end.toString()).mapKeys { "sysj[0][${it.key}]" }
        val payload = request("component/queryDiDian", form, referer = bookingReferer).asObject()
        if (payload["list"] !is JsonArray) failure(payload,"场地查询失败")
        val items = payload.rows("list").map { BookingRoom(it.text("dm"),it.text("mc"),it.text("jxlmc"),it.text("lbmc"),it.text("zws").toIntOrNull(),
            it.text("kgzt") != "0" && it.text("sfct") != "1" && it.text("_disabled") != "true") }.filter { it.code.isNotBlank() }
        return BookingRooms(query,bits,label,BusinessPage(items,payload.text("total").toIntOrNull() ?: items.size,page,40))
    }

    suspend fun book(profile: BookingProfile, draft: BookingDraft): String {
        require(draft.room.available && draft.reason.isNotBlank() && draft.contact.isNotBlank() && profile.id.isNotBlank())
        val q = draft.search.query; val day = q.date.toString(); val weekday = q.date.dayOfWeek.value.toString()
        val timeline = buildJsonObject { put("xqj",weekday); put("ksjc",q.start.toString()); put("jsjc",q.end.toString()) }
        val detail = buildJsonObject {
            put("xuhhao",1); put("ksrq",day); put("jsrq",day); put("rs",q.people); put("jyyy",draft.reason)
            put("zc",draft.search.weekBits); put("qsjsz",draft.search.weekLabel); put("xqj",weekday); put("ksjc",q.start.toString()); put("jsjc",q.end.toString())
            put("jyxq",""); put("sfsysb",if (draft.usesEquipment) "1" else "0"); put("jyjs",""); put("cddm",draft.room.code); put("cdmc",draft.room.name)
            put("xn",q.semester.xn); put("xq",q.semester.xq); put("xiaoqu",q.campus.code); put("zysfkyd","2"); put("sfjtjs","2")
        }
        val payload = buildJsonObject {
            put("id",""); put("jhdh",""); put("xn",q.semester.xn); put("xq",q.semester.xq); put("xiaoqu",q.campus.code); put("rs",q.people)
            put("sqr",profile.name); put("sqr_en",profile.nameEn.ifBlank { profile.name }); put("sqrzgh",profile.id); put("sqrdh",draft.contact)
            put("syr",profile.name); put("syr_en",profile.nameEn.ifBlank { profile.name }); put("syrzgh",profile.id); put("syrdh",draft.contact)
            put("sqrdw",profile.department); put("sqrdw_en",profile.departmentEn.ifBlank { profile.department }); put("syrdwdm",profile.departmentCode)
            put("sqrdwdh",""); put("shjs",""); put("shjsxm",""); put("shjsxm_en",""); put("shyj",""); put("jyyy",draft.reason)
            put("xnxw",""); put("sfsjysxtly",""); put("shbj","1"); put("cdjymxlist",JsonArray(listOf(detail))); put("jtsjlist",JsonArray(listOf(timeline)))
        }
        val response = request("cdjy/addChangDiJieYongShenQing/1",body = payload,referer = bookingReferer,write = true).asObject()
        requireCode(response,"200","预约提交失败")
        return plainTextFromHtml(response.text("msg")).ifBlank { "预约申请已提交" }
    }
}
