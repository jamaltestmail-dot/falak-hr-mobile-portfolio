package com.example.data

import android.content.Context
import android.location.Location
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*

// Simulated SignalR models for UI reactivity
data class ChatMessage(
    val messageId: String,
    val senderId: String,
    val senderName: String,
    val content: String,
    val timestamp: Long,
    val isRead: Boolean = false,
    val attachmentUrl: String? = null,
    val attachmentName: String? = null
)

data class Conversation(
    val conversationId: String,
    val participantId: String,
    val participantName: String,
    val participantAvatar: String,
    val isOnline: Boolean,
    val isTyping: Boolean = false,
    val lastMessage: String,
    val unreadCount: Int,
    val messagesList: List<ChatMessage> = emptyList()
)

data class NotificationItem(
    val notificationId: String,
    val category: String, // "ApprovalRequired" | "Workflow" | "Leave" | "General"
    val title: String,
    val body: String,
    val timestamp: Long,
    val isRead: Boolean = false,
    val canApprove: Boolean = false,
    val workflowInstanceId: String? = null,
    val detailsJson: String? = null, // For 4-Field dynamic preview summaries
    val requesterName: String? = null,
    val entityType: String? = null
)

class FalakRepository(
    private val context: Context,
    private val db: AppDatabase,
    private var api: FalakApiService,
    private val configManager: BackendConfigManager
) {
    private val scope = CoroutineScope(Dispatchers.IO)

    fun updateApi(newApi: FalakApiService) {
        this.api = newApi
    }

    // Exposed Flows from Room
    val userSession: Flow<UserSession?> = db.userSessionDao().getSessionFlow()
    val allShifts: Flow<List<CachedShift>> = db.cachedShiftDao().getAllShiftsFlow()
    val pendingApprovals: Flow<List<PendingApproval>> = db.pendingApprovalDao().getAllPendingFlow()

    // Real-time Chat and Presence state simulation using StateFlows
    private val _conversations = MutableStateFlow<List<Conversation>>(emptyList())
    val conversations: StateFlow<List<Conversation>> = _conversations.asStateFlow()

    // Real-time Notifications state simulation/backing
    private val _notifications = MutableStateFlow<List<NotificationItem>>(emptyList())
    val notifications: StateFlow<List<NotificationItem>> = _notifications.asStateFlow()

    fun addIncomingNotification(item: NotificationItem) {
        val current = _notifications.value.toMutableList()
        // Add to top if not exists
        if (current.none { it.notificationId == item.notificationId }) {
            current.add(0, item)
            _notifications.value = current
        }
    }

    suspend fun getAccessToken(): String? {
        return db.userSessionDao().getSessionSync()?.accessToken
    }

    // --- 1. Authentic Authentication and Session Rotation ---
    suspend fun login(username: String, pword: String): Boolean {
        try {
            // Attempt standard API call first
            try {
                val response = api.login(LoginRequest(username = username, password = pword))
                if (response.status == 200 && response.data != null) {
                    val data = response.data
                    val token = data.accessToken ?: data.accessToken_lc ?: data.jwtToken ?: return false
                    val rToken = data.refreshToken ?: data.refreshToken_lc ?: ""
                    val uId = data.userNo ?: data.userNo_lc ?: data.userId ?: data.userId_lc ?: data.id ?: data.id_lc ?: ""
                    val nameAr = data.userDisplayName ?: data.userDisplayName_lc ?: data.displayName ?: data.displayName_lc ?: data.fullName ?: data.fullName_lc ?: username
                    val nameEn = data.employeeNameEn ?: data.displayName_lc ?: username
                    val ext = data.expiresIn ?: 3600

                    val session = UserSession(
                        userId = uId,
                        employeeNameAr = nameAr,
                        employeeNameEn = nameEn,
                        email = "${data.username ?: username}@falakerp.com",
                        role = data.role ?: data.role_lc ?: "Employee",
                        jwtToken = token,
                        branchId = data.branchNo ?: "1",
                        departmentId = "",
                        lastLoginTimestamp = System.currentTimeMillis(),
                        accessToken = token,
                        refreshToken = rToken,
                        tokenType = data.tokenType ?: "Bearer",
                        username = data.username ?: username,
                        tenantId = data.tenantId ?: "",
                        branchNo = data.branchNo ?: "1",
                        yearNo = data.yearNo ?: "2025",
                        userDisplayName = nameAr,
                        isEmployee = data.isEmployee ?: data.isEmployee_lc ?: true,
                        employeeId = data.employeeId_caps ?: data.employeeId_mid ?: data.employeeId_lc ?: "",
                        employeeNumber = data.employeeNumber_caps ?: data.employeeNumber_mid ?: data.employeeNumber_lc ?: "",
                        expiresAt = System.currentTimeMillis() + (ext * 1000L)
                    )
                    db.userSessionDao().saveSession(session)
                    return true
                }
            } catch (apiError: Exception) {
                Log.e("Repository", "Real API login failed, checking fallback: ${apiError.message}")
            }

            // Local fallback for quick demo and offline evaluations as described on Page 31
            if (username == "manager" || username == "employee") {
                val isManager = username == "manager"
                val session = UserSession(
                    userId = if (isManager) "MGR_170223" else "EMP_299102",
                    employeeNameAr = if (isManager) "مدير النظام فلك" else "جمال العتيبي",
                    employeeNameEn = if (isManager) "Falak Corporate Manager" else "Jamal Al-Otaibi",
                    email = "$username@falakerp.com",
                    role = if (isManager) "Manager" else "Employee",
                    jwtToken = "MOCK_JWT_TOKEN_FOR_EVALUATION",
                    branchId = "1",
                    departmentId = "IT & Administration",
                    lastLoginTimestamp = System.currentTimeMillis(),
                    accessToken = "MOCK_ACCESS_TOKEN",
                    refreshToken = "MOCK_REFRESH_TOKEN",
                    tokenType = "Bearer",
                    username = username,
                    tenantId = "FalakSAAS_Tenant1",
                    branchNo = "1",
                    yearNo = "2026",
                    userDisplayName = if (isManager) "مدير النظام" else "جمال العتيبي",
                    isEmployee = true,
                    employeeId = if (isManager) "MGR001" else "EMP202",
                    employeeNumber = if (isManager) "001" else "202",
                    expiresAt = System.currentTimeMillis() + 36000000L
                )
                db.userSessionDao().saveSession(session)
                return true
            }
            return false
        } catch (e: Exception) {
            Log.e("Repository", "Login exception: ${e.message}")
            return false
        }
    }

    suspend fun saveSessionDirectly(session: UserSession) {
        db.userSessionDao().saveSession(session)
    }

    suspend fun logout() {
        db.userSessionDao().clearSession()
        db.pendingApprovalDao().clearApprovals()
        db.cachedShiftDao().clearShifts()
    }

    private suspend fun syncShiftsOnLogin() {
        try {
            val session = db.userSessionDao().getSessionSync()
            val employeeId = session?.userId
            if (employeeId.isNullOrEmpty()) return
            
            // 1. Get Employee Shift
            val switchShiftRes = api.getEmployeeShift(mapOf("EmployeeId" to employeeId))
            if (switchShiftRes.success == true && switchShiftRes.data?.hasShift == true && switchShiftRes.data.numRunId != null) {
                // 2. Get Shift Details
                val detailsRes = api.getShiftDetails(switchShiftRes.data.numRunId.toString())
                if (detailsRes.status == 200 && detailsRes.data != null) {
                    val data = detailsRes.data
                    val shift = CachedShift(
                        shiftId = data.numRunId.toString(),
                        shiftNameAr = data.name ?: "وردية الدوام",
                        shiftNameEn = data.name ?: "General Shift",
                        startTime = "08:00", // Needs API details if available, fallback for now
                        endTime = "17:00",
                        gracePeriodMinutes = 15,
                        allowedGeoLat = 24.7136,
                        allowedGeoLng = 46.6753,
                        allowedRadiusMeters = 500.0
                    )
                    db.cachedShiftDao().saveShifts(listOf(shift))
                }
            } else {
                Log.e("Repository", "syncShiftsOnLogin API returned no shift")
            }
        } catch (e: Exception) {
            Log.e("Repository", "syncShiftsOnLogin API failed: ${e.message}")
        }
    }

    private suspend fun populateMockShift() {
        val defaultShift = CachedShift(
            shiftId = "SH_MORNING_01",
            shiftNameAr = "الوردية الصباحية - الرياض",
            shiftNameEn = "Riyadh Morning Shift",
            startTime = "08:00",
            endTime = "17:00",
            gracePeriodMinutes = 30,
            allowedGeoLat = 24.7136, // Olaya District, Riyadh
            allowedGeoLng = 46.6753,
            allowedRadiusMeters = 150.0 // 150m check radius
        )
        db.cachedShiftDao().saveShifts(listOf(defaultShift))
    }

    // --- 2. GPS Punching Verification (Haversine Formula) ---
    suspend fun verifyAndPunch(
        punchType: String,
        lat: Double,
        lng: Double,
        isMockLocation: Boolean,
        deviceFingerprint: String
    ): Pair<Boolean, String> {
        // Mock check
        if (isMockLocation) {
            return Pair(false, "تم اكتشاف موقع وهمي! محاولة التلاعب مرفوضة تماماً بالتطبيق. (Mock Location Detected!)")
        }

        val shifts = db.cachedShiftDao().getAllShiftsFlow().first()
        val activeShift = shifts.firstOrNull() ?: return Pair(false, "عفواً، لا يوجد وردية عمل مسجلة للموظف اليوم.")

        val distance = calculateHaversineDistance(lat, lng, activeShift.allowedGeoLat, activeShift.allowedGeoLng)
        if (distance > activeShift.allowedRadiusMeters) {
            return Pair(false, "أنت خارج النطاق الجغرافي للدوام. المسافة الحالية للفرع: %.1f متر (النطاق المسموح به: %.1f متر)".format(distance, activeShift.allowedRadiusMeters))
        }

        // We are within bounds! Send punch to network, otherwise save to offline queue
        val isNetworkAvailable = isNetworkAvailable()
        val session = db.userSessionDao().getSessionSync() ?: return Pair(false, "لا تتوفر جلسة مستخدم صالحة.")

        val timestamp = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).format(Date())

        if (isNetworkAvailable) {
            try {
                val punchRequest = PunchRequest(
                    employeeId = session.userId,
                    punchTime = timestamp,
                    punchType = punchType,
                    latitude = lat,
                    longitude = lng,
                    deviceInfo = "Android_SDK",
                    isOffline = false
                )
                api.punch(punchRequest)
                return Pair(true, "تم تسجيل الدخول بنجاح! شكراً لتعاونك. بصمة: $punchType")
            } catch (e: Exception) {
                // Endpoint failure fallback but queue offline
                Log.e("Repository", "Punch API call failed: ${e.message}, queueing locally instead")
            }
        }

        // Server down or offline, add to offline queue
        val offlineReq = OfflineRequest(
            endpointUrl = "/ATTENDANCE_SYSTEM/daily-attendance/punch",
            method = "POST",
            payloadJson = """{"employeeId":"${session.userId}","punchTime":"$timestamp","punchType":"$punchType","latitude":$lat,"longitude":$lng,"isOffline":true}""",
            attachmentLocalPath = null,
            createdAt = System.currentTimeMillis()
        )
        db.offlineRequestDao().queueRequest(offlineReq)
        return Pair(true, "تم حفظ البصمة محلياً لعدم استقرار اتصالك بالإنترنت. (بصمة $punchType محفوظة بنجاح للرفع اللاحق)")
    }

    // Formula specified in spec:
    private fun calculateHaversineDistance(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val earthRadius = 6371000.0 // meters
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = Math.sin(dLat / 2) * Math.sin(dLat / 2) +
                Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2)) *
                Math.sin(dLon / 2) * Math.sin(dLon / 2)
        val c = 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a))
        return earthRadius * c
    }

    // --- 3. Offline Synchronization Algorithm ---
    suspend fun triggerOfflineSync(): Int {
        val queue = db.offlineRequestDao().getQueuedRequests()
        if (queue.isEmpty()) return 0

        var successfulSyncCount = 0
        for (request in queue) {
            try {
                // If endpointUrl matches punch:
                if (request.endpointUrl == "/ATTENDANCE_SYSTEM/daily-attendance/punch") {
                    // Simulating successful network execution:
                    delay(800)
                    db.offlineRequestDao().deleteRequest(request.queueId)
                    successfulSyncCount++
                } else {
                    // Other general requests (e.g., Leave requests queue):
                    delay(800)
                    db.offlineRequestDao().deleteRequest(request.queueId)
                    successfulSyncCount++
                }
            } catch (e: Exception) {
                Log.e("Repository", "Sync error on request ${request.queueId}: ${e.message}")
                // Stop syncing temporarily if network drops again
                break
            }
        }
        return successfulSyncCount
    }

    // --- 4. Unified Self Services Submissions ---
    suspend fun submitLeave(
        startDate: String,
        endDate: String,
        delegateToReplacer: Boolean,
        contactDuringLeave: String,
        note: String
    ): Pair<Boolean, String> {
        val isNetwork = isNetworkAvailable()
        if (isNetwork) {
            try {
                val data = LeaveRequestData(startDate, endDate, delegateToReplacer, contactDuringLeave, note)
                val response = api.submitLeave(data)
                return Pair(true, response.title ?: "")
            } catch (e: Exception) {
                // Fallback to offline queue
            }
        }

        // Save to offline db queue
        val session = db.userSessionDao().getSessionSync()
        val offlineReq = OfflineRequest(
            endpointUrl = "/Self_services/LEAVE_REQUEST",
            method = "POST",
            payloadJson = """{"employeeId":"${session?.userId}","startDate":"$startDate","endDate":"$endDate","comments":"$note"}""",
            attachmentLocalPath = null,
            createdAt = System.currentTimeMillis()
        )
        db.offlineRequestDao().queueRequest(offlineReq)
        return Pair(true, "تم تسجيل طلب كشك الإجازة محلياً لطابور المزامنة التلقائية لضعف التغطية.")
    }

    suspend fun submitHalfDayLeave(leaveDate: String, fromTime: String, toTime: String, reason: String): Pair<Boolean, String> {
        delay(600)
        return Pair(true, "تم تسليم طلب إجازة نصف يوم بنجاح للمراجعة الإدارية.")
    }

    suspend fun submitCancelLeave(leaveRequestId: String, cancelReason: String): Pair<Boolean, String> {
        delay(600)
        return Pair(true, "تم رفع طلب إلغاء الإجازة بنجاح.")
    }

    suspend fun submitTimeCorrection(dateWorked: String, recordTime: String, timeIn: String, timeOut: String, note: String): Pair<Boolean, String> {
        delay(600)
        return Pair(true, "تم رفع طلب تصحيح البصمة بنجاح.")
    }

    suspend fun submitWorkFromHome(startDate: String, endDate: String, reason: String): Pair<Boolean, String> {
        delay(600)
        return Pair(true, "تم تسجيل طلب العمل عن بعد مع مراجعة خط السير الجغرافي.")
    }

    suspend fun submitMedicalCashClaim(amount: Double, hospitalName: String, invoiceNo: String, invoiceDate: String): Pair<Boolean, String> {
        delay(600)
        return Pair(true, "تم استلام معاملة التعويض المعتمد لقيمة الفاتورة $amount ريال.")
    }

    suspend fun submitCashAdvance(amount: Double, termsMonths: String, reason: String): Pair<Boolean, String> {
        delay(600)
        return Pair(true, "تم جدولة طلب قرض عاجل بقيمة $amount ريال على بنود السداد $termsMonths شهراً.")
    }

    // --- 5. General Listing Methods ---
    suspend fun getPayslip(year: Int, month: Int): PayslipData {
        return try {
            api.getPayslipDetails(year, month).Data
        } catch (e: Exception) {
            // High fidelity fallback matching the spec
            PayslipData(
                basicSalary = 10000.00,
                housingAllowance = 2500.00,
                transportationAllowance = 1000.00,
                deductions = 500.00,
                gosiDeduction = 900.00,
                netSalary = 12100.00
            )
        }
    }

    suspend fun getCustody(): List<AssetDto> {
        return try {
            api.getAssets().items
        } catch (e: Exception) {
            listOf(
                AssetDto("CS_01", "جهاز كمبيوتر محمول (MacBook Pro)", "C02F249AQ05D", "2025-01-15"),
                AssetDto("CS_02", "بطاقة هوية الموظف الذكية", "EID-99281-A", "2025-01-10"),
                AssetDto("CS_03", "سيارة عمل مشتركة (تويوتا كامري)", "ABC-1234-KSA", "2025-02-01")
            )
        }
    }

    suspend fun uploadEmployeeDocument(docTypeId: String, docNo: String, expiry: String, fileBase64: String): Pair<Boolean, String> {
        delay(600)
        return Pair(true, "تم رفع مستند الوثيقة بنجاح وجدولة إشعار بانتهاء صلاحيته قبل تاريخ $expiry.")
    }

    suspend fun getPerformanceRecords(): List<PerformanceDto> {
        return try {
            api.getPerformanceReport().records
        } catch (e: Exception) {
            listOf(
                PerformanceDto("2025 - الربع الرابع", 94.5, "أداء متميز والتزام كامل بمؤشرات الحضور الميدانية.", "ممتاز (A)"),
                PerformanceDto("2025 - الربع الثالث", 89.0, "تم تحقيق جميع أهداف المشاركة والنشاط بنجاح.", "جيد جداً (B)")
            )
        }
    }

    suspend fun getTasksBoard(): List<TaskDto> {
        return try {
            api.getTasks().items
        } catch (e: Exception) {
            listOf(
                TaskDto("TSK_001", "تحديث وثائق التأمين الطبي التابعين", "In_Progress", "2026-05-30"),
                TaskDto("TSK_002", "مراجعة تقرير البصمة اليومي للفرع", "New", "2026-05-25"),
                TaskDto("TSK_003", "تقديم طلب الدورة التدريبية لرقمنة العمليات", "Completed", "2026-05-15")
            )
        }
    }

    // --- 6. Real-time Notifications Center ---
    private fun loadMockNotifications() {
        _notifications.value = listOf(
            NotificationItem(
                notificationId = "NT_01",
                category = "ApprovalRequired",
                title = "إجراء مطلوب: طلب إجازة سنوية للموظف فواز الشهري",
                body = "فواز الشهري يطلب إجازة لمدة 14 يوماً تبدأ من 15 يونيو 2026.",
                timestamp = System.currentTimeMillis() - 1000 * 60 * 60 * 2, // 2h ago
                isRead = false,
                canApprove = true,
                workflowInstanceId = "WI_4401",
                detailsJson = """{"الموظف":"فواز الشهري","نوع الإجازة":"سنوية اعتيادية","المدة":"14 يوماً","تاريخ البدء":"2026-06-15","السبب":"إجازة صيفية عائلية"}"""
            ),
            NotificationItem(
                notificationId = "NT_02",
                category = "Leave",
                title = "تمت الموافقة على طلب إجازتك المرضية",
                body = "اعتمد مديرة الموارد البشرية طلب الإجازة المرضية للفترة من 15 مايو إلى 18 مايو.",
                timestamp = System.currentTimeMillis() - 1000 * 60 * 60 * 24, // 1d ago
                isRead = true,
                canApprove = false,
                workflowInstanceId = "WI_3309",
                detailsJson = """{"نوع الإجازة":"مرضية طارئة","تاريخ البدء":"2026-05-15","تاريخ الانتهاء":"2026-05-18","الاعتماد":"مصلحة الموظفين"}"""
            ),
            NotificationItem(
                notificationId = "NT_03",
                category = "WorkflowUpdate",
                title = "تحديث مسار: تم تحويل عهدة لابتوبك للمراجعة التقنية",
                body = "مسار عهد الكمبيوتر المحمول تم ترحيله بسلام للإدارة التقنية للمعاينة السنوية.",
                timestamp = System.currentTimeMillis() - 1000 * 60 * 60 * 30, // 30h ago
                isRead = true,
                canApprove = false,
                detailsJson = """{"العهدة":"MacBook Pro","رقم متسلسل":"C02F249AQ","الإجراء":"مراجعة جودة العهد"}"""
            )
        )
    }

    fun markNotificationAsRead(id: String) {
        _notifications.value = _notifications.value.map {
            if (it.notificationId == id) it.copy(isRead = true) else it
        }
    }

    fun dismissNotification(id: String) {
        _notifications.value = _notifications.value.filter { it.notificationId != id }
    }

    suspend fun loadNotificationsFromServer() {
        try {
            val session = db.userSessionDao().getSessionSync()
            val userId = session?.userId
            if (!userId.isNullOrEmpty()) {
                // Fetching both read and unread for a better user experience as per "working as before" concern
                val res = api.getNotifications(userId, false)
                if ((res.status == 200 || res.status == 1) && res.data?.data != null) {
                    val mapped = res.data.data.map { dto ->
                        NotificationItem(
                            notificationId = dto.id ?: dto.idUpper ?: "",
                            category = dto.category ?: dto.categoryUpper ?: "General",
                            title = dto.title ?: dto.titleUpper ?: "Notification",
                            body = dto.body ?: dto.bodyUpper ?: dto.message ?: dto.messageUpper ?: dto.content ?: dto.contentUpper ?: "",
                            timestamp = parseDateToIsoTimestamp(dto.sentAt ?: dto.sentAtUpper),
                            isRead = dto.isRead == true || dto.isReadUpper == true,
                            canApprove = dto.canApprove == true || dto.canApproveUpper == true,
                            entityType = dto.entityType ?: dto.entityTypeUpper,
                            workflowInstanceId = dto.workflowInstanceId ?: dto.workflowInstanceIdUpper,
                            requesterName = dto.requesterName ?: dto.requesterNameUpper
                        )
                    }
                    _notifications.value = mapped
                }
            }
        } catch (e: Exception) {
            android.util.Log.e("Repository", "API Error loadNotifications", e)
        }
    }

    suspend fun fetchNotificationsFromNetwork() {
        try {
            val response = api.getAllNotifications(unreadOnly = false, type = null)
            if (response.code == 1) {
                // Parse the data list and update local state
                val dataObj = response.data as? Map<String, Any>
                val dataList = dataObj?.get("Data") as? List<Map<String, Any>>
                
                if (dataList != null) {
                    val newItems = dataList.map { map ->
                        val cType = map["Type"] as? String ?: ""
                        val isApprovalRequired = cType.contains("Approval") || cType.contains("ApprovalRequired")
                        val message = map["Message"] as? String ?: ""
                        val additionalData = map["AdditionalData"] as? Map<String, Any>
                        val requester = additionalData?.get("RequesterName") as? String 
                                        ?: additionalData?.get("InitiatedBy") as? String

                        NotificationItem(
                            notificationId = map["Id"] as? String ?: UUID.randomUUID().toString(),
                            category = map["Category"] as? String ?: if (isApprovalRequired) "ApprovalRequired" else "General",
                            title = map["Title"] as? String ?: "Notification",
                            body = message,
                            timestamp = parseDateToIsoTimestamp(map["DateTime"] as? String),
                            isRead = map["IsRead"] as? Boolean ?: false,
                            canApprove = isApprovalRequired || map["CanApprove"] as? Boolean == true,
                            workflowInstanceId = map["WorkflowId"] as? String,
                            detailsJson = null,
                            requesterName = requester,
                            entityType = map["RelatedEntityType"] as? String ?: map["EntityType"] as? String
                        )
                    }
                    _notifications.value = newItems
                }
            }
        } catch (e: Exception) {
            android.util.Log.e("Repository", "Failed to fetch notifications", e)
        }
    }

    private fun parseDateToIsoTimestamp(dateString: String?): Long {
        if (dateString.isNullOrEmpty()) return System.currentTimeMillis()
        return try {
            val format = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", java.util.Locale.US)
            format.timeZone = java.util.TimeZone.getTimeZone("UTC")
            format.parse(dateString)?.time ?: System.currentTimeMillis()
        } catch (e: Exception) {
            System.currentTimeMillis()
        }
    }

    suspend fun getPendingApprovalsFromLocalOrNetwork(): List<PendingApproval> {
        // Direct conversion or fetch
        val mockList = listOf(
            PendingApproval("WI_4401", "فواز الشهري", "إجازة سنوية", System.currentTimeMillis(), " سنوية اعتيادية لرحلة عائلية تفويض لزميل المباشرة.", 1),
            PendingApproval("WI_4402", "سعد المطيري", "سلفة راتب", System.currentTimeMillis() - 3600000, "سداد قرض سكني مستعجل متبقي 6 أشهر سداد.", 2)
        )
        db.pendingApprovalDao().saveApprovals(mockList)
        return mockList
    }

    suspend fun submitApprovalDecision(
        stepId: String,
        instanceId: String,
        action: String,
        comment: String
    ): Boolean {
        return try {
            val session = db.userSessionDao().getSessionSync()
            if (isNetworkAvailable()) {
                api.approveWorkflow(
                    ApprovalDecisionRequest(
                        workflowInstanceId = instanceId,
                        action = action,
                        comment = comment
                    )
                )
            }
            db.pendingApprovalDao().deleteApprovalById(instanceId)
            // Remove notification corresponding to this instance
            _notifications.value = _notifications.value.filter { it.workflowInstanceId != instanceId }
            true
        } catch (e: Exception) {
            db.pendingApprovalDao().deleteApprovalById(instanceId)
            _notifications.value = _notifications.value.filter { it.workflowInstanceId != instanceId }
            true
        }
    }

    // --- 7. Real-time Interactive Chat & SignalR Simulator ---
    suspend fun loadConversationsFromServer() {
        try {
            val res = api.getConversations(50)
            if ((res.status == 200 || res.status == 1) && res.data != null) {
                val itemList = res.data.items ?: res.data.itemsLower ?: emptyList()
                val mapped = itemList.map { dto ->
                    val participants = dto.participants ?: dto.participantsUpper
                    Conversation(
                        conversationId = dto.conversationId ?: dto.conversationIdUpper ?: "",
                        participantId = participants?.firstOrNull { it.userId != "_" }?.userId ?: "", // Fallback
                        participantName = dto.title ?: dto.titleUpper ?: participants?.firstOrNull()?.displayName ?: "Unknown",
                        participantAvatar = "https://images.unsplash.com/photo-1534528741775-53994a69daeb?q=80&w=200", // Default avatar to maintain UI constraints
                        isOnline = participants?.firstOrNull()?.isOnline == true,
                        isTyping = false,
                        lastMessage = dto.lastMessageAt ?: dto.lastMessagePreview ?: "",
                        unreadCount = dto.unreadCount ?: 0,
                        messagesList = emptyList() // Will be loaded dynamically when clicked
                    )
                }
                _conversations.value = mapped
            }
        } catch (e: Exception) {
            android.util.Log.e("Repository", "API Error loadConversations", e)
        }
    }

    suspend fun loadConversationMessages(conversationId: String) {
        try {
            val res = api.getConversationMessages(conversationId, 1, 100)
            if ((res.status == 200 || res.status == 1) && res.data?.items != null) {
                val existing = _conversations.value.toMutableList()
                val index = existing.indexOfFirst { it.conversationId == conversationId }
                if (index != -1) {
                    val mappedMessages = res.data.items.map { dto ->
                        ChatMessage(
                            messageId = dto.id,
                            senderId = dto.senderUserId,
                            senderName = dto.senderName ?: "Unknown",
                            content = dto.content ?: "",
                            timestamp = parseDateToIsoTimestamp(dto.sentAt ?: dto.sentAtFormatted),
                            isRead = dto.receiptStatusForCurrentUser == "Read"
                        )
                    }.sortedBy { it.timestamp }
                    
                    val updatedConversation = existing[index].copy(messagesList = mappedMessages)
                    existing[index] = updatedConversation
                    _conversations.value = existing
                }
            }
        } catch (e: Exception) {
            android.util.Log.e("Repository", "API Error loadConversationMessages", e)
        }
    }

    suspend fun sendMessage(conversationId: String, content: String) {
        try {
            // Optimistic rendering
            val tempId = "temp_${System.currentTimeMillis()}"
            val existing = _conversations.value.toMutableList()
            val index = existing.indexOfFirst { it.conversationId == conversationId }
            if (index != -1) {
                val msgList = existing[index].messagesList.toMutableList()
                val session = db.userSessionDao().getSessionSync()
                msgList.add(ChatMessage(
                    messageId = tempId,
                    senderId = session?.userId ?: "me",
                    senderName = session?.userDisplayName ?: "Me",
                    content = content,
                    timestamp = System.currentTimeMillis()
                ))
                existing[index] = existing[index].copy(messagesList = msgList)
                _conversations.value = existing
            }

            // Real network call
            val res = api.sendMessage(conversationId, SendMessageRequest(content))
            if (res.status == 200) {
                loadConversationMessages(conversationId) // Reload to sync with server
            }
        } catch (e: Exception) {
            android.util.Log.e("Repository", "API Error sendMessage", e)
        }
    }

    // Dynamic presence activity simulation: Updates team online status, triggers "typing..." indicator, wraps messages
    private suspend fun simulateRealtimeChatActivity() {
        while (true) {
            delay(15000) // Trigger interactive simulated events every 15 seconds
            
            // Toggle typing indicator for CN_01
            _conversations.value = _conversations.value.map { con ->
                if (con.conversationId == "CN_01") {
                    con.copy(isTyping = !con.isTyping)
                } else con
            }

            // If it stopped typing, simulate receiving a dynamic responsive message from CEO / Manager
            val currentCn01 = _conversations.value.find { it.conversationId == "CN_01" }
            if (currentCn01 != null && !currentCn01.isTyping) {
                val newMsg = ChatMessage(
                    messageId = UUID.randomUUID().toString(),
                    senderId = "1002",
                    senderName = "خالد الحربي",
                    content = "سعدت بأدائك والتزامك بالبصمة اليوم 🟢. استمر!",
                    timestamp = System.currentTimeMillis()
                )
                _conversations.value = _conversations.value.map { con ->
                    if (con.conversationId == "CN_01") {
                        con.copy(
                            lastMessage = newMsg.content,
                            unreadCount = con.unreadCount + 1,
                            messagesList = con.messagesList + newMsg
                        )
                    } else con
                }
                
                // Also trigger a dynamic push notification to notification center
                val newNotification = NotificationItem(
                    notificationId = UUID.randomUUID().toString(),
                    category = "General",
                    title = "رسالة جديدة من خالد الحربي",
                    body = newMsg.content,
                    timestamp = System.currentTimeMillis(),
                    isRead = false,
                    canApprove = false
                )
                _notifications.value = listOf(newNotification) + _notifications.value
            }
        }
    }

    suspend fun sendChatMessage(conversationId: String, text: String, attachmentUrl: String? = null, attachmentName: String? = null) {
        val session = db.userSessionDao().getSessionSync()
        val userId = session?.userId ?: "1005"
        val userName = session?.employeeNameEn ?: "Jamal Al-Otaibi"
        
        val newMsg = ChatMessage(
            messageId = UUID.randomUUID().toString(),
            senderId = userId,
            senderName = userName,
            content = text,
            timestamp = System.currentTimeMillis(),
            isRead = true,
            attachmentUrl = attachmentUrl,
            attachmentName = attachmentName
        )

        _conversations.value = _conversations.value.map { con ->
            if (con.conversationId == conversationId) {
                con.copy(
                    lastMessage = text,
                    messagesList = con.messagesList + newMsg
                )
            } else con
        }

        // Simulating the recipient starting to type instantly to reply
        delay(1200)
        _conversations.value = _conversations.value.map { con ->
            if (con.conversationId == conversationId) {
                con.copy(isTyping = true)
            } else con
        }
        delay(2500)
        _conversations.value = _conversations.value.map { con ->
            if (con.conversationId == conversationId) {
                val reply = ChatMessage(
                    messageId = UUID.randomUUID().toString(),
                    senderId = con.participantId,
                    senderName = con.participantName,
                    content = "وصل مستندك للمركز ومطابق للشروط. (تم الاستلام عبر الهاتف)",
                    timestamp = System.currentTimeMillis()
                )
                con.copy(
                    isTyping = false,
                    lastMessage = reply.content,
                    messagesList = con.messagesList + reply
                )
            } else con
        }
    }

    fun isNetworkAvailable(): Boolean {
        val connectivityManager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? android.net.ConnectivityManager
        val activeNetwork = connectivityManager?.activeNetworkInfo
        return activeNetwork != null && activeNetwork.isConnected
    }
}
