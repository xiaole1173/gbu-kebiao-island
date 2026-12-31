package com.gbu.classisland.edu

import com.gbu.classisland.model.SectionTime
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.net.InetAddress
import java.net.ServerSocket
import java.time.LocalDate
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread

class EduBusinessTest {
    private val rule = SelectionRule("round","选课","1",true,100_000,200_000,90_000,10_000,"","","",false,false)

    @Test fun selectionUsesServerClockAndOpeningWindow() {
        assertFalse(rule.isOpen(10_000))
        assertTrue(rule.isOpen(20_000))
        assertTrue(rule.isOpen(120_000))
        assertFalse(rule.isOpen(120_001))
    }

    @Test fun closedOrIncompleteRulesNeverEnableSelection() {
        assertFalse(rule.copy(openFlag=false).isOpen(50_000))
        assertFalse(rule.copy(startsAt=null).isOpen(50_000))
        assertFalse(rule.copy(endsAt=null).isOpen(50_000))
    }

    @Test fun pagingUsesServerTotal() {
        assertTrue(BusinessPage(listOf(1),54,1,30).hasMore)
        assertFalse(BusinessPage(listOf(1),54,2,30).hasMore)
    }

    @Test fun bookingTimesMatchEachWeekdayAndWeekendIsMarkedAsReference() {
        val schedule = BookingSchedule()
        val monday = LocalDate.of(2027,1,4)
        val period = BookingPeriod(3,"第3小节")
        for (offset in 0L..6L) {
            val date = monday.plusDays(offset)
            val tueThu = offset == 1L || offset == 3L
            assertEquals(if(tueThu) "第3小节  09:20–09:55" else "第3小节  09:30–10:05",schedule.label(period,date))
            assertEquals(if(tueThu) "08:00–09:55" else "08:00–10:05", schedule.range(date,1,3))
            assertEquals(offset >= 5L,schedule.source(date).contains("参考"))
        }
        assertEquals(listOf("08:00–09:15","09:30–10:45","11:00–12:15","12:30–13:45","14:00–15:15",
            "15:30–16:45","17:00–18:15","18:30–19:45","20:00–21:15"),
            (1..18 step 2).map { schedule.range(monday,it,it+1) })
        assertEquals(listOf("08:00–09:55","10:10–12:05","12:20–14:15","14:30–16:25","16:40–18:35","18:50–20:45"),
            (1..18 step 3).map { schedule.range(monday.plusDays(1),it,it+2) })
    }

    @Test fun officialBookingTimeTakesPriorityForItsOwnWeekday() {
        val raw = Json.parseToJsonElement("""{"code":200,"content":[
            {"xj":"3","kssj":"09:35","jssj":"10:10"},
            {"xj":"1","kssj":"08:05","jssj":"08:40"},
            {"xj":"2","kssj":"invalid","jssj":"09:15"}] }""")
        val official = parseBookingSchedule(raw)
        assertEquals(listOf(SectionTime(1,"08:05","08:40"),SectionTime(3,"09:35","10:10")),official)
        val schedule = BookingSchedule(mapOf(1 to official))
        val monday = LocalDate.of(2027,1,4)
        assertEquals("08:05–10:10",schedule.range(monday,1,3))
        assertEquals("08:00–09:55",schedule.range(monday.plusDays(1),1,3))
        assertEquals("时间来自教务作息",schedule.source(monday))
    }

    @Test fun businessWritesAreNeverRetriedOrRedirected() = runBlocking {
        LocalEduServer { request ->
            if (request.path == "/redirect") LocalResponse("302 Found\r\nLocation: /retry")
            else LocalResponse("503 Service Unavailable\r\nRetry-After: 0")
        }.use { server ->
            val api = EduApi(baseUrl = server.url)
            for ((path, kind) in listOf("retry" to AcademicErrorKind.SERVER, "redirect" to AcademicErrorKind.AUTH)) {
                server.requests.clear()
                try {
                    api.postForAcademic(path,mapOf("value" to "test"),write = true)
                    fail("Expected $kind")
                } catch (e: AcademicException) {
                    assertEquals(kind,e.kind)
                }
                assertEquals(1,server.requests.size)
            }
        }
    }

    @Test fun businessSubmissionsUseStudentRoleAndExpectedPayloads() = runBlocking {
        LocalEduServer { request ->
            when (request.path) {
                "/iaaa/oauthlogin.do" -> LocalResponse(body = """{"success":true,"token":"test"}""")
                "/Xsxk/addGouwuche", "/Xsxk/tuike" -> LocalResponse(body = """{"jg":"1"}""")
                "/cdjy/addChangDiJieYongShenQing/1" -> LocalResponse(body = """{"code":200}""")
                else -> LocalResponse()
            }
        }.use { server ->
            val repo = EduBusinessRepository(server.url,server.url,"test-user","test-password")
            val semester = SemesterInfo("2026-2027-1","2026-2027","1","秋季")
            val term = SelectionTerm(semester,mapOf("p_xn" to semester.xn,"p_xq" to semester.xq))
            val now = System.currentTimeMillis()
            val openRule = rule.copy(startsAt = now-60_000,endsAt = now+60_000,serverNow = null)
            val course = SelectionCourse("task-id","TEST","Test course","","","","1","","","","",false,false,"round","","")
            assertEquals("选课成功",repo.select(term,openRule,course))
            assertEquals("退课成功",repo.withdraw(term,course.copy(id="selected-id",selected=true,canWithdraw=true)))

            val campus = BookingCampus("test-campus","Campus")
            val query = BookingQuery(semester, LocalDate.of(2027,1,4),3,4,10,campus)
            val room = BookingRoom("test-room","Room","","",20,true)
            val search = BookingRooms(query,"0010","3",BusinessPage(listOf(room),1,1,40))
            val profile = BookingProfile("test-id","Test user","","Department","","dept","")
            assertEquals("预约申请已提交",repo.book(profile,BookingDraft(room,search,"Study","123456",true)))

            val writes = server.requests.filter { it.path.startsWith("/Xsxk/") || it.path.startsWith("/cdjy/") }
            assertEquals(listOf("/Xsxk/addGouwuche","/Xsxk/tuike","/cdjy/addChangDiJieYongShenQing/1"),writes.map { it.path })
            assertTrue(writes.all { it.headers["rolecode"] == "01" })
            assertTrue(writes[0].body.contains("p_id=task-id"))
            assertTrue(writes[0].body.contains("p_xktjz=rwtjzyx"))
            assertTrue(writes[1].body.contains("p_id=selected-id"))
            val booking = Json.parseToJsonElement(writes[2].body).jsonObject
            val detail = booking.getValue("cdjymxlist").jsonArray.single().jsonObject
            assertEquals("1",booking.getValue("shbj").jsonPrimitive.content)
            assertEquals("2027-01-04",detail.getValue("ksrq").jsonPrimitive.content)
            assertEquals("1",detail.getValue("xqj").jsonPrimitive.content)
            assertEquals("3",detail.getValue("ksjc").jsonPrimitive.content)
            assertEquals("4",detail.getValue("jsjc").jsonPrimitive.content)
            assertEquals("test-room",detail.getValue("cddm").jsonPrimitive.content)
        }
    }

    @Test fun selectionDistinguishesExplicitRejectionFromUncertainWriteAndCanReadStatusWithoutResubmitting() = runBlocking {
        LocalEduServer { request ->
            when (request.path) {
                "/iaaa/oauthlogin.do" -> LocalResponse(body = """{"success":true,"token":"test"}""")
                "/Xsxk/addGouwuche" -> if (request.body.contains("p_id=full")) {
                    LocalResponse(body = """{"jg":"-1","message":"课程已满"}""")
                } else LocalResponse("503 Service Unavailable\r\nRetry-After: 0")
                "/Xsxk/queryYxkc" -> LocalResponse(body = """{"xkgzszList":[],"yxkcList":[{"id":"record","rwh":"rwh-unknown","kcmc":"Test course"}]}""")
                else -> LocalResponse()
            }
        }.use { server ->
            val repo = EduBusinessRepository(server.url,server.url,"test-user","test-password")
            val term = SelectionTerm(SemesterInfo("2026-2027-1"),mapOf("p_xn" to "2026-2027","p_xq" to "1"))
            val now = System.currentTimeMillis()
            val openRule = rule.copy(startsAt=now-60_000,endsAt=now+60_000,serverNow=null)
            val course = SelectionCourse("full","TEST","Test course","","","","1","","","","",false,false,"round","rwh-full","")
            try {
                repo.select(term,openRule,course)
                fail("Expected business rejection")
            } catch (e: AcademicException) {
                assertEquals("课程已满",e.message)
            }
            try {
                repo.select(term,openRule,course.copy(id="unknown",selectedId="rwh-unknown"))
                fail("Expected uncertain write")
            } catch (e: SelectionSubmissionUncertainException) {
                assertEquals("提交结果暂无法确认",e.message)
            }
            val status = repo.selectionStatus(term)
            assertEquals("rwh-unknown",status.selected.single().selectedId)
            assertEquals(listOf("/Xsxk/addGouwuche","/Xsxk/addGouwuche","/Xsxk/queryYxkc"),
                server.requests.filter { it.path.startsWith("/Xsxk/") }.map { it.path })
        }
    }

    private data class LocalRequest(val path: String, val headers: Map<String,String>, val body: String)
    private data class LocalResponse(val status: String = "200 OK", val body: String = "{}")

    private class LocalEduServer(respond: (LocalRequest) -> LocalResponse) : java.io.Closeable {
        private val server = ServerSocket(0,10,InetAddress.getByName("127.0.0.1"))
        val url = "http://127.0.0.1:${server.localPort}"
        val requests = CopyOnWriteArrayList<LocalRequest>()
        private val worker = thread(isDaemon = true) {
            while (!server.isClosed) {
                val socket = try { server.accept() } catch (e: java.net.SocketException) { break }
                socket.use {
                    val input = it.getInputStream().bufferedReader()
                    val path = input.readLine().orEmpty().split(' ').getOrElse(1) { "" }.substringBefore('?')
                    val headers = mutableMapOf<String,String>()
                    while (true) {
                        val line = input.readLine() ?: break
                        if (line.isEmpty()) break
                        headers[line.substringBefore(':').lowercase()] = line.substringAfter(':').trim()
                    }
                    val body = buildString {
                        repeat(headers["content-length"]?.toIntOrNull() ?: 0) { append(input.read().toChar()) }
                    }
                    val request = LocalRequest(path,headers,body)
                    requests += request
                    val response = respond(request)
                    val bytes = response.body.toByteArray()
                    val output = it.getOutputStream()
                    output.write("HTTP/1.1 ${response.status}\r\nContent-Type: application/json\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n".toByteArray())
                    output.write(bytes)
                }
            }
        }
        override fun close() {
            server.close()
            worker.join(1000)
        }
    }
}
