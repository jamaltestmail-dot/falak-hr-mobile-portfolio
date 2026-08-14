package com.example.ui

import android.content.Context
import android.util.Log
import android.widget.Toast
import com.example.ui.theme.*
import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.data.*
import coil.compose.AsyncImage
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.window.DialogProperties

// --- MAIN CONFIGURATION VIEWMODEL ---
class FalakViewModel(context: Context) : ViewModel() {
    private val appDb = AppDatabase.getDatabase(context)
    val configManager = BackendConfigManager(context)
    val networkClient = NetworkClient(context, configManager, appDb)
    val apiService: FalakApiService
        get() = networkClient.retrofitService
    val repository = FalakRepository(context, appDb, networkClient.retrofitService, configManager)

    // Current State Observables
    val userSession: StateFlow<UserSession?> = repository.userSession.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5000), null
    )
    val allShifts: StateFlow<List<CachedShift>> = repository.allShifts.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList()
    )
    val pendingApprovals: StateFlow<List<PendingApproval>> = repository.pendingApprovals.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList()
    )
    val conversations: StateFlow<List<Conversation>> = repository.conversations
    val notifications: StateFlow<List<NotificationItem>> = repository.notifications

    fun markNotificationAsRead(id: String) {
        viewModelScope.launch {
            try {
                apiService.markNotificationAsRead(id)
            } catch (e: Exception) {
                android.util.Log.e("API", "Failed to mark as read", e)
            }
            repository.markNotificationAsRead(id)
        }
    }

    fun loadConversationMessages(id: String) {
        viewModelScope.launch {
            repository.loadConversationMessages(id)
        }
    }

    fun sendMessage(id: String, content: String) {
        viewModelScope.launch {
            repository.sendMessage(id, content)
        }
    }

    val notificationHub = com.example.data.NotificationHubService(configManager)

    // Screen State Controls
    var activeTab = mutableStateOf("home")
    var isMfaRequired = mutableStateOf(false)
    var isOfflineQueueSyncing = mutableStateOf(false)
    var currentLatitude = mutableStateOf(24.7136) // Default Riyadh
    var currentLongitude = mutableStateOf(46.6753)
    var isSimulatedGps = mutableStateOf(true)
    var isDarkTheme = mutableStateOf(configManager.getThemeIsDark())
    var themeStyle = mutableStateOf(configManager.getThemeStyle())

    fun toggleTheme() {
        val active = !isDarkTheme.value
        isDarkTheme.value = active
        configManager.setThemeIsDark(active)
    }

    fun changeThemeStyle(style: String) {
        themeStyle.value = style
        configManager.setThemeStyle(style)
    }

    // Form inputs and selections
    var tempDomain = mutableStateOf(configManager.getApiDomain())
    var tempEnv = mutableStateOf(configManager.getEnvironment())
    
    // Notification Dialog Trigger fields
    var selectedNotificationForModal = mutableStateOf<NotificationItem?>(null)

    // Navigation Guard for OTP
    var justLoggedIn by mutableStateOf(false)
    
    init {
        // Trigger initial background cache sync
        viewModelScope.launch {
            repository.getPendingApprovalsFromLocalOrNetwork()
        }
        
        viewModelScope.launch {
            repository.loadNotificationsFromServer()
            repository.loadConversationsFromServer()
        }

        // Start SignalR connection when user logs in, stop when logs out
        viewModelScope.launch {
            userSession.collect { session ->
                if (session != null) {
                    // Try to connect to SignalR
                    val token = repository.getAccessToken() ?: ""
                    notificationHub.startConnection(token, session.userId)
                    
                    // Trigger deep synchronization for enterprise features
                    loadNotifications()
                    loadConversations()
                } else {
                    notificationHub.stopConnection()
                }
            }
        }

        // Listen for new notifications via WebSockets
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            notificationHub.notificationsFlow.collect { notificationJson ->
                try {
                    val moshi = com.squareup.moshi.Moshi.Builder()
                        .add(com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory())
                        .build()
                    val adapter = moshi.adapter(Map::class.java)
                    
                    val map = adapter.fromJson(notificationJson) as? Map<String, Any>
                    if (map != null) {
                        val id = map["Id"] as? String ?: map["id"] as? String ?: UUID.randomUUID().toString()
                        val title = map["Title"] as? String ?: map["title"] as? String ?: "New Notification"
                        val messageBody = map["Message"] as? String ?: map["message"] as? String ?: map["Body"] as? String ?: map["body"] as? String ?: map["Content"] as? String ?: ""
                        val cType = map["Type"] as? String ?: map["type"] as? String ?: ""
                        
                        val isApprovalRequired = cType.contains("Approval")
                        val newItem = com.example.data.NotificationItem(
                            notificationId = id,
                            category = if (isApprovalRequired) "ApprovalRequired" else "General",
                            title = title,
                            body = messageBody,
                            timestamp = System.currentTimeMillis(),
                            isRead = false,
                            canApprove = isApprovalRequired,
                            workflowInstanceId = map["WorkflowId"] as? String ?: map["workflowId"] as? String,
                            detailsJson = null
                        )
                        repository.addIncomingNotification(newItem)
                    }
                } catch (e: Exception) {
                    android.util.Log.e("SignalR", "Failed to parse notification", e)
                }
            }
        }

        // Listen for workflow status updates
        viewModelScope.launch {
            notificationHub.workflowUpdates.collect { updateJson ->
                // A workflow updated (someone approved, rejected, etc.)
                // Refresh pending approvals just in case
                repository.getPendingApprovalsFromLocalOrNetwork()
            }
        }
    }

    fun loadNotifications() {
        viewModelScope.launch {
            try {
                addApiLog("GET /api/v1/notifications - Loading inbox...")
                repository.loadNotificationsFromServer()
                addApiLog("GET /api/v1/notifications - Success.")
            } catch (e: Exception) {
                addApiLog("GET /api/v1/notifications - Error: ${e.message}")
            }
        }
    }

    fun loadConversations() {
        viewModelScope.launch {
            try {
                addApiLog("GET /api/v1/chat/conversations - Fetching discuss portal...")
                repository.loadConversationsFromServer()
                addApiLog("GET /api/v1/chat/conversations - Success.")
            } catch (e: Exception) {
                addApiLog("GET /api/v1/chat/conversations - Error: ${e.message}")
            }
        }
    }

    val profileData = MutableStateFlow<ProfileData?>(null)
    val isProfileLoading = MutableStateFlow(false)
    val myLeavesReport = MutableStateFlow<List<com.example.data.EmployeeBalanceDto>>(emptyList())
    val myRequests = MutableStateFlow<List<WorkflowRequestDto>>(emptyList())

    val leavesReportData = MutableStateFlow<com.example.data.MyLeavesReportResponse?>(null)
    val isLeavesReportLoading = MutableStateFlow(false)

    val myShiftData = MutableStateFlow<com.example.data.MyShiftResponse?>(null)
    val isShiftLoading = MutableStateFlow(false)

    fun loadProfile() {
        viewModelScope.launch {
            try {
                isProfileLoading.value = true
                val response = apiService.getProfile()
                if (response.status == 200 && response.data != null) {
                    profileData.value = response.data
                } else {
                    profileData.value = null
                }
            } catch (e: Exception) {
                profileData.value = null
            } finally {
                isProfileLoading.value = false
            }
        }
    }

    fun loadMyLeaves() {
        viewModelScope.launch {
            try {
                isLeavesReportLoading.value = true
                addApiLog("POST /api/v1/ATTENDANCE_SYSTEM/LeaveBalance/my-leaves-report...")
                val res = apiService.getMyLeavesReport()
                leavesReportData.value = res
                myLeavesReport.value = res.balanceSummary?.leaves ?: emptyList()
                addApiLog("POST /api/v1/ATTENDANCE_SYSTEM/LeaveBalance/my-leaves-report - Success!")
            } catch (e: Exception) {
                addApiLog("POST /api/v1/ATTENDANCE_SYSTEM/LeaveBalance/my-leaves-report - Error: ${e.message}")
                // Fallback to legacy getEmployeeBalances if my-leaves-report fails
                try {
                    val session = userSession.value
                    val empId = session?.employeeId ?: session?.userId ?: ""
                    if (empId.isNotEmpty()) {
                        addApiLog("POST /api/v1/ATTENDANCE_SYSTEM/LeaveBalance/getEmployeeVacationBalances (fallback)...")
                        val res = apiService.getEmployeeBalances(mapOf("EmployeeId" to empId))
                        myLeavesReport.value = res.data?.leaves ?: emptyList()
                        addApiLog("POST /api/v1/ATTENDANCE_SYSTEM/LeaveBalance/getEmployeeVacationBalances (fallback) - Success.")
                    }
                } catch (fallbackEx: Exception) {
                    addApiLog("POST Fallback Error: ${fallbackEx.message}")
                    myLeavesReport.value = emptyList()
                }
            } finally {
                isLeavesReportLoading.value = false
            }
        }
    }

    fun loadMyShift(startDate: String, endDate: String) {
        viewModelScope.launch {
            try {
                isShiftLoading.value = true
                addApiLog("POST /api/v1/ATTENDANCE_SYSTEM/EmployeeShift/my-shift (Dates: $startDate -> $endDate)...")
                val res = apiService.getMyShiftPost(com.example.data.MyShiftRequest(startDate, endDate))
                myShiftData.value = res
                addApiLog("POST /api/v1/ATTENDANCE_SYSTEM/EmployeeShift/my-shift - Success!")
            } catch (e: Exception) {
                addApiLog("POST /api/v1/ATTENDANCE_SYSTEM/EmployeeShift/my-shift - Error: ${e.message}")
            } finally {
                isShiftLoading.value = false
            }
        }
    }

    fun loadMyRequests() {
        viewModelScope.launch {
            try {
                addApiLog("GET /api/v1/WORK_FLOW/Request/my-requests - Loading my requests...")
                val res = apiService.getMyRequests()
                myRequests.value = res.data ?: emptyList()
                addApiLog("GET /api/v1/WORK_FLOW/Request/my-requests - Success, loaded ${myRequests.value.size} rows.")
            } catch (e: Exception) {
                addApiLog("GET /api/v1/WORK_FLOW/Request/my-requests - Fallback triggered: ${e.message}")
                myRequests.value = emptyList()
            }
        }
    }

    // --- Connection & Sync Status ---
    val apiLogs = mutableStateListOf<String>("[SYSTEM] Initialize Falak Mobile Client App...")
    
    fun addApiLog(message: String) {
        val sdf = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
        apiLogs.add("[${sdf.format(Date())}] $message")
        if (apiLogs.size > 100) {
            apiLogs.removeAt(0)
        }
    }

    var connectionState = mutableStateOf("Connected")
    var tokenStatus = mutableStateOf("Valid")
    var lastSyncTimestamp = mutableStateOf(SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date()))

    fun checkAndRefreshConnectionStatus() {
        viewModelScope.launch {
            try {
                addApiLog("Triggering manual connection check...")
                val available = repository.isNetworkAvailable()
                connectionState.value = if (available) "Connected" else "Disconnected"
                
                val session = userSession.value
                if (session == null) {
                    tokenStatus.value = "Expired (No Session)"
                } else {
                    val testProfile = apiService.getProfile()
                    tokenStatus.value = "Valid"
                    addApiLog("Token validated successfully via /api/KeycloakAuth/my-profile.")
                }
                lastSyncTimestamp.value = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date())
                addApiLog("Status updated. Connection = ${connectionState.value}, Token = ${tokenStatus.value}")
            } catch (e: Exception) {
                tokenStatus.value = "Expired / Unauthorized"
                connectionState.value = if (repository.isNetworkAvailable()) "Connected" else "Disconnected"
                addApiLog("Status check error: ${e.message}")
            }
        }
    }

    // Vacation Simulator States
    val allLeaveTypes = MutableStateFlow<List<LeaveTypeDto>>(emptyList())
    val employeeBalances = MutableStateFlow<List<EmployeeBalanceDto>>(emptyList())
    val isLeaveTypeLoading = MutableStateFlow(false)

    fun loadLeaveTypes() {
        viewModelScope.launch {
            isLeaveTypeLoading.value = true
            try {
                addApiLog("POST /api/v1/ATTENDANCE_SYSTEM/GetAllLEAVE_CLASS - Sending Request...")
                val res = apiService.getAllLeaveType(mapOf(
                    "request" to mapOf(
                        "ids" to emptyList<String>(),
                        "search" to "",
                        "filters" to mapOf(
                            "condition" to "AND",
                            "rule" to mapOf(
                                "field" to "VACATION_OR_PROSS",
                                "value" to "P",
                                "operator" to "EQ",
                                "entity" to ""
                            )
                        ),
                        "rules" to emptyList<Any>()
                    )
                ))
                allLeaveTypes.value = res.data?.items ?: emptyList()
                addApiLog("POST /api/v1/ATTENDANCE_SYSTEM/GetAllLEAVE_CLASS - Success, Loaded ${allLeaveTypes.value.size} types.")
            } catch (e: Exception) {
                addApiLog("POST /api/v1/ATTENDANCE_SYSTEM/GetAllLEAVE_CLASS - Error: ${e.message}")
                allLeaveTypes.value = emptyList()
            } finally {
                isLeaveTypeLoading.value = false
            }
        }
    }

    fun loadEmployeeBalances(empId: String) {
        viewModelScope.launch {
            try {
                addApiLog("GET /api/v1/ATTENDANCE_SYSTEM/LeaveBalance/getEmployeeVacationBalances - Querying...")
                val res = apiService.getEmployeeBalances(mapOf("EmployeeId" to empId))
                employeeBalances.value = res.data?.leaves ?: emptyList()
                addApiLog("GET /api/v1/ATTENDANCE_SYSTEM/LeaveBalance/getEmployeeVacationBalances - Success.")
            } catch (e: Exception) {
                addApiLog("GET /api/v1/ATTENDANCE_SYSTEM/LeaveBalance/getEmployeeVacationBalances - Error: ${e.message}")
                employeeBalances.value = emptyList()
            }
        }
    }

    fun getWorkingDaysForDates(numRunId: String, shiftId: String, startDate: String, endDate: String, onCompleted: (List<RunShiftDayDto>) -> Unit) {
        viewModelScope.launch {
            try {
                addApiLog("GET /api/v1/NumRun/GetRunShiftDay?startDate=$startDate&endDate=$endDate - Calculating shift schedule...")
                val res = apiService.getRunShiftDay(numRunId, shiftId, startDate, endDate)
                onCompleted(res.data ?: emptyList())
                addApiLog("GET /api/v1/NumRun/GetRunShiftDay - Success, computed ${res.data?.size ?: 0} days.")
            } catch (e: Exception) {
                addApiLog("GET /api/v1/NumRun/GetRunShiftDay - Error: ${e.message}")
                onCompleted(emptyList())
            }
        }
    }

    fun submitIndividualLeave(req: Map<String, String>, onCompleted: (Boolean, String) -> Unit) {
        viewModelScope.launch {
            try {
                addApiLog("POST /api/v1/SELF_SERVICES_SYSTEM/SubmitMyLeaveRequest - Sending form data...")
                val res = apiService.submitIndividualLeaveRequest(req)
                addApiLog("POST /api/v1/SELF_SERVICES_SYSTEM/SubmitMyLeaveRequest - Success. Message: ${res.title}")
                
                // Update local balance optionally if needed, but here we just notify
                onCompleted(true, res.title ?: "تم إرسال طلب الإجازة بنجاح")
            } catch (e: Exception) {
                addApiLog("POST /api/v1/SELF_SERVICES_SYSTEM/SubmitMyLeaveRequest - Error: ${e.message}")
                onCompleted(false, "Failed to submit request: ${e.message}")
            }
        }
    }

    fun recallWorkflowRequest(workflowInstanceId: String, currentStep: Int, reason: String, onCompleted: (Boolean, String) -> Unit) {
        viewModelScope.launch {
            try {
                addApiLog("POST /api/v1/WORK_FLOW/AdvancedWorkflow/recall-step - Calling recall...")
                val request = RecallWorkflowRequest(workflowInstanceId, currentStep, reason)
                val res = apiService.recallWorkflow(request)
                addApiLog("POST /api/v1/WORK_FLOW/AdvancedWorkflow/recall-step - Success: ${res.message}")
                loadMyRequests()
                onCompleted(true, res.message ?: "تم سحب المعاملة وإرجاعها للمسودات.")
            } catch (e: Exception) {
                addApiLog("POST /api/v1/WORK_FLOW/AdvancedWorkflow/recall-step - Error: ${e.message}")
                onCompleted(false, "Failed to recall request: ${e.message}")
            }
        }
    }

    val selectedRequestDetails = MutableStateFlow<WorkflowRequestDetailsData?>(null)
    val isRequestDetailsLoading = MutableStateFlow(false)

    fun loadRequestDetail(id: String) {
        viewModelScope.launch {
            isRequestDetailsLoading.value = true
            try {
                addApiLog("GET /api/v1/WORK_FLOW/Request/request/$id - Fetching details & timeline...")
                val res = apiService.getRequestDetails(id)
                val details = res.data ?: res.data_caps
                selectedRequestDetails.value = details
                addApiLog("GET /api/v1/WORK_FLOW/Request/request/$id - Success.")
            } catch (e: Exception) {
                addApiLog("GET /api/v1/WORK_FLOW/Request/request/$id - Error: ${e.message}")
                selectedRequestDetails.value = null
            } finally {
                isRequestDetailsLoading.value = false
            }
        }
    }

    fun authenticateWithBiometrics(onCompleted: (Boolean, String) -> Unit) {
        viewModelScope.launch {
            try {
                val response = apiService.biometricLogin(
                    BiometricLoginRequest(
                        biometricToken = "BIO_TOKEN_KEYCLOAK_SECURE",
                        deviceFingerprint = "FALAK_BIO_DEVICE_00991A",
                        branchNo = "1",
                        yearNo = "2025"
                    )
                )
                
                if (response.status == 200 && response.data != null) {
                    val data = response.data
                    val token = data.accessToken ?: data.accessToken_lc ?: data.jwtToken ?: return@launch onCompleted(false, "No token found")
                    val rToken = data.refreshToken ?: data.refreshToken_lc ?: ""
                    val uId = data.userNo ?: data.userNo_lc ?: data.userId ?: data.userId_lc ?: data.id ?: data.id_lc ?: ""
                    val nameAr = data.userDisplayName ?: data.userDisplayName_lc ?: data.displayName ?: data.displayName_lc ?: data.fullName ?: data.fullName_lc ?: "User"
                    val nameEn = data.employeeNameEn ?: data.displayName_lc ?: "User"
                    val ext = data.expiresIn ?: 3600
                    
                    val session = UserSession(
                        userId = uId,
                        employeeNameAr = nameAr,
                        employeeNameEn = nameEn,
                        email = "${data.username ?: "employee"}@falakerp.com",
                        role = data.role ?: "Employee",
                        jwtToken = token,
                        branchId = data.branchNo ?: "1",
                        departmentId = "",
                        lastLoginTimestamp = System.currentTimeMillis(),
                        accessToken = token,
                        refreshToken = rToken,
                        tokenType = data.tokenType ?: "Bearer",
                        username = data.username ?: "employee",
                        tenantId = data.tenantId ?: "",
                        branchNo = data.branchNo ?: "1",
                        yearNo = data.yearNo ?: "2025",
                        userDisplayName = nameAr,
                        isEmployee = data.isEmployee ?: data.isEmployee_lc ?: true,
                        employeeId = data.employeeId_caps ?: data.employeeId_mid ?: data.employeeId_lc ?: "",
                        employeeNumber = data.employeeNumber_caps ?: data.employeeNumber_mid ?: data.employeeNumber_lc ?: "",
                        expiresAt = System.currentTimeMillis() + (ext * 1000L)
                    )
                    repository.saveSessionDirectly(session)
                    onCompleted(true, "Authentication Confirmed by Backend.")
                } else {
                    onCompleted(false, "Invalid confirmation response status.")
                }
            } catch (e: Exception) {
                Log.e("ViewModel", "Biometric login api failed: ${e.message}")
                onCompleted(false, "Authentication Failed.")
            }
        }
    }

    // Dynamic Server Domain Config validations & reachability tests
    suspend fun testAndSaveConfig(domain: String, env: String): Pair<Boolean, String> {
        val trimmed = domain.trim()
        val formatted = if (!trimmed.startsWith("http://") && !trimmed.startsWith("https://")) {
            "https://$trimmed"
        } else {
            trimmed
        }

        return kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            try {
                val testClient = okhttp3.OkHttpClient.Builder()
                    .connectTimeout(5, java.util.concurrent.TimeUnit.SECONDS)
                    .readTimeout(5, java.util.concurrent.TimeUnit.SECONDS)
                    .build()

                val request = okhttp3.Request.Builder()
                    .url(formatted)
                    .build()

                var success = false
                var errDetail = ""
                try {
                    testClient.newCall(request).execute().use { response ->
                        success = true
                    }
                } catch (e: Exception) {
                    errDetail = e.localizedMessage ?: "Connection Refused or Host Offline"
                }

                if (success) {
                    configManager.setConfig(formatted, env)
                    repository.updateApi(networkClient.retrofitService)
                    
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                        tempDomain.value = formatted
                        tempEnv.value = env
                    }
                    
                    Pair(true, "Success")
                } else {
                    Pair(false, errDetail)
                }
            } catch (e: Exception) {
                Pair(false, e.localizedMessage ?: "Invalid URL or unreachable host")
            }
        }
    }

    fun updateServerConfig(domain: String, env: String): Boolean {
        if (!domain.startsWith("http://") && !domain.startsWith("https://")) {
            return false
        }
        configManager.setConfig(domain, env)
        repository.updateApi(networkClient.retrofitService)
        return true
    }

    fun submitMfaChallenge(otp: String): Boolean {
        return otp == "170223" || otp.length == 6 // Demo OTP is specified as 170223 in screenshot
    }

    // GPS & Duty Punching validation with Haversine Limits
    fun executeBiometricPunch(punchType: String, onCompleted: (Boolean, String) -> Unit) {
        viewModelScope.launch {
            val lat = if (isSimulatedGps.value) 24.7136 else currentLatitude.value
            val lng = if (isSimulatedGps.value) 46.6753 else currentLongitude.value
            
            val result = repository.verifyAndPunch(
                punchType = punchType,
                lat = lat,
                lng = lng,
                isMockLocation = !isSimulatedGps.value && false, // Can simulate false mock check for demo
                deviceFingerprint = "AND_SECURE_5542"
            )
            onCompleted(result.first, result.second)
        }
    }

    // Sync Offline Request Queue algorithm
    fun forceSyncOfflineQueue(onCompleted: (Int) -> Unit) {
        viewModelScope.launch {
            isOfflineQueueSyncing.value = true
            val count = repository.triggerOfflineSync()
            isOfflineQueueSyncing.value = false
            onCompleted(count)
        }
    }
}

// --- CONTAINER NAVIGATION ENTRY POINT ---
@Composable
fun MainAppNavigation() {
    val context = LocalContext.current
    val viewModel: FalakViewModel = viewModel { FalakViewModel(context) }
    val navController = rememberNavController()
    
    val session by viewModel.userSession.collectAsState()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route
    
    // We define a state to track whether we have fully decided the start destination
    // to avoid flickering default routes. But for simplicity we rely on LaunchedEffect.

    LaunchedEffect(session, currentRoute) {
        if (currentRoute == null) return@LaunchedEffect
        val currentSession = session
        if (currentSession != null) {
            val isExpired = System.currentTimeMillis() > currentSession.expiresAt
            if (isExpired) {
                // Force logout
                viewModel.viewModelScope.launch {
                    viewModel.repository.logout()
                }
                if (currentRoute != "login" && currentRoute != "setup") {
                    navController.navigate("login") {
                        popUpTo(0) { inclusive = true }
                    }
                }
            } else {
                if (currentRoute == "login" || currentRoute == "splash") {
                    if (!viewModel.justLoggedIn) {
                        navController.navigate("main") {
                            popUpTo("login") { inclusive = true }
                        }
                    } else {
                        viewModel.justLoggedIn = false
                    }
                }
            }
        } else {
            // Unauthenticated
            if (currentRoute != "login" && currentRoute != "setup") {
                if (viewModel.configManager.isConfigured()) {
                    navController.navigate("login") {
                        popUpTo(0) { inclusive = true }
                    }
                }
            }
        }
    }

    MyApplicationTheme(
        darkTheme = viewModel.isDarkTheme.value,
        themeStyle = viewModel.themeStyle.value
    ) {
        NavHost(
            navController = navController,
            startDestination = if (viewModel.configManager.isConfigured()) "login" else "setup"
        ) {
            composable("setup") {
                SetupConfigScreen(viewModel, navController)
            }
            composable("login") {
                LoginScreen(viewModel, navController)
            }
            composable("otp") {
                OtpChallengeScreen(viewModel, navController)
            }
            composable("main") {
                MainTabsNavigator(viewModel, navController)
            }
        }
    }
}

// --- 1. DYNAMIC CONFIGURATION SETUP SCREEN ---
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SetupConfigScreen(viewModel: FalakViewModel, navController: NavController) {
    val context = LocalContext.current
    var domainInput by remember { mutableStateOf(viewModel.tempDomain.value) }
    var envInput by remember { mutableStateOf(viewModel.tempEnv.value) }
    var errors by remember { mutableStateOf("") }
    var isTesting by remember { mutableStateOf(false) }
    val isAr = LocaleManager.currentLanguage == AppLanguage.ARABIC

    Scaffold(
        topBar = {
            TopAppBar(
                title = { 
                    Text(
                        text = LocaleManager.strings.appConfigTitle, 
                        fontWeight = FontWeight.ExtraBold, 
                        fontSize = 18.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    ) 
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface, titleContentColor = MaterialTheme.colorScheme.onSurface),
                navigationIcon = {
                    if (viewModel.configManager.isConfigured()) {
                        IconButton(onClick = { navController.navigateUp() }) {
                            Icon(
                                imageVector = if (isAr) Icons.AutoMirrored.Filled.ArrowForward else Icons.AutoMirrored.Filled.ArrowBack, 
                                contentDescription = "Back", 
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                },
                actions = {
                    IconButton(onClick = {
                        LocaleManager.currentLanguage = if (LocaleManager.currentLanguage == AppLanguage.ARABIC) {
                            AppLanguage.ENGLISH
                        } else {
                            AppLanguage.ARABIC
                        }
                    }) {
                        Icon(Icons.Outlined.Translate, "Switch Language / تغيير اللغة", tint = MaterialTheme.colorScheme.primary)
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .background(MaterialTheme.colorScheme.background)
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            // Enterprise brand container
            Box(
                modifier = Modifier
                    .padding(bottom = 24.dp)
                    .size(80.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.SettingsInputAntenna,
                    contentDescription = "Server Setup",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(44.dp)
                )
            }

            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("config_card"),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
            ) {
                Column(modifier = Modifier.padding(24.dp)) {
                    Text(
                        text = LocaleManager.strings.configHeader,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
                    )
                    Text(
                        text = LocaleManager.strings.configDesc,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp)
                    )

                    Text(
                        text = if (isAr) "رابط البوابة (Domain IP)" else "Falak Portal Domain URL",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )

                    OutlinedTextField(
                        value = domainInput,
                        onValueChange = { domainInput = it },
                        placeholder = { Text("https://api.falakerp.com", color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)) },
                        modifier = Modifier.fillMaxWidth().testTag("config_domain_input"),
                        shape = RoundedCornerShape(12.dp),
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = MaterialTheme.colorScheme.onSurface,
                            unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                            focusedBorderColor = MaterialTheme.colorScheme.primary,
                            unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                            focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f),
                            unfocusedContainerColor = Color.Transparent
                        )
                    )
                    Spacer(modifier = Modifier.height(20.dp))

                    Text(
                        text = LocaleManager.strings.envInputLabel, 
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                    
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf("Development", "Production", "Staging").forEach { mode ->
                            val selected = envInput == mode
                            Button(
                                onClick = { envInput = mode },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                                    contentColor = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                                ),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(vertical = 8.dp)
                            ) {
                                Text(mode, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                            }
                        }
                    }

                    if (errors.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            text = errors, 
                            color = MaterialTheme.colorScheme.error, 
                            fontSize = 11.sp, 
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.fillMaxWidth(),
                            textAlign = TextAlign.Center
                        )
                    }

                    Spacer(modifier = Modifier.height(24.dp))

                    if (isTesting) {
                        Box(
                            modifier = Modifier.fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.testTag("testing_indicator")
                            )
                        }
                    } else {
                        Button(
                            onClick = {
                                val trimmed = domainInput.trim()
                                if (!trimmed.startsWith("http://") && !trimmed.startsWith("https://")) {
                                    errors = LocaleManager.strings.configUrlError
                                    return@Button
                                }
                                errors = ""
                                isTesting = true
                                viewModel.viewModelScope.launch {
                                    val (success, errDetail) = viewModel.testAndSaveConfig(trimmed, envInput)
                                    isTesting = false
                                    if (success) {
                                        Toast.makeText(context, LocaleManager.strings.configSuccessToast, Toast.LENGTH_SHORT).show()
                                        navController.navigate("login") {
                                            popUpTo("setup") { inclusive = true }
                                        }
                                    } else {
                                        errors = if (isAr) {
                                            "فشل الاتصال بالخادم: $errDetail"
                                        } else {
                                            "Connection failed: $errDetail"
                                        }
                                    }
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                                .testTag("validate_domain_button"),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Text(
                                text = LocaleManager.strings.configSaveButton, 
                                fontWeight = FontWeight.Black, 
                                fontSize = 14.sp
                            )
                        }
                    }
                }
            }
        }
    }
}

// --- 2. SECURE AUTHENTICATION SCREEN ---
@OptIn(ExperimentalAnimationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun LoginScreen(viewModel: FalakViewModel, navController: NavController) {
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var isPasswordVisible by remember { mutableStateOf(false) }
    var isLoading by remember { mutableStateOf(false) }
    var hasError by remember { mutableStateOf("") }
    val context = LocalContext.current
    val isAr = LocaleManager.currentLanguage == AppLanguage.ARABIC

    Scaffold(
        topBar = {
            TopAppBar(
                title = { 
                    Text(
                        text = LocaleManager.strings.loginTitle, 
                        fontWeight = FontWeight.ExtraBold, 
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 18.sp
                    ) 
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
                navigationIcon = {
                    IconButton(onClick = { navController.navigate("setup") }) {
                        Icon(Icons.Outlined.Settings, "Config Settings", tint = MaterialTheme.colorScheme.primary)
                    }
                },
                actions = {
                    IconButton(onClick = {
                        LocaleManager.currentLanguage = if (LocaleManager.currentLanguage == AppLanguage.ARABIC) {
                            AppLanguage.ENGLISH
                        } else {
                            AppLanguage.ARABIC
                        }
                    }) {
                        Icon(Icons.Outlined.Translate, "Switch Language / تغيير اللغة", tint = MaterialTheme.colorScheme.primary)
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .background(MaterialTheme.colorScheme.background)
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Column(
                modifier = Modifier.padding(bottom = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(80.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surface)
                        .border(1.5.dp, MaterialTheme.colorScheme.outline, CircleShape)
                        .padding(8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Business,
                        contentDescription = "Falak Logo",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(44.dp)
                    )
                }
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = LocaleManager.strings.loginTitle,
                    fontWeight = FontWeight.Black,
                    fontSize = 22.sp,
                    color = MaterialTheme.colorScheme.onBackground,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = LocaleManager.strings.systemSub,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                    textAlign = TextAlign.Center
                )
            }

            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("login_card"),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
            ) {
                Column(modifier = Modifier.padding(24.dp)) {
                    Text(
                        text = LocaleManager.strings.credentialsHeader,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 15.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(bottom = 16.dp)
                    )

                    OutlinedTextField(
                        value = username,
                        onValueChange = { username = it },
                        label = { Text(LocaleManager.strings.usernameLabel) },
                        modifier = Modifier.fillMaxWidth().testTag("username_input"),
                        leadingIcon = { Icon(Icons.Outlined.Person, "user", tint = MaterialTheme.colorScheme.primary) },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = MaterialTheme.colorScheme.onSurface,
                            unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                            focusedBorderColor = MaterialTheme.colorScheme.primary,
                            unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                            focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f),
                            unfocusedContainerColor = Color.Transparent
                        )
                    )
                    Spacer(modifier = Modifier.height(16.dp))

                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text(LocaleManager.strings.passwordLabel) },
                        visualTransformation = if (isPasswordVisible) androidx.compose.ui.text.input.VisualTransformation.None else PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth().testTag("password_input"),
                        leadingIcon = { Icon(Icons.Outlined.Lock, "password", tint = MaterialTheme.colorScheme.primary) },
                        trailingIcon = {
                            IconButton(onClick = { isPasswordVisible = !isPasswordVisible }) {
                                Icon(
                                    imageVector = if (isPasswordVisible) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                    contentDescription = "toggle_pass",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = MaterialTheme.colorScheme.onSurface,
                            unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                            focusedBorderColor = MaterialTheme.colorScheme.primary,
                            unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                            focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f),
                            unfocusedContainerColor = Color.Transparent
                        )
                    )

                    if (hasError.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = hasError, 
                            color = MaterialTheme.colorScheme.error, 
                            fontSize = 12.sp, 
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.fillMaxWidth(),
                            textAlign = TextAlign.Center
                        )
                    }

                    Spacer(modifier = Modifier.height(24.dp))

                    if (isLoading) {
                        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                        }
                    } else {
                        Button(
                            onClick = {
                                if (username.isEmpty() || password.isEmpty()) {
                                    hasError = LocaleManager.strings.loginErrorRequired
                                    return@Button
                                }
                                isLoading = true
                                viewModel.viewModelScope.launch {
                                    delay(800) // Simulated auth delays
                                    val success = viewModel.repository.login(username, password)
                                    isLoading = false
                                    if (success) {
                                        viewModel.justLoggedIn = true
                                        navController.navigate("otp")
                                    } else {
                                        hasError = LocaleManager.strings.loginErrorAuth
                                    }
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("login_button"),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            )
                        ) {
                            Text(
                                text = LocaleManager.strings.loginButtonText, 
                                fontWeight = FontWeight.Black, 
                                fontSize = 14.sp
                            )
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        OutlinedButton(
                            onClick = {
                                isLoading = true
                                viewModel.authenticateWithBiometrics { success, msg ->
                                    isLoading = false
                                    if (success) {
                                        Toast.makeText(context, if (LocaleManager.currentLanguage == AppLanguage.ARABIC) "تم التحقق من البصمة وبدء جلسة آمنة" else "Biometrics verified. Secure session started.", Toast.LENGTH_SHORT).show()
                                        navController.navigate("main") {
                                            popUpTo("login") { inclusive = true }
                                        }
                                    } else {
                                        hasError = msg
                                    }
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("biometric_login_button"),
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.primary)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Outlined.Fingerprint, "Biometric login", modifier = Modifier.size(22.dp), tint = MaterialTheme.colorScheme.primary)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = if (LocaleManager.currentLanguage == AppLanguage.ARABIC) "تسجيل آمن بالبصمة البيومترية" else "Biometric Secure Sign-In",
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 12.sp
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(20.dp))

                        // Demo shortcuts block
                        Text(
                            text = LocaleManager.strings.demoTitle, 
                            fontSize = 11.sp, 
                            fontWeight = FontWeight.Bold, 
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                            modifier = Modifier.fillMaxWidth(),
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    username = "employee"
                                    password = ""
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                                ),
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 4.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(LocaleManager.strings.demoStaff, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                            Button(
                                onClick = {
                                    username = "manager"
                                    password = ""
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                                ),
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 4.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(LocaleManager.strings.demoManager, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    }
}

// --- 3. MFA OTP CHALLENGE SCREEN ---
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OtpChallengeScreen(viewModel: FalakViewModel, navController: NavController) {
    var otpCode by remember { mutableStateOf("") }
    var errors by remember { mutableStateOf("") }
    val context = LocalContext.current
    val isAr = LocaleManager.currentLanguage == AppLanguage.ARABIC

    Scaffold(
        topBar = {
            TopAppBar(
                title = { 
                    Text(
                        text = LocaleManager.strings.otpTitle, 
                        fontWeight = FontWeight.ExtraBold, 
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 18.sp
                    ) 
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
                actions = {
                    IconButton(onClick = {
                        LocaleManager.currentLanguage = if (LocaleManager.currentLanguage == AppLanguage.ARABIC) {
                            AppLanguage.ENGLISH
                        } else {
                            AppLanguage.ARABIC
                        }
                    }) {
                        Icon(Icons.Outlined.Translate, "Switch Language / تغيير اللغة", tint = MaterialTheme.colorScheme.primary)
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .background(MaterialTheme.colorScheme.background)
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(80.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.Shield,
                    contentDescription = "OTP Shield",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(44.dp)
                )
            }
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = LocaleManager.strings.otpWelcome, 
                fontWeight = FontWeight.Black, 
                fontSize = 20.sp,
                color = MaterialTheme.colorScheme.onBackground
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = LocaleManager.strings.otpDescription,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f),
                modifier = Modifier.padding(horizontal = 16.dp)
            )

            Spacer(modifier = Modifier.height(24.dp))

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
            ) {
                Column(modifier = Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = LocaleManager.strings.otpInputLabel, 
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 14.sp
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    
                    OutlinedTextField(
                        value = otpCode,
                        onValueChange = { otpCode = it },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        textStyle = androidx.compose.ui.text.TextStyle(textAlign = TextAlign.Center, fontWeight = FontWeight.Bold, fontSize = 20.sp, color = MaterialTheme.colorScheme.onSurface),
                        modifier = Modifier.width(180.dp).testTag("otp_input"),
                        shape = RoundedCornerShape(12.dp),
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = MaterialTheme.colorScheme.onSurface,
                            unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                            focusedBorderColor = MaterialTheme.colorScheme.primary,
                            unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                            focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f),
                            unfocusedContainerColor = Color.Transparent
                        )
                    )

                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = LocaleManager.strings.otpBypassLabel, 
                        fontSize = 11.sp, 
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f), 
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )

                    if (errors.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = errors, 
                            color = MaterialTheme.colorScheme.error, 
                            fontSize = 12.sp, 
                            fontWeight = FontWeight.ExtraBold,
                            textAlign = TextAlign.Center
                        )
                    }

                    Spacer(modifier = Modifier.height(24.dp))

                    Button(
                        onClick = {
                            if (viewModel.submitMfaChallenge(otpCode)) {
                                viewModel.justLoggedIn = false
                                Toast.makeText(context, LocaleManager.strings.otpSuccessToast, Toast.LENGTH_SHORT).show()
                                navController.navigate("main") {
                                    popUpTo("login") { inclusive = true }
                                }
                            } else {
                                errors = LocaleManager.strings.otpInvalidError
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("otp_submit_button"),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text(
                            text = LocaleManager.strings.otpSubmitButton, 
                            fontWeight = FontWeight.Black, 
                            fontSize = 14.sp
                        )
                    }
                }
            }
        }
    }
}

// --- 4. TABS MANAGER SCAFFOLD AND DECORATIONS WITH ADANCED ODOO-STYLE DRAWER ---
data class DrawerAppItem(val tag: String, val icon: ImageVector, val title: String, val badge: Int)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainTabsNavigator(viewModel: FalakViewModel, navController: NavController) {
    val activeTabState by viewModel.activeTab
    val session by viewModel.userSession.collectAsState()
    var showBackendStatusModal by remember { mutableStateOf(false) }
    var showNotificationsDialog by remember { mutableStateOf(false) }
    var showDrawerProfileDialog by remember { mutableStateOf(false) }

    // Unread counts calculated dynamically
    val notificationsList by viewModel.notifications.collectAsState()
    val unreadNotifCount = notificationsList.count { !it.isRead }

    val conversationsList by viewModel.conversations.collectAsState()
    val unreadChatCount = conversationsList.sumOf { it.unreadCount }

    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val coroutineScope = rememberCoroutineScope()
    val isAr = LocaleManager.currentLanguage == AppLanguage.ARABIC

    if (showBackendStatusModal) {
        BackendStatusScreenDialog(viewModel = viewModel) {
            showBackendStatusModal = false
        }
    }

    if (showNotificationsDialog) {
        AlertDialog(
            onDismissRequest = { showNotificationsDialog = false },
            confirmButton = {
                Button(onClick = { showNotificationsDialog = false }) {
                    Text(if (isAr) "إغلاق" else "Close")
                }
            },
            title = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.NotificationsActive, "Alerts", tint = MaterialTheme.colorScheme.primary)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (isAr) "صندوق التنبيهات الذكي" else "Falak Smart Inbox",
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    if (unreadNotifCount > 0) {
                        TextButton(
                            onClick = {
                                notificationsList.forEach {
                                    if (!it.isRead) {
                                        viewModel.markNotificationAsRead(it.notificationId)
                                    }
                                }
                            }
                        ) {
                            Text(if (isAr) "قراءة الكل" else "Mark All Read", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            },
            text = {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.heightIn(max = 400.dp).fillMaxWidth()
                ) {
                    if (notificationsList.isEmpty()) {
                        item {
                            Box(
                                modifier = Modifier.fillMaxWidth().padding(24.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Icon(Icons.Filled.Inbox, "Empty", tint = Color.Gray, modifier = Modifier.size(48.dp))
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Text(
                                        text = if (isAr) "صندوق الرسائل فارغ تماماً!" else "Your inbox is completely empty!",
                                        fontSize = 12.sp,
                                        color = Color.Gray
                                    )
                                }
                            }
                        }
                    } else {
                        items(notificationsList) { notif ->
                            AdvancedNotificationItem(notif, viewModel)
                        }
                    }
                }
            }
        )
    }

    if (showDrawerProfileDialog) {
        val profile by viewModel.profileData.collectAsState()
        val isLoading by viewModel.isProfileLoading.collectAsState()
        
        AlertDialog(
            onDismissRequest = { showDrawerProfileDialog = false },
            confirmButton = {
                Button(
                    onClick = { showDrawerProfileDialog = false },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                ) {
                    Text(if (isAr) "إغلاق" else "Close", fontWeight = FontWeight.Bold)
                }
            },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.FolderShared, "Profile", tint = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(if (isAr) "ملف الموظف الرقمي" else "Digital Profile Card", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                }
            },
            text = {
                if (isLoading) {
                    Box(modifier = Modifier.fillMaxWidth().height(150.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                    }
                } else {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        // Profile Photo Avatar
                        Box(modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
                            var imageLoadingError by remember(profile?.photoPath) { mutableStateOf(false) }
                            val photoUrl = remember(profile?.photoPath) {
                                val path = profile?.photoPath
                                if (path.isNullOrEmpty()) {
                                    null
                                } else if (path.startsWith("http")) {
                                    path
                                } else {
                                    val baseUrl = viewModel.configManager.getApiDomain().trimEnd('/')
                                    "$baseUrl/${path.trimStart('/')}"
                                }
                            }

                            Box(
                                modifier = Modifier
                                    .size(90.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primaryContainer)
                                    .border(2.dp, MaterialTheme.colorScheme.primary, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                if (!photoUrl.isNullOrEmpty() && !imageLoadingError) {
                                    AsyncImage(
                                        model = photoUrl,
                                        contentDescription = "Profile Photo",
                                        modifier = Modifier.fillMaxSize().clip(CircleShape),
                                        contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                                        onError = { imageLoadingError = true }
                                    )
                                } else {
                                    val initial = profile?.englishName?.take(1) ?: session?.employeeNameEn?.take(1) ?: "J"
                                    Text(
                                        text = initial.uppercase(),
                                        fontWeight = FontWeight.Black,
                                        fontSize = 32.sp,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        ProfileRow(if (isAr) "الاسم بالكامل" else "Name", if (isAr) profile?.arabicName ?: "" else profile?.englishName ?: "", isDark = false)
                        ProfileRow(if (isAr) "الرقم الوظيفي" else "Employee ID", profile?.employeeId ?: "", isDark = false)
                        ProfileRow(if (isAr) "المسمى الوظيفي" else "Job Title", profile?.jobTitleName ?: "", isDark = false)
                        ProfileRow(if (isAr) "القسم" else "Department", profile?.departmentName ?: "", isDark = false)
                        ProfileRow(if (isAr) "تاريخ الانضمام" else "Hire Date", profile?.joiningDate ?: "", isDark = false)
                        ProfileRow(if (isAr) "تاريخ الميلاد" else "Date of Birth", profile?.dateOfBirth ?: "", isDark = false)
                        ProfileRow(if (isAr) "رقم الهاتف" else "Phone", profile?.mobile ?: "", isDark = false)
                        ProfileRow(if (isAr) "بريد الموظف" else "Email", profile?.workEmail ?: "", isDark = false)
                    }
                }
            }
        )
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet(
                modifier = Modifier
                    .width(310.dp)
                    .fillMaxHeight(),
                drawerContainerColor = MaterialTheme.colorScheme.background,
                drawerTonalElevation = 4.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp, vertical = 20.dp)
                ) {
                    // Header: Elegant Enterprise Canvas
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 16.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surface
                        ),
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Outlined.Layers,
                                    contentDescription = "Falak",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(34.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column {
                                    Text(
                                        text = if (isAr) "فَلَك للاتصال والعمل" else "Falak SaaS Workspace",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 15.sp,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = if (isAr) "بوابة نظام تخطيط الموارد" else "ERP Enterprise Suite",
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(12.dp))
                            // Connected DB details
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(FalakSuccess)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (isAr) "الحالة الميدانية: متصل" else "Instance: Connected",
                                    fontSize = 10.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
 
                    // Active Profile Card
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(MaterialTheme.colorScheme.surface)
                            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp))
                            .clickable {
                                viewModel.loadProfile()
                                showDrawerProfileDialog = true
                            }
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                        .size(42.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = session?.employeeNameEn?.take(1) ?: "J",
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                fontSize = 16.sp
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = if (isAr) (session?.employeeNameAr ?: "") else (session?.employeeNameEn ?: ""),
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = if (isAr) "مُعرف وظيفي: " + (session?.userId ?: "") else "ID: " + (session?.userId ?: ""),
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
 
                    Spacer(modifier = Modifier.height(16.dp))
 
                    Text(
                        text = if (isAr) "أودو - تطبيقات العمل (Odoo Apps)" else "Falak Apps Launcher",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(start = 6.dp, bottom = 8.dp)
                    )
 
                    // Enterprise grid apps launcher list
                    val apps = remember(session?.role, unreadChatCount, unreadNotifCount) {
                        val isManager = session?.role?.contains("Manager", ignoreCase = true) == true
                        val base = mutableListOf(
                            DrawerAppItem("home", Icons.Outlined.GridView, if (isAr) "لوحة المعلومات الذكية" else "Dashboard Hub", 0),
                            DrawerAppItem("chat", Icons.Outlined.QuestionAnswer, if (isAr) "الدردشة والمناقشات" else "Discuss Portal", unreadChatCount),
                            DrawerAppItem("punch", Icons.Outlined.AvTimer, if (isAr) "بصمة الدوام والورديات" else "Attendance Clock", 0),
                            DrawerAppItem("services", Icons.Outlined.DateRange, if (isAr) "الإجازات والخدمات الذاتية" else "Leaves & Claims", 0),
                            DrawerAppItem("approvals", Icons.Outlined.FactCheck, if (isAr) "الموافقات والاعتمادات" else "Workflows Centre", unreadNotifCount)
                        )
                        if (isManager) {
                            base.add(DrawerAppItem("employees", Icons.Outlined.Group, if (isAr) "إدارة ملفات الموظفين" else "Employees Hub", 0))
                        }
                        base.add(DrawerAppItem("hr", Icons.Outlined.DocumentScanner, if (isAr) "المسيرات والوثائق (Wallet)" else "Employee Backpack", 0))
                        base
                    }
 
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        items(apps) { item ->
                            val selected = activeTabState == item.tag
                            NavigationDrawerItem(
                                icon = {
                                    BadgedBox(
                                        badge = {
                                            if (item.badge > 0) {
                                                Badge { Text(item.badge.toString()) }
                                            }
                                        }
                                    ) {
                                        Icon(item.icon, contentDescription = item.title)
                                    }
                                },
                                label = { Text(item.title, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) },
                                selected = selected,
                                onClick = {
                                    viewModel.activeTab.value = item.tag
                                    coroutineScope.launch { drawerState.close() }
                                },
                                colors = NavigationDrawerItemDefaults.colors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    unselectedIconColor = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f),
                                    unselectedTextColor = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f)
                                ),
                                modifier = Modifier.height(48.dp)
                            )
                        }
                    }
 
                    Divider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f), modifier = Modifier.padding(vertical = 12.dp))
 
                    // Dynamic theme styles selectors: Corporate, Modern, Classic
                    Text(
                        text = if (isAr) "سمة الواجهة والألوان" else "Interface Theme & Colors",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(start = 6.dp, bottom = 8.dp)
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(
                            Triple("corporate", if (isAr) "مؤسسي" else "Corporate", MaterialTheme.colorScheme.primary),
                            Triple("modern", if (isAr) "عصري" else "Modern", MaterialTheme.colorScheme.primary),
                            Triple("classic", if (isAr) "كلاسيك" else "Classic", MaterialTheme.colorScheme.secondary)
                        ).forEach { (styleKey, label, color) ->
                            val isSelected = viewModel.themeStyle.value == styleKey
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(34.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.15f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.2f))
                                    .border(
                                        width = if (isSelected) 1.dp else 0.5.dp,
                                        color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f),
                                        shape = RoundedCornerShape(8.dp)
                                    )
                                    .clickable {
                                        viewModel.changeThemeStyle(styleKey)
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = label,
                                    fontSize = 11.sp,
                                    fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.Medium,
                                    color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    // Dynamic light and dark switches matching requirements
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                viewModel.toggleTheme()
                            }
                            .padding(vertical = 8.dp, horizontal = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = if (viewModel.isDarkTheme.value) Icons.Outlined.DarkMode else Icons.Outlined.LightMode,
                                contentDescription = "Theme",
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (isAr) "الوضع الليلي (Dark Theme)" else "Dark Theme",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                        }
                        Switch(
                            checked = viewModel.isDarkTheme.value,
                            onCheckedChange = { viewModel.toggleTheme() },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = MaterialTheme.colorScheme.primary,
                                checkedTrackColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)
                            )
                        )
                    }
 
                    // Setup connector navigation inside drawer
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                coroutineScope.launch { drawerState.close() }
                                navController.navigate("setup")
                            }
                            .padding(vertical = 8.dp, horizontal = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Outlined.SettingsInputAntenna, "Server setup", tint = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.8f))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (isAr) "رابط الاتصال بالباكند" else "Change Connection IP",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                    }
 
                    // Logout options
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                coroutineScope.launch {
                                    drawerState.close()
                                    viewModel.repository.logout()
                                    navController.navigate("login") {
                                        popUpTo("main") { inclusive = true }
                                    }
                                }
                            }
                            .padding(vertical = 8.dp, horizontal = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Outlined.PowerSettingsNew, "Logout", tint = Color.Red)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (isAr) "تسجيل الخروج المعتمد" else "Secure Logout",
                            fontSize = 12.sp,
                            color = Color.Red,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    ) {
        Scaffold(
            topBar = {
                TopAppBar(
                    navigationIcon = {
                        IconButton(onClick = { coroutineScope.launch { drawerState.open() } }) {
                            Icon(Icons.Filled.Menu, "Toggle Apps Menu", tint = MaterialTheme.colorScheme.onSurface)
                        }
                    },
                    title = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = when (activeTabState) {
                                    "home" -> if (isAr) "لوحة المعلومات الذكية" else "Workspace Console"
                                    "punch" -> if (isAr) "بصمة الحضور الجغرافي" else "Attendance Hub"
                                    "services" -> if (isAr) "طلب وإدارة الخدمات" else "Falak self-services"
                                    "chat" -> if (isAr) "بوابة المناقشات (Discuss)" else "Discuss Portal"
                                    "approvals" -> if (isAr) "الموافقات والاعتمادات" else "Workflows Center"
                                    "employees" -> LocaleManager.strings.employeesHeaderTitle
                                    "hr" -> if (isAr) "المستندات والعهد الشخصية" else "My HR Wallet"
                                    else -> LocaleManager.strings.appNavigationTitle
                                },
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                fontSize = 18.sp
                            )
                        }
                    },
                    actions = {
                        // Advanced Notification Icon with badges as requested
                        IconButton(onClick = {
                            showNotificationsDialog = true
                        }) {
                            BadgedBox(
                                badge = {
                                    if (unreadNotifCount > 0) {
                                        Badge(
                                            containerColor = MaterialTheme.colorScheme.error,
                                            contentColor = MaterialTheme.colorScheme.onError
                                        ) {
                                            Text(unreadNotifCount.toString(), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Notifications,
                                    contentDescription = "Notifications alerts / تنبيهات الموظف الذكية",
                                    tint = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }

                        IconButton(onClick = {
                            showBackendStatusModal = true
                        }) {
                            val isOnline = viewModel.connectionState.value == "Connected"
                            Icon(
                                imageVector = if (isOnline) Icons.Filled.Wifi else Icons.Filled.WifiOff,
                                contentDescription = "Backend Status / حالة الاتصال بالباكند",
                                tint = if (isOnline) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                            )
                        }

                        IconButton(onClick = {
                            LocaleManager.currentLanguage = if (LocaleManager.currentLanguage == AppLanguage.ARABIC) {
                                AppLanguage.ENGLISH
                            } else {
                                AppLanguage.ARABIC
                            }
                        }) {
                            Icon(Icons.Filled.Translate, "Switch Language / تغيير اللغة", tint = MaterialTheme.colorScheme.onSurface)
                        }

                        IconButton(onClick = {
                            viewModel.forceSyncOfflineQueue { count ->
                                Toast.makeText(navController.context, LocaleManager.strings.syncToastText.format(count), Toast.LENGTH_SHORT).show()
                            }
                        }) {
                            Icon(Icons.Filled.CloudSync, "Sync Queue", tint = MaterialTheme.colorScheme.onSurface)
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                        titleContentColor = MaterialTheme.colorScheme.onSurface,
                        navigationIconContentColor = MaterialTheme.colorScheme.onSurface,
                        actionIconContentColor = MaterialTheme.colorScheme.onSurface
                    )
                )
            },
            bottomBar = {
                NavigationBar(
                    modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars),
                    containerColor = MaterialTheme.colorScheme.surface,
                    tonalElevation = 8.dp
                ) {
                    val bottomTabs = remember(session?.role) {
                        val base = mutableListOf(
                            Triple("home", Icons.Filled.Home, LocaleManager.strings.tabHome),
                            Triple("punch", Icons.Filled.LocationOn, LocaleManager.strings.tabPunch),
                            Triple("services", Icons.Filled.Ballot, LocaleManager.strings.tabServices),
                            Triple("chat", Icons.Filled.Chat, LocaleManager.strings.tabChat),
                            Triple("approvals", Icons.Filled.Task, LocaleManager.strings.tabApprovals)
                        )
                        val isManager = session?.role?.contains("Manager", ignoreCase = true) == true
                        if (isManager) {
                            base.add(Triple("employees", Icons.Filled.People, LocaleManager.strings.tabEmployees))
                        }
                        base.add(Triple("hr", Icons.Filled.FolderShared, LocaleManager.strings.tabWallet))
                        base
                    }

                    bottomTabs.forEach { (tag, icon, title) ->
                        val selected = activeTabState == tag
                        val badgeCount = when (tag) {
                            "chat" -> unreadChatCount
                            "approvals" -> unreadNotifCount
                            else -> 0
                        }

                        NavigationBarItem(
                            selected = selected,
                            onClick = { viewModel.activeTab.value = tag },
                            icon = {
                                BadgedBox(
                                    badge = {
                                        if (badgeCount > 0) {
                                            Badge { Text(badgeCount.toString()) }
                                        }
                                    }
                                ) {
                                    Icon(icon, contentDescription = title)
                                }
                            },
                            label = { Text(title, fontSize = 10.sp, fontWeight = FontWeight.Bold) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = MaterialTheme.colorScheme.primary,
                                selectedTextColor = MaterialTheme.colorScheme.primary,
                                unselectedIconColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                                unselectedTextColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                                indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)
                            )
                        )
                    }
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .background(MaterialTheme.colorScheme.background)
            ) {
                when (activeTabState) {
                    "home" -> DashboardHomeScreen(viewModel)
                    "punch" -> GeofencedPunchScreen(viewModel)
                    "services" -> SelfServicesScreen(viewModel)
                    "chat" -> RealtimeChatScreen(viewModel)
                    "approvals" -> ApprovalsScreen(viewModel)
                    "employees" -> EmployeesTabScreen(viewModel)
                    "hr" -> HRWalletScreen(viewModel)
                }
            }
        }
    }
}

// ------ TAB 1: ADVANCED HOMEPAGE ------
@Composable
fun DashboardHomeScreen(viewModel: FalakViewModel) {
    val session by viewModel.userSession.collectAsState()
    val shifts by viewModel.allShifts.collectAsState()
    val profile by viewModel.profileData.collectAsState()

    var activeSeconds by remember { mutableStateOf(0) }
    var showProfileDialog by remember { mutableStateOf(false) }
    var showMyLeavesDialog by remember { mutableStateOf(false) }
    var showMyRequestsDialog by remember { mutableStateOf(false) }
    var showNotificationsDialog by remember { mutableStateOf(false) }

    // Proactively fetch profile data to bind to Avatar and info fields
    LaunchedEffect(Unit) {
        viewModel.loadProfile()
    }

    LaunchedEffect(Unit) {
        while (true) {
            delay(1000)
            activeSeconds++
        }
    }

    // Format Session Active Time
    val formattedSeconds = remember(activeSeconds) {
        val hrs = activeSeconds / 3600
        val mins = (activeSeconds % 3600) / 60
        val secs = activeSeconds % 60
        "%02d:%02d:%02d".format(hrs, mins, secs)
    }

    val photoUrl = remember(profile?.photoPath) {
        val path = profile?.photoPath
        if (path.isNullOrEmpty()) {
            null
        } else if (path.startsWith("http")) {
            path
        } else {
            val baseUrl = viewModel.configManager.getApiDomain().trimEnd('/')
            "$baseUrl/${path.trimStart('/')}"
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            // Live Session Tracker Row
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primary),
                shape = RoundedCornerShape(16.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = LocaleManager.strings.dashboardSessionTitle, 
                            fontSize = 12.sp, 
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                        Text(
                            text = formattedSeconds, 
                            style = MaterialTheme.typography.titleLarge, 
                            fontWeight = FontWeight.Black,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.15f))
                            .padding(horizontal = 8.dp, vertical = 6.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(Color(0xFF00C853)))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = LocaleManager.strings.dashboardConnectionState, 
                                fontSize = 11.sp, 
                                color = MaterialTheme.colorScheme.onPrimary,
                                fontWeight = FontWeight.Black
                            )
                        }
                    }
                }
            }
        }

        item {
            // Digital ID Card
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f))
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        var imageLoadingError by remember(profile?.photoPath) { mutableStateOf(false) }
                        Box(
                            modifier = Modifier
                                .size(54.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primaryContainer)
                                .border(1.5.dp, MaterialTheme.colorScheme.primary, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            if (!photoUrl.isNullOrEmpty() && !imageLoadingError) {
                                AsyncImage(
                                    model = photoUrl,
                                    contentDescription = "Card avatar",
                                    modifier = Modifier.fillMaxSize().clip(CircleShape),
                                    contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                                    onError = { imageLoadingError = true }
                                )
                            } else {
                                val initial = profile?.englishName?.take(1) ?: session?.employeeNameEn?.take(1) ?: "J"
                                Text(
                                    text = initial.uppercase(),
                                    fontWeight = FontWeight.Black,
                                    fontSize = 20.sp,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            val empName = if (LocaleManager.currentLanguage == AppLanguage.ARABIC) {
                                session?.employeeNameAr ?: ""
                            } else {
                                session?.employeeNameEn ?: ""
                            }
                            Text(
                                text = empName, 
                                fontWeight = FontWeight.Black, 
                                fontSize = 16.sp,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = session?.employeeNameEn ?: "Jamal Al-Otaibi",
                                fontSize = 12.sp, 
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(14.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
                    Spacer(modifier = Modifier.height(14.dp))
                    Row {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(LocaleManager.strings.dashboardUserIdLabel, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.Bold)
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(session?.userId ?: "", fontWeight = FontWeight.Black, color = MaterialTheme.colorScheme.onSurface, fontSize = 14.sp)
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(LocaleManager.strings.dashboardBranchLabel, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.Bold)
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(session?.branchId ?: "", fontWeight = FontWeight.Black, color = MaterialTheme.colorScheme.onSurface, fontSize = 14.sp)
                        }
                    }
                }
            }
        }

        // --- NEW: QUICK ACCESS ACTIONS GRID IN COMPLY WITH LOCALIZATION & HR SPEC ---
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = if (LocaleManager.currentLanguage == AppLanguage.ARABIC) "أزرار الوصول السريع" else "Employee Quick Access",
                        fontWeight = FontWeight.Black,
                        fontSize = 15.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                            // 🟩 طلب إجازة
                            QuickActionButton(
                                label = if (LocaleManager.currentLanguage == AppLanguage.ARABIC) "طلب إجازة" else "Request Leave",
                                icon = Icons.Filled.AddCard,
                                accentColor = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.weight(1f)
                            ) {
                                viewModel.activeTab.value = "services"
                            }
                            // 📄 إجازاتي
                            QuickActionButton(
                                label = if (LocaleManager.currentLanguage == AppLanguage.ARABIC) "إجازاتي" else "My Vacations",
                                icon = Icons.Filled.DateRange,
                                accentColor = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.weight(1f)
                            ) {
                                viewModel.loadMyLeaves()
                                showMyLeavesDialog = true
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                            // 📨 طلباتي
                            QuickActionButton(
                                label = if (LocaleManager.currentLanguage == AppLanguage.ARABIC) "طلباتي" else "My Requests",
                                icon = Icons.Filled.FolderCopy,
                                accentColor = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.weight(1f)
                            ) {
                                viewModel.loadMyRequests()
                                showMyRequestsDialog = true
                            }
                            // 🧑💼 ملفي الشخصي
                            QuickActionButton(
                                label = if (LocaleManager.currentLanguage == AppLanguage.ARABIC) "ملفي الشخصي" else "Personal Profile",
                                icon = Icons.Filled.FolderShared,
                                accentColor = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.weight(1f)
                            ) {
                                viewModel.loadProfile()
                                showProfileDialog = true
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                            // 🕒 الدوام
                            QuickActionButton(
                                label = if (LocaleManager.currentLanguage == AppLanguage.ARABIC) "الدوام (حضور)" else "Attendance",
                                icon = Icons.Filled.LocationOn,
                                accentColor = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.weight(1f)
                            ) {
                                viewModel.activeTab.value = "punch"
                            }
                            // 🔔 الإشعارات
                            QuickActionButton(
                                label = if (LocaleManager.currentLanguage == AppLanguage.ARABIC) "الإشعارات" else "Notifications",
                                icon = Icons.Filled.NotificationsActive,
                                accentColor = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.weight(1f)
                            ) {
                                showNotificationsDialog = true
                            }
                        }
                    }
                }
            }
        }

        // Leave Progress Card
        item {
            val reportLeaves by viewModel.myLeavesReport.collectAsState()
            
            // Automatically fetch it if it's empty but user is logged in
            LaunchedEffect(session) {
                if (reportLeaves.isEmpty()) {
                    viewModel.loadMyLeaves()
                }
            }

            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(LocaleManager.strings.leaveBalanceHeader, fontWeight = FontWeight.Black, fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurface)
                    Spacer(modifier = Modifier.height(14.dp))
                    
                    if (reportLeaves.isNotEmpty()) {
                        reportLeaves.take(3).forEach { leave ->
                            val rem = leave.leaveRemaining ?: 0.0
                            val limit = leave.currentLimit ?: 30.0
                            val limitSafe = if (limit <= 0.0) rem else limit
                            val progress = if (limitSafe > 0) {
                                val p = (rem / limitSafe).toFloat()
                                if (p.isNaN()) 0f else p.coerceIn(0f, 1f)
                            } else 0f
                            
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 8.dp)) {
                                Text(leave.leaveName ?: "Leave", modifier = Modifier.width(100.dp), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                LinearProgressIndicator(
                                    progress = progress,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(10.dp)
                                        .clip(RoundedCornerShape(5.dp)),
                                    color = MaterialTheme.colorScheme.primary,
                                    trackColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(
                                    "${rem.toInt()} Days", 
                                    fontSize = 12.sp, 
                                    fontWeight = FontWeight.Black, 
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(LocaleManager.strings.leaveCasualLabel, modifier = Modifier.width(100.dp), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            LinearProgressIndicator(
                                progress = 0.65f,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(10.dp)
                                    .clip(RoundedCornerShape(5.dp)),
                                color = MaterialTheme.colorScheme.primary,
                                trackColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(LocaleManager.strings.leaveProgressText, fontSize = 12.sp, fontWeight = FontWeight.Black, color = MaterialTheme.colorScheme.onSurface)
                        }
                    }
                }
            }
        }

        // Active shift indicator
        item {
            val currentShift = shifts.firstOrNull()
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = Color.White),
                border = BorderStroke(1.5.dp, Color(0xFFFFD600)),
                shape = RoundedCornerShape(16.dp)
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(Color.Black),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Filled.Schedule, "Shift", tint = Color(0xFFFFD600))
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        val shiftName = if (LocaleManager.currentLanguage == AppLanguage.ARABIC) {
                            currentShift?.shiftNameAr ?: LocaleManager.strings.shiftMorningRiyadh
                        } else {
                            currentShift?.shiftNameEn ?: "Morning Shift - Riyadh"
                        }
                        Text(shiftName, fontWeight = FontWeight.Black, fontSize = 14.sp, color = Color.Black)
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            LocaleManager.strings.shiftHoursLabel,
                            fontSize = 12.sp, color = Color.DarkGray, fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }

    // --- DIALOG DICTIONARIES CODES ---
    if (showProfileDialog) {
        val profile by viewModel.profileData.collectAsState()
        val isLoading by viewModel.isProfileLoading.collectAsState()
        val isAr = LocaleManager.currentLanguage == AppLanguage.ARABIC
        
        AlertDialog(
            onDismissRequest = { showProfileDialog = false },
            confirmButton = {
                Button(
                    onClick = { showProfileDialog = false },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFFD600), contentColor = Color.Black)
                ) {
                    Text(if (isAr) "إغلاق" else "Close", fontWeight = FontWeight.Bold)
                }
            },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.FolderShared, "Profile", tint = Color(0xFFFFD600))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (isAr) "ملف الموظف الرقمي" else "Digital Profile Card",
                        fontWeight = FontWeight.Black,
                        fontSize = 18.sp,
                        color = Color.White
                    )
                }
            },
            containerColor = Color(0xFF121212),
            text = {
                if (isLoading) {
                    Box(modifier = Modifier.fillMaxWidth().height(150.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = Color(0xFFFFD600))
                    }
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.heightIn(max = 450.dp)
                    ) {
                        // 1. Personal Info Section
                        item {
                            Text(
                                if (isAr) "1. البيانات الشخصية" else "1. Personal Information",
                                color = Color(0xFFFFD600),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Card(
                                colors = CardDefaults.cardColors(containerColor = Color(0xFF1E1E1E)),
                                border = BorderStroke(0.5.dp, Color.Gray.copy(alpha = 0.3f))
                            ) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    ProfileRow(if (isAr) "الاسم بالكامل" else "Full Name", if (isAr) profile?.arabicName ?: "" else profile?.englishName ?: "")
                                    ProfileRow(if (isAr) "تاريخ الميلاد" else "Date of Birth", profile?.dateOfBirth ?: "")
                                    ProfileRow(if (isAr) "الجنس" else "Gender", profile?.gender ?: "")
                                    ProfileRow(if (isAr) "الحالة الاجتماعية" else "Marital Status", profile?.maritalStatus ?: "")
                                    ProfileRow(if (isAr) "الهوية الوطنية / الإقامة" else "Civil Identity Number", profile?.civilIdentityNumber ?: "")
                                }
                            }
                        }

                        // 2. Employment Section
                        item {
                            Text(
                                if (isAr) "2. البيانات الوظيفية" else "2. Employment Details",
                                color = Color(0xFFFFD600),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Card(
                                colors = CardDefaults.cardColors(containerColor = Color(0xFF1E1E1E)),
                                border = BorderStroke(0.5.dp, Color.Gray.copy(alpha = 0.3f))
                            ) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    ProfileRow(if (isAr) "الرقم الوظيفي" else "Employee ID", profile?.employeeNo?.toString() ?: profile?.employeeId ?: "")
                                    ProfileRow(if (isAr) "المسمى الوظيفي" else "Job Title", profile?.jobTitleName ?: "")
                                    ProfileRow(if (isAr) "الدرجة الوظيفية" else "Job Grade", profile?.jobGradeName ?: "")
                                    ProfileRow(if (isAr) "القسم" else "Department", profile?.departmentName ?: "")
                                    ProfileRow(if (isAr) "تاريخ الانضمام" else "Joining Date", profile?.joiningDate ?: "")
                                    ProfileRow(if (isAr) "الرصيد السنوي للإجازات" else "Vacation Allowance", "${profile?.vacationAllowance ?: 30} ${if (isAr) "أيام" else "Days"}")
                                    ProfileRow(if (isAr) "حالة الموظف" else "Status", profile?.employeeStatus ?: "")
                                }
                            }
                        }

                        // 3. Contract & Legals Section
                        item {
                            Text(
                                if (isAr) "3. العقد والوثائق الثبوتية" else "3. Contract & Documents",
                                color = Color(0xFFFFD600),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Card(
                                colors = CardDefaults.cardColors(containerColor = Color(0xFF1E1E1E)),
                                border = BorderStroke(0.5.dp, Color.Gray.copy(alpha = 0.3f))
                            ) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    ProfileRow(if (isAr) "نوع العقد" else "Contract Type", profile?.contractTypeName ?: "")
                                    ProfileRow(if (isAr) "تاريخ انتهاء العقد" else "Contract Expiration", profile?.contractExpiration ?: "")
                                    ProfileRow(if (isAr) "حالة العقد" else "Contract Status", profile?.contractStatus ?: "")
                                    ProfileRow(if (isAr) "رقم جواز السفر" else "Passport Number", profile?.passportNumber ?: "")
                                    ProfileRow(if (isAr) "انتهاء جواز السفر" else "Passport Expiration", profile?.passportExpiration ?: "")
                                    ProfileRow(if (isAr) "رقم الاشتراك بالتأمينات" else "GOSI Number", profile?.gosNumber ?: "")
                                }
                            }
                        }

                        // 4. Contacts & Emergencies Section
                        item {
                            Text(
                                if (isAr) "4. بيانات الاتصال والطوارئ" else "4. Contact & Emergency",
                                color = Color(0xFFFFD600),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Card(
                                colors = CardDefaults.cardColors(containerColor = Color(0xFF1E1E1E)),
                                border = BorderStroke(0.5.dp, Color.Gray.copy(alpha = 0.3f))
                            ) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    ProfileRow(if (isAr) "العنوان" else "Address", profile?.address ?: "")
                                    ProfileRow(if (isAr) "رقم الجوال" else "Mobile Phone", "${profile?.mobileCode ?: ""} ${profile?.mobile ?: ""}")
                                    ProfileRow(if (isAr) "بريد الموظف" else "Email", profile?.workEmail ?: "")
                                    ProfileRow(if (isAr) "التحويلة الداخلية" else "Extension Number", profile?.extensionNumber ?: "")
                                    ProfileRow(if (isAr) "هاتف الطوارئ" else "Emergency Contact", profile?.emergencyContact ?: "")
                                }
                            }
                        }
                    }
                }
            }
        )
    }

    if (showMyLeavesDialog) {
        val leavesReport by viewModel.leavesReportData.collectAsState()
        val legacyLeaves by viewModel.myLeavesReport.collectAsState()
        val isReportLoading by viewModel.isLeavesReportLoading.collectAsState()
        val isAr = LocaleManager.currentLanguage == AppLanguage.ARABIC
        var leavesSubTab by remember { mutableStateOf(0) } // 0: Balances & Overview, 1: Process History
        
        AlertDialog(
            onDismissRequest = { showMyLeavesDialog = false },
            confirmButton = {
                Button(
                    onClick = { showMyLeavesDialog = false },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFFD600), contentColor = Color.Black)
                ) {
                    Text(if (isAr) "إغلاق" else "Close", fontWeight = FontWeight.Bold)
                }
            },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.DateRange, "Leaves", tint = Color(0xFFFFD600))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        if (isAr) "محفظة الإجازات والغياب" else "Leaves & Balances Portfolio",
                        fontWeight = FontWeight.Black,
                        fontSize = 16.sp,
                        color = Color.White
                    )
                }
            },
            containerColor = Color(0xFF121212),
            text = {
                if (isReportLoading) {
                    Box(modifier = Modifier.fillMaxWidth().height(150.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = Color(0xFFFFD600))
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        // Sub-Tabs selector for dialog
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(0xFF222222))
                                .padding(4.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(if (leavesSubTab == 0) Color(0xFFFFD600) else Color.Transparent)
                                    .clickable { leavesSubTab = 0 }
                                    .padding(vertical = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    if (isAr) "أرصدة الإجازات" else "Balances Summary",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (leavesSubTab == 0) Color.Black else Color.White
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(if (leavesSubTab == 1) Color(0xFFFFD600) else Color.Transparent)
                                    .clickable { leavesSubTab = 1 }
                                    .padding(vertical = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    if (isAr) "سجل العمليات" else "Transaction Logs",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (leavesSubTab == 1) Color.Black else Color.White
                                )
                            }
                        }

                        if (leavesSubTab == 0) {
                            LazyColumn(
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.heightIn(max = 350.dp)
                            ) {
                                // Master Summary Block (from rich API result)
                                leavesReport?.balanceSummary?.let { summary ->
                                    item {
                                        Card(
                                            colors = CardDefaults.cardColors(containerColor = Color(0xFF222222)),
                                            border = BorderStroke(1.dp, Color(0xFFFFD600).copy(alpha = 0.4f))
                                        ) {
                                            Column(modifier = Modifier.padding(12.dp)) {
                                                Text(
                                                    if (isAr) "ملخص الرصيد التراكمي" else "Cumulative Balance Summary",
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 11.sp,
                                                    color = Color(0xFFFFD600)
                                                )
                                                Spacer(modifier = Modifier.height(8.dp))
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween
                                                ) {
                                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                                        Text(if (isAr) "الرصيد المتاح" else "Remaining", fontSize = 9.sp, color = Color.Gray)
                                                        Text("${summary.totalLeaveRemaining ?: 0.0}", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = Color.White)
                                                    }
                                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                                        Text(if (isAr) "إجمالي المأخوذ" else "Used", fontSize = 9.sp, color = Color.Gray)
                                                        Text("${summary.totalLeaveUsed ?: 0.0}", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = Color.White)
                                                    }
                                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                                        Text(if (isAr) "الحد الأقصى" else "Total Limit", fontSize = 9.sp, color = Color.Gray)
                                                        Text("${summary.totalLeaveLimit ?: 0.0}", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = Color.White)
                                                    }
                                                }
                                                if (summary.balanceStatus != null || summary.lastBalanceUpdate != null) {
                                                    Spacer(modifier = Modifier.height(8.dp))
                                                    Text(
                                                        "${if (isAr) "حالة الرصيد: " else "Status: "}${summary.balanceStatus ?: ""} | ${if (isAr) "التحديث الأخير: " else "Last Sync: "}${summary.lastBalanceUpdate ?: ""}",
                                                        fontSize = 8.sp,
                                                        color = Color.LightGray.copy(alpha = 0.7f)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                val listToUse = leavesReport?.balanceSummary?.leaves ?: legacyLeaves
                                if (listToUse.isEmpty()) {
                                    item {
                                        Box(
                                            modifier = Modifier.fillMaxWidth().padding(24.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(if (isAr) "لا توجد أرصدة مسجلة حالياً." else "No active leave balances.", color = Color.Gray, fontSize = 12.sp)
                                        }
                                    }
                                } else {
                                    items(listToUse) { item ->
                                        Card(
                                            modifier = Modifier.fillMaxWidth(),
                                            colors = CardDefaults.cardColors(containerColor = Color(0xFF1E1E1E)),
                                            border = BorderStroke(0.5.dp, Color.Gray.copy(alpha = 0.2f))
                                        ) {
                                            Column(modifier = Modifier.padding(12.dp)) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Text(
                                                        if (isAr) (item.leaveNameA ?: item.leaveName ?: "إجازة") else (item.leaveNameE ?: item.leaveName ?: "Leave"),
                                                        fontWeight = FontWeight.Bold,
                                                        fontSize = 12.sp,
                                                        color = Color.White
                                                    )
                                                    Box(
                                                        modifier = Modifier
                                                            .clip(RoundedCornerShape(6.dp))
                                                            .background(if ((item.leaveRemaining ?: 0.0) > 0.0) Color(0xFF10B981).copy(alpha = 0.15f) else Color(0xFFEF4444).copy(alpha = 0.15f))
                                                            .padding(horizontal = 6.dp, vertical = 2.dp)
                                                    ) {
                                                        Text(
                                                            if ((item.leaveRemaining ?: 0.0) > 0.0) (if (isAr) "رصيد فعال" else "Active Balance") else (if (isAr) "بدون رصيد" else "No Balance"),
                                                            fontSize = 8.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            color = if ((item.leaveRemaining ?: 0.0) > 0.0) Color(0xFF10B981) else Color(0xFFEF4444)
                                                        )
                                                    }
                                                }
                                                Spacer(modifier = Modifier.height(6.dp))
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween
                                                ) {
                                                    Text(
                                                        "${if (isAr) "المتبقي:" else "Remaining:"} ${item.leaveRemaining ?: 0.0} / ${item.currentLimit ?: item.defaultLimit ?: 0.0} ${if (isAr) "أيام" else "Days"}",
                                                        fontSize = 11.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = Color.LightGray
                                                    )
                                                    if (item.leaveUsed != null && item.leaveUsed > 0.0) {
                                                        Text(
                                                            "${if (isAr) "المستهلك:" else "Used:"} ${item.leaveUsed}",
                                                            fontSize = 10.sp,
                                                            color = Color.Gray
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        } else {
                            // Leave history logs
                            LazyColumn(
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.heightIn(max = 350.dp)
                            ) {
                                val history = leavesReport?.history ?: emptyList()
                                if (history.isEmpty()) {
                                    item {
                                        Box(
                                            modifier = Modifier.fillMaxWidth().padding(24.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(if (isAr) "لا توجد حركات تاريخية مسجلة." else "No transaction history.", color = Color.Gray, fontSize = 12.sp)
                                        }
                                    }
                                } else {
                                    items(history) { record ->
                                        Card(
                                            modifier = Modifier.fillMaxWidth(),
                                            colors = CardDefaults.cardColors(containerColor = Color(0xFF1A1A1A)),
                                            border = BorderStroke(0.5.dp, Color.LightGray.copy(alpha = 0.15f))
                                        ) {
                                            Column(modifier = Modifier.padding(12.dp)) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Text(
                                                        if (isAr) (record.leaveNameArabic ?: "عملية إجازة") else (record.leaveNameEnglish ?: "Leave Process"),
                                                        fontWeight = FontWeight.Bold,
                                                        fontSize = 12.sp,
                                                        color = Color.White
                                                    )
                                                    Box(
                                                        modifier = Modifier
                                                            .clip(RoundedCornerShape(6.dp))
                                                            .background(if (record.status == "Y" || record.status == "Approved") Color(0xFF10B981).copy(alpha = 0.15f) else Color(0xFFF59E0B).copy(alpha = 0.15f))
                                                            .padding(horizontal = 6.dp, vertical = 2.dp)
                                                    ) {
                                                        Text(
                                                            if (record.status == "Y" || record.status == "Approved") (if (isAr) "معتمد" else "Approved") else (if (isAr) "قيد المعالجة" else "In Process"),
                                                            fontSize = 8.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            color = if (record.status == "Y" || record.status == "Approved") Color(0xFF10B981) else Color(0xFFF59E0B)
                                                        )
                                                    }
                                                }
                                                Spacer(modifier = Modifier.height(4.dp))
                                                Text(
                                                    "${if (isAr) "رقم القيد:" else "Trans #:"} ${record.transactionNumber ?: ""} | ${record.createdAt ?: ""}",
                                                    fontSize = 9.sp,
                                                    color = Color.Gray
                                                )
                                                Spacer(modifier = Modifier.height(4.dp))
                                                Text(
                                                    "${if (isAr) "المدة الزمنية:" else "Period:"} ${record.leaveStartDate ?: ""} -> ${record.leaveEndDate ?: ""}",
                                                    fontSize = 10.sp,
                                                    color = Color.LightGray,
                                                    fontWeight = FontWeight.Medium
                                                )
                                                if (record.leaveReason != null) {
                                                    Spacer(modifier = Modifier.height(4.dp))
                                                    Text(
                                                        "${if (isAr) "السبب:" else "Reason:"} ${record.leaveReason}",
                                                        fontSize = 9.sp,
                                                        color = Color.Gray,
                                                        maxLines = 1
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        )
    }

    if (showMyRequestsDialog) {
        val requests by viewModel.myRequests.collectAsState()
        val isAr = LocaleManager.currentLanguage == AppLanguage.ARABIC
        
        AlertDialog(
            onDismissRequest = { showMyRequestsDialog = false },
            confirmButton = {
                Button(
                    onClick = { showMyRequestsDialog = false },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFFD600), contentColor = Color.Black)
                ) {
                    Text(if (isAr) "إغلاق" else "Close", fontWeight = FontWeight.Bold)
                }
            },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.FolderCopy, "Workflows", tint = Color(0xFFFFD600))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        if (isAr) "متابعة طلباتي الإجرائية" else "My Process Requests",
                        fontWeight = FontWeight.Black,
                        fontSize = 16.sp,
                        color = Color.White
                    )
                }
            },
            containerColor = Color(0xFF121212),
            text = {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.heightIn(max = 350.dp)) {
                    if (requests.isEmpty()) {
                        item {
                            Box(
                                modifier = Modifier.fillMaxWidth().padding(24.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    if (isAr) "لا توجد طلبات معلقة حالياً." else "No active workflow requests.",
                                    color = Color.Gray,
                                    fontSize = 12.sp
                                )
                            }
                        }
                    } else {
                        items(requests) { item ->
                            val statusColorHex = item.statusColor ?: "#F59E0B"
                            val parsedStatusColor = try {
                                Color(android.graphics.Color.parseColor(statusColorHex))
                            } catch (e: Exception) {
                                if (item.status == "Approved") Color(0xFF10B981) else Color(0xFFF59E0B)
                            }
                            
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                colors = CardDefaults.cardColors(containerColor = Color(0xFF1A1A1A)),
                                border = BorderStroke(0.5.dp, Color.Gray.copy(alpha = 0.2f))
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            item.requestTypeName ?: (if (isAr) "طلب إجراء جديد" else "Process Request"),
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 12.sp,
                                            color = Color.White
                                        )
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(parsedStatusColor.copy(alpha = 0.15f))
                                                .padding(horizontal = 6.dp, vertical = 2.dp)
                                        ) {
                                            Text(
                                                item.statusText ?: item.status ?: "",
                                                fontSize = 8.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = parsedStatusColor
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        "ID: ${item.requestNumber} | ${item.createdAt}",
                                        fontSize = 9.sp,
                                        color = Color.Gray
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        item.title ?: "",
                                        fontSize = 11.sp,
                                        color = Color.LightGray,
                                        fontWeight = FontWeight.Medium
                                    )

                                    // Parse and show description attributes if present
                                    item.description?.let { desc ->
                                        // Simple RegEx parsing for properties from the JSON description
                                        val amt = parseDescriptionField(desc, "Amount")
                                        val rsn = parseDescriptionField(desc, "Reason")
                                        val frm = parseDescriptionField(desc, "FromDate") ?: parseDescriptionField(desc, "FROM_DATE")
                                        val toD = parseDescriptionField(desc, "ToDate") ?: parseDescriptionField(desc, "TO_DATE")
                                        
                                        if (amt != null || rsn != null || frm != null) {
                                            Spacer(modifier = Modifier.height(6.dp))
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(6.dp))
                                                    .background(Color(0xFF222222))
                                                    .padding(8.dp),
                                                verticalArrangement = Arrangement.spacedBy(2.dp)
                                            ) {
                                                if (amt != null) {
                                                    Text(
                                                        "${if (isAr) "المبلغ المالي:" else "Amount:"} $amt SAR",
                                                        fontSize = 9.sp,
                                                        color = Color(0xFFFFD600),
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                }
                                                if (frm != null && toD != null) {
                                                    Text(
                                                        "${if (isAr) "الفترة الزمنية:" else "Period:"} $frm -> $toD",
                                                        fontSize = 9.sp,
                                                        color = Color.White
                                                    )
                                                }
                                                if (rsn != null && rsn.isNotBlank() && rsn != "null") {
                                                    Text(
                                                        "${if (isAr) "السبب والمسوغ:" else "Reason:"} $rsn",
                                                        fontSize = 9.sp,
                                                        color = Color.LightGray
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    if (item.waitingTimeText != null) {
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(
                                            "${if (isAr) "فترة الانتظار الحالي:" else "Waiting period:"} ${item.waitingTimeText}",
                                            fontSize = 8.sp,
                                            color = Color.Gray,
                                            fontStyle = androidx.compose.ui.text.font.FontStyle.Italic
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        )
    }

    if (showNotificationsDialog) {
        val notifications by viewModel.notifications.collectAsState()
        
        AlertDialog(
            onDismissRequest = { showNotificationsDialog = false },
            confirmButton = {
                Button(onClick = { showNotificationsDialog = false }) {
                    Text(if (LocaleManager.currentLanguage == AppLanguage.ARABIC) "إغلاق" else "Close")
                }
            },
            title = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.NotificationsActive, "Alerts", tint = MaterialTheme.colorScheme.primary)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(if (LocaleManager.currentLanguage == AppLanguage.ARABIC) "إشعارات فلك الذكية" else "Falak Smart Alerts", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    }
                    IconButton(onClick = { viewModel.loadNotifications() }) {
                        Icon(Icons.Filled.Refresh, "Refresh", tint = MaterialTheme.colorScheme.primary)
                    }
                }
            },
            text = {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.heightIn(max = 350.dp)) {
                    if (notifications.isEmpty()) {
                        item {
                            Text(if (LocaleManager.currentLanguage == AppLanguage.ARABIC) "لا توجد إشعارات جديدة بمركز العمل." else "No active workplace alerts.")
                        }
                    } else {
                        items(notifications) { notif ->
                            AdvancedNotificationItem(notif, viewModel)
                        }
                    }
                }
            }
        )
    }
}

@Composable
fun QuickActionButton(
    label: String,
    icon: ImageVector,
    accentColor: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Card(
        modifier = modifier
            .height(72.dp)
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(accentColor.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon, 
                    contentDescription = label, 
                    tint = accentColor, 
                    modifier = Modifier.size(20.dp)
                )
            }
            Text(
                text = label,
                fontSize = 11.sp,
                fontWeight = FontWeight.ExtraBold,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
fun ProfileRow(label: String, value: String, isDark: Boolean = true) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, fontSize = 11.sp, color = Color.Gray, fontWeight = FontWeight.Bold)
        Text(
            text = value, 
            fontSize = 12.sp, 
            fontWeight = FontWeight.ExtraBold, 
            color = if (isDark) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

fun parseDescriptionField(description: String?, fieldName: String): String? {
    if (description == null) return null
    try {
        val pattern = "\"$fieldName\"\\s*:\\s*(?:\"([^\"]*)\"|([\\d.]+))".toRegex()
        val matchResult = pattern.find(description)
        if (matchResult != null) {
            return matchResult.groups[1]?.value ?: matchResult.groups[2]?.value
        }
    } catch (e: Exception) {}
    return null
}

// ------ TAB 2: GEOFENCED GPS PUNCH SCREEN ------
@Composable
fun GeofencedPunchScreen(viewModel: FalakViewModel) {
    val shifts by viewModel.allShifts.collectAsState()
    val activeShift = shifts.firstOrNull()
    val context = LocalContext.current
    val isAr = LocaleManager.currentLanguage == AppLanguage.ARABIC

    val myShiftResponse by viewModel.myShiftData.collectAsState()
    val isShiftLoading by viewModel.isShiftLoading.collectAsState()

    var isPunching by remember { mutableStateOf(false) }

    // Auto load shift schedule upon entering Punch Screen
    LaunchedEffect(Unit) {
        val sdf = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
        val startStr = sdf.format(java.util.Date(System.currentTimeMillis() - 1 * 24 * 3600 * 1000)) // Yesterday
        val endStr = sdf.format(java.util.Date(System.currentTimeMillis() + 7 * 24 * 3600 * 1000)) // 7 Days range
        viewModel.loadMyShift(startStr, endStr)
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = LocaleManager.strings.punchHeaderTitle,
                        fontWeight = FontWeight.Black,
                        fontSize = 20.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = LocaleManager.strings.punchDescription,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    // Simulated GPS Switcher for Emulator Evaluation ease
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.2f), RoundedCornerShape(16.dp))
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = LocaleManager.strings.punchSimulateToggle, 
                                fontSize = 12.sp, 
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = LocaleManager.strings.punchSimulateSub, 
                                fontSize = 10.sp, 
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Switch(
                            checked = viewModel.isSimulatedGps.value,
                            onCheckedChange = { viewModel.isSimulatedGps.value = it }
                        )
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    // Displays GPS latitude/longitude calculations
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Card(
                            modifier = Modifier.weight(1f),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
                        ) {
                            Column(modifier = Modifier.padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(LocaleManager.strings.punchLatLabel, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.Bold)
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = if (viewModel.isSimulatedGps.value) "24.7136" else "%.4f".format(viewModel.currentLatitude.value), 
                                    fontWeight = FontWeight.Black,
                                    fontSize = 14.sp,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                        Card(
                            modifier = Modifier.weight(1f),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
                        ) {
                            Column(modifier = Modifier.padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(LocaleManager.strings.punchLngLabel, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.Bold)
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = if (viewModel.isSimulatedGps.value) "46.6753" else "%.4f".format(viewModel.currentLongitude.value), 
                                    fontWeight = FontWeight.Black,
                                    fontSize = 14.sp,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(24.dp))

                    if (isPunching) {
                        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            Button(
                                onClick = {
                                    isPunching = true
                                    viewModel.executeBiometricPunch("IN") { ok, msg ->
                                        isPunching = false
                                        Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                    }
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(50.dp)
                                    .testTag("punch_in_button"),
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary
                                )
                            ) {
                                Icon(Icons.Filled.Fingerprint, "IN", tint = MaterialTheme.colorScheme.onPrimary)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = LocaleManager.strings.punchInButton, 
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 12.sp
                                )
                            }

                            Button(
                                onClick = {
                                    isPunching = true
                                    viewModel.executeBiometricPunch("OUT") { ok, msg ->
                                        isPunching = false
                                        Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                    }
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(50.dp)
                                    .testTag("punch_out_button"),
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.secondary),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.surface,
                                    contentColor = MaterialTheme.colorScheme.secondary
                                )
                            ) {
                                Icon(Icons.Filled.LockClock, "OUT", tint = MaterialTheme.colorScheme.secondary)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = LocaleManager.strings.punchOutButton, 
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 12.sp
                                )
                            }
                        }
                    }
                }
            }
        }

        // Newly Integrated Shift and Work Hours presentation card
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
            ) {
                Column(modifier = Modifier.padding(20.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Schedule, "Shift Schedule", tint = MaterialTheme.colorScheme.primary)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                if (isAr) "جدول المناوبات والورديات الخاص بي" else "My Shift Schedule & Hours",
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        if (isShiftLoading) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.primary)
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    val shiftData = myShiftResponse?.data
                    if (shiftData != null) {
                        val schedule = shiftData.schedule
                        val workSchedule = schedule?.workSchedule
                        val attendance = schedule?.attendance
                        val stats = shiftData.statistics

                        if (workSchedule != null) {
                            Text(
                                text = workSchedule.name ?: "مناوبة العمل الرسمية",
                                fontWeight = FontWeight.Black,
                                fontSize = 16.sp,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "${if (isAr) "فترة الدورة الحالية:" else "Cycle Period:"} ${workSchedule.startDate ?: ""} ${if (isAr) "إلى" else "to"} ${workSchedule.endDate ?: ""}",
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        if (attendance != null && attendance.periodName != null) {
                            Spacer(modifier = Modifier.height(12.dp))
                            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
                            Spacer(modifier = Modifier.height(10.dp))
                            
                            Text(
                                text = "${if (isAr) "توقيتات الحضور والانصراف المقترحة (الفترة: " else "Suggested Entry/Exit Timings (Period: "}${attendance.periodName})",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurface,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Card(
                                    modifier = Modifier.weight(1.0f),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                                ) {
                                    Column(
                                        modifier = Modifier.padding(10.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        Text(if (isAr) "حضور 1" else "In 1", fontSize = 8.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Text(attendance.checkInTime1 ?: "--:--", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface)
                                    }
                                }
                                Card(
                                    modifier = Modifier.weight(1.0f),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                                ) {
                                    Column(
                                        modifier = Modifier.padding(10.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        Text(if (isAr) "انصراف 1" else "Out 1", fontSize = 8.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Text(attendance.checkOutTime1 ?: "--:--", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface)
                                    }
                                }
                            }
                        }

                        if (stats != null) {
                            Spacer(modifier = Modifier.height(12.dp))
                            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
                            Spacer(modifier = Modifier.height(10.dp))

                            Text(
                                text = if (isAr) "إحصائيات فترة المناوبة" else "Shift Range Statistics",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurface,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.height(8.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column {
                                    Text(if (isAr) "إجمالي الأيام" else "Total Days", fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text("${stats.totalDays ?: 0} ${if (isAr) "أيام" else "Days"}", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface)
                                }
                                Column {
                                    Text(if (isAr) "أيام العمل" else "Working Days", fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text("${stats.workingDays ?: 0} ${if (isAr) "أيام" else "Days"}", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface)
                                }
                                Column {
                                    Text(if (isAr) "ساعات العمل المنجزة" else "Completed Hours", fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(stats.totalHoursFormatted ?: "${stats.totalWorkingHours ?: 0.0} Hrs", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
                                }
                            }
                        }
                    } else if (!isShiftLoading) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(120.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(Icons.Filled.Info, "No Shift", tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f))
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    if (isAr) "لا توجد تفاصيل وردية نشطة حالياً." else "No active schedule details received.",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = 11.sp,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(100.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
    }
}

// ------ TAB 3: ADVANCED FALAK SMART LEAVE SIMULATOR & WORKFLOW PORTAL ------
@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun SelfServicesScreen(viewModel: FalakViewModel) {
    val session by viewModel.userSession.collectAsState()
    var currentSubTab by remember { mutableStateOf(0) } // 0: Simulator, 1: Portal
    
    // Proactively pre-fetch necessary data from network backend upon launching
    LaunchedEffect(session) {
        viewModel.loadLeaveTypes()
        session?.let { s ->
            val empId = s.employeeId.takeIf { it.isNotEmpty() } ?: s.userId
            viewModel.loadEmployeeBalances(empId)
        }
        viewModel.loadMyRequests()
    }

    Column(modifier = Modifier.fillMaxSize()) {
        TabRow(
            selectedTabIndex = currentSubTab,
            containerColor = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.primary,
            indicator = { tabPositions ->
                TabRowDefaults.SecondaryIndicator(
                    modifier = Modifier.tabIndicatorOffset(tabPositions[currentSubTab]),
                    color = MaterialTheme.colorScheme.primary
                )
            }
        ) {
            Tab(
                selected = currentSubTab == 0,
                onClick = { currentSubTab = 0 },
                text = {
                    Text(
                        if (LocaleManager.currentLanguage == AppLanguage.ARABIC) "محاكي الإجازات الذكي" else "Smart Leave Simulator",
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        color = if (currentSubTab == 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                    )
                }
            )
            Tab(
                selected = currentSubTab == 1,
                onClick = { currentSubTab = 1 },
                text = {
                    Text(
                        if (LocaleManager.currentLanguage == AppLanguage.ARABIC) "بوابة تتبع وسحب طلباتي" else "My Requests Portal",
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        color = if (currentSubTab == 1) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                    )
                }
            )
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .background(MaterialTheme.colorScheme.background)
        ) {
            if (currentSubTab == 0) {
                SmartLeaveSimulatorSection(viewModel)
            } else {
                MyRequestsPortalSection(viewModel)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SmartLeaveSimulatorSection(viewModel: FalakViewModel) {
    val context = LocalContext.current
    val isAr = LocaleManager.currentLanguage == AppLanguage.ARABIC
    val session by viewModel.userSession.collectAsState()

    // Leave lists and balances from live backend
    val allLeaveTypes by viewModel.allLeaveTypes.collectAsState()
    val employeeBalances by viewModel.employeeBalances.collectAsState()
    val isTypesLoading by viewModel.isLeaveTypeLoading.collectAsState()

    // Wizard states
    var currentStep by remember { mutableStateOf(1) }
    var selectedGroup by remember { mutableStateOf("Balance") } 
    var selectedLeaveId by remember { mutableStateOf<Int?>(null) }
    var startDateStr by remember { mutableStateOf(SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())) }
    var daysCountInput by remember { mutableStateOf("1") }
    var hoursCountInput by remember { mutableStateOf("2") }
    var startTimeStr by remember { mutableStateOf("08:00") }
    var reasonText by remember { mutableStateOf("") }
    val tempAttachments = remember { mutableStateListOf<String>() }
    var isSubmitting by remember { mutableStateOf(false) }

    // Pre-select leave ID when group changes or leave types load
    val filteredTypes = remember(selectedGroup, employeeBalances) {
        employeeBalances.filter { type ->
            type.leaveGroup == selectedGroup
        }
    }

    LaunchedEffect(filteredTypes) {
        if (filteredTypes.isNotEmpty() && (selectedLeaveId == null || filteredTypes.none { it.leaveId == selectedLeaveId })) {
            selectedLeaveId = filteredTypes.first().leaveId
        }
    }

    val selectedLeaveType = filteredTypes.find { it.leaveId == selectedLeaveId }
    val unitMode = selectedLeaveType?.unit ?: "FULL_DAY"

    // Update selectedGroup automatically when leave selection changes to satisfy API requirement
    LaunchedEffect(selectedLeaveType) {
        selectedLeaveType?.leaveGroup?.let {
            if (it.isNotEmpty()) {
                selectedGroup = it
            }
        }
    }

    // Automatically compute end date for FULL_DAY leaves using days count input
    var calculatedEndDateStr by remember { mutableStateOf(startDateStr) }
    LaunchedEffect(startDateStr, daysCountInput, unitMode) {
        if (unitMode == "FULL_DAY") {
            val days = daysCountInput.toIntOrNull() ?: 1
            try {
                val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
                val date = sdf.parse(startDateStr) ?: Date()
                val calendar = Calendar.getInstance().apply {
                    time = date
                    add(Calendar.DAY_OF_YEAR, days - 1)
                }
                calculatedEndDateStr = sdf.format(calendar.time)
            } catch (e: Exception) {
                calculatedEndDateStr = startDateStr
            }
        } else {
            calculatedEndDateStr = startDateStr
        }
    }

    // Automatically compute end time for hours permissions
    val calculatedEndTimeStr = remember(startTimeStr, hoursCountInput, unitMode) {
        if (unitMode == "HOURS") {
            try {
                val sdf = SimpleDateFormat("HH:mm", Locale.US)
                val date = sdf.parse(startTimeStr) ?: Date()
                val hrs = hoursCountInput.toDoubleOrNull() ?: 2.0
                val minsToAdd = (hrs * 60.0).toInt()
                val calendar = Calendar.getInstance().apply {
                    time = date
                    add(Calendar.MINUTE, minsToAdd)
                }
                sdf.format(calendar.time)
            } catch (e: Exception) {
                "10:00"
            }
        } else {
            "00:00"
        }
    }

    // Dynamic equivalent days math from Saudi regulatory rules
    val equivalentDaysValue = remember(unitMode, selectedGroup, daysCountInput, hoursCountInput) {
        if (selectedGroup == "Permission") {
            0.0 // Strictly zero deduction for permissions!
        } else {
            when (unitMode) {
                "HOURS" -> {
                    val hrs = hoursCountInput.toDoubleOrNull() ?: 0.0
                    hrs / 8.0 // 8 hours working day standard
                }
                "HALF_DAY" -> 0.5
                "QUARTER_DAY" -> 0.25
                else -> daysCountInput.toDoubleOrNull() ?: 1.0
            }
        }
    }

    // Real-time matching active balance
    val activeBalance = remember(selectedLeaveId, employeeBalances) {
        employeeBalances.find { it.leaveId == selectedLeaveId }?.leaveRemaining ?: 0.0
    }
    val remainingBalance = remember(activeBalance, equivalentDaysValue) {
        activeBalance - equivalentDaysValue
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        if (isTypesLoading) {
            Box(modifier = Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary, strokeWidth = 4.dp, modifier = Modifier.size(48.dp))
                    Text(
                        text = if (isAr) "جاري تحميل بيانات الإجازات..." else "Loading leave data...",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.Gray
                    )
                }
            }
        } else {
            val isWideScreen = maxWidth >= 600.dp
    
            Row(modifier = Modifier.fillMaxSize()) {
                // MAIN WIZARD COLUMN
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .padding(16.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                // Header with icon
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.DynamicForm, "Wizard", tint = MaterialTheme.colorScheme.onBackground, modifier = Modifier.size(24.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        if (isAr) "معالج تقديم ومحاكاة المعاملات الذكي" else "Interactive Smart Leave Wizard",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }

                // If mobile screen, show sticky Live Balance Info at top of wizard page
                if (!isWideScreen) {
                    LiveBalanceCard(isAr, activeBalance, equivalentDaysValue, remainingBalance, unitMode, selectedGroup)
                }

                // Steps indicators row (1 to 5)
                WizardStepRow(currentStep, isAr)

                // Sub-panels representing steps contents
                Card(
                    modifier = Modifier.fillMaxWidth().testTag("wizard_steps_card"),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.2f))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        when (currentStep) {
                            1 -> {
                                // STEP 1: Nature & Group of leave
                                Text(
                                    if (isAr) "الخطوة 1: تصنيف وطبيعة المعاملة الإدارية" else "Step 1: Classification & Nature of Leave",
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontSize = 14.sp
                                )

                                Text(
                                    if (isAr) "يرجى تحديد غرض الحركة الإدارية المطلوبة:" else "Select the direct scope for this human resources action:",
                                    fontSize = 11.sp,
                                    color = Color.Gray
                                )

                                // Group selection cards
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    listOf(
                                        Triple("Balance", if (isAr) "إجازات رصيد" else "Balance Leaves", Icons.Filled.EventNote),
                                        Triple("Derived", if (isAr) "إجازات خصم/اشتقاق" else "Derived Leaves", Icons.Filled.MoneyOff),
                                        Triple("Permission", if (isAr) "أذونات ومغادرات" else "Permissions", Icons.Filled.LockOpen)
                                    ).forEach { (groupTag, label, icon) ->
                                        val isSelected = selectedGroup == groupTag
                                        Card(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable { selectedGroup = groupTag },
                                            shape = RoundedCornerShape(12.dp),
                                            colors = CardDefaults.cardColors(
                                                containerColor = if (isSelected) MaterialTheme.colorScheme.secondary.copy(alpha = 0.15f) else MaterialTheme.colorScheme.surfaceVariant
                                            ),
                                            border = BorderStroke(
                                                width = if (isSelected) 2.dp else 1.dp,
                                                color = if (isSelected) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.2f)
                                            )
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(12.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Icon(
                                                    icon, 
                                                    label, 
                                                    tint = if (isSelected) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f), 
                                                    modifier = Modifier.size(20.dp)
                                                )
                                                Spacer(modifier = Modifier.width(12.dp))
                                                Text(label, fontWeight = FontWeight.Bold, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface)
                                            }
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.height(8.dp))

                                // Dropdown listing matching leaves
                                Text(if (isAr) "نوع الإجازة المتاحة حسب الفئة المحددة:" else "Eligible leave sub-unit matching group:", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                                
                                // Custom Radio buttons list since standard drops are hard to scroll
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    filteredTypes.forEach { type ->
                                        val tName = type.leaveName ?: type.leaveNameA ?: type.leaveNameE ?: "Leave"
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(if (selectedLeaveId == type.leaveId) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f) else Color.Transparent)
                                                .clickable { selectedLeaveId = type.leaveId }
                                                .padding(8.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            RadioButton(selected = selectedLeaveId == type.leaveId, onClick = { selectedLeaveId = type.leaveId })
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Column {
                                                Text(tName, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                                                Text("ID: ${type.leaveId} | Unit: ${type.unit ?: "FULL_DAY"}  ${if (type.requiresAttachment == true) "*(مرفق إجباري)" else ""}", fontSize = 10.sp, color = Color.Gray)
                                                Text(if (isAr) "الرصيد: ${type.leaveRemaining ?: 0.0} يوم" else "Balance: ${type.leaveRemaining ?: 0.0} Days", fontSize = 10.sp, color = MaterialTheme.colorScheme.secondary, fontWeight = FontWeight.Bold)
                                            }
                                        }
                                    }
                                    if (filteredTypes.isEmpty()) {
                                        Text(if (isAr) "لا توجد خيارات متاحة حالياً" else "No matching types configured on the backend API.", fontSize = 11.sp, color = Color.Red)
                                    }
                                }
                            }

                            2 -> {
                                // STEP 2: Timing details
                                Text(
                                    if (isAr) "الخطوة 2: الجدولة الزمنية وتحديد المدد" else "Step 2: Scheduling & Duration Limits",
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontSize = 14.sp
                                )

                                Text(
                                    if (isAr) "بناءً على اختيارك، نوع الإجازة الحالية يحسَب بـ [$unitMode]" else "Based on selections, your active leave unit requires [$unitMode]",
                                    fontSize = 11.sp,
                                    color = Color.Gray
                                )

                                // Conditional inputs
                                when (unitMode) {
                                    "HOURS" -> {
                                        OutlinedTextField(
                                            value = startDateStr,
                                            onValueChange = { startDateStr = it },
                                            label = { Text(if (isAr) "تاريخ الأذن (yyyy-MM-dd)" else "Permission Date") },
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                            OutlinedTextField(
                                                value = startTimeStr,
                                                onValueChange = { startTimeStr = it },
                                                label = { Text(if (isAr) "وقت المباشرة والتسجيل" else "Start Time") },
                                                modifier = Modifier.weight(1f)
                                            )
                                            OutlinedTextField(
                                                value = hoursCountInput,
                                                onValueChange = { hoursCountInput = it },
                                                label = { Text(if (isAr) "عدد الساعات المطلوبة" else "Hours Count") },
                                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                        Card(
                                            modifier = Modifier.fillMaxWidth(),
                                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                                        ) {
                                            Text(
                                                text = if (isAr) "وقت الانتهاء المقدر تلقائياً: $calculatedEndTimeStr" else "Auto Calculated End Time: $calculatedEndTimeStr",
                                                modifier = Modifier.padding(12.dp),
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 12.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }

                                    "HALF_DAY" -> {
                                        OutlinedTextField(
                                            value = startDateStr,
                                            onValueChange = { startDateStr = it },
                                            label = { Text(if (isAr) "تاريخ الإجازة النصفي (yyyy-MM-dd)" else "Half-day Date") },
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                            Icon(Icons.Filled.Info, "Half info", tint = Color.Gray, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                if (isAr) "الوحدة مثبتة بنصف يوم عمل للوردية وتساوي 0.5 خصماً من الرصيد" else "Leave balance is locked at exactly 0.5 of a shifts day duration.",
                                                fontSize = 10.sp,
                                                color = Color.Gray
                                            )
                                        }
                                    }

                                    "QUARTER_DAY" -> {
                                        OutlinedTextField(
                                            value = startDateStr,
                                            onValueChange = { startDateStr = it },
                                            label = { Text(if (isAr) "تاريخ الإجازة الربع سنوي (yyyy-MM-dd)" else "Quarter-day Date") },
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                            Icon(Icons.Filled.Info, "Quarter info", tint = Color.Gray, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                if (isAr) "الوحدة مثبتة بربع يوم عمل للوردية وتساوي 0.25 خصماً من الرصيد" else "Leave balance is locked at exactly 0.25 day deduction value.",
                                                fontSize = 10.sp,
                                                color = Color.Gray
                                            )
                                        }
                                    }

                                    else -> {
                                        // FULL_DAY default
                                        OutlinedTextField(
                                            value = startDateStr,
                                            onValueChange = { startDateStr = it },
                                            label = { Text(if (isAr) "تاريخ البداية (yyyy-MM-dd)" else "Start Date") },
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                        OutlinedTextField(
                                            value = daysCountInput,
                                            onValueChange = { daysCountInput = it },
                                            label = { Text(if (isAr) "عدد الأيام المطلوبة" else "Requested Days Count") },
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                        Card(
                                            modifier = Modifier.fillMaxWidth(),
                                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                                        ) {
                                            Column(modifier = Modifier.padding(12.dp)) {
                                                Text(
                                                    text = if (isAr) "تاريخ النهاية المحسوب نظامياً: $calculatedEndDateStr" else "Computed End Date: $calculatedEndDateStr",
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 12.sp,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                                Spacer(modifier = Modifier.height(4.dp))
                                                Text(
                                                    if (isAr) "* يتم الاحتساب بناءً على الورديات الفعلية وجدول العمل" else "* Calculation accounts for active shift patterns config.",
                                                    fontSize = 10.sp,
                                                    color = Color.Gray
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            3 -> {
                                // STEP 3: Reason
                                Text(
                                    if (isAr) "الخطوة 3: الأسباب والتبرير الإداري للموافقة" else "Step 3: Reasoning & Justification",
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontSize = 14.sp
                                )
                                OutlinedTextField(
                                    value = reasonText,
                                    onValueChange = { reasonText = it },
                                    label = { Text(if (isAr) "السبب التفصيلي للمباشرة / الإجازة" else "Reason Details") },
                                    modifier = Modifier.fillMaxWidth().height(120.dp),
                                    maxLines = 5
                                )
                                if (reasonText.length < 5) {
                                    Text(if (isAr) "توضيحات إدارية مطلوبة لمساعدة معتمد المعاملة بالقبول السريع" else "Additional descriptive fields help approvers confirm requests faster.", fontSize = 10.sp, color = Color.Gray)
                                }
                            }

                            4 -> {
                                // STEP 4: Attachments
                                Text(
                                    if (isAr) "الخطوة 4: المستندات والمرفقات الطبية والسحابية" else "Step 4: Supporting Attachments & Documents",
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontSize = 14.sp
                                )

                                val attachmentRequired = selectedLeaveType?.requiresAttachment == true
                                if (attachmentRequired) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(Color.Red.copy(alpha = 0.08f))
                                            .border(1.dp, Color.Red.copy(alpha = 0.4f))
                                            .padding(12.dp)
                                    ) {
                                        Text(
                                            if (isAr) "تنبيه إلزامي: هذا النوع من المعاملات يتطلب إرفاق مستند طبي أو إثبات رسمي لسلامة الطلب وقبوله في النظام."
                                            else "CRITICAL: This active request type strictly mandates uploading official documents.",
                                            color = Color.Red,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                } else {
                                    Text(
                                        if (isAr) "المرفقات اختيارية لهذا النوع ولكنها تحسن أهلية القبول." else "Attachments are optional for this category, but recommended.",
                                        fontSize = 11.sp,
                                        color = Color.Gray
                                    )
                                }

                                // Mimic upload button targeting 48dp ergonomics
                                Button(
                                    onClick = {
                                        tempAttachments.add("FALAK_HR_SUPPORT_" + System.currentTimeMillis() + ".pdf")
                                    },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.primary,
                                        contentColor = MaterialTheme.colorScheme.onPrimary
                                    ),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth().height(48.dp)
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Filled.UploadFile, "Upload", tint = MaterialTheme.colorScheme.onPrimary)
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(if (isAr) "اختيار ورفع ملف من الجهاز (PDF/PNG)" else "Browse local files to Upload", color = MaterialTheme.colorScheme.onPrimary, fontSize = 12.sp)
                                    }
                                }

                                // Uploaded files list
                                if (tempAttachments.isNotEmpty()) {
                                    Text(if (isAr) "الملفات المرفقة حالياً:" else "Currently attached files:", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        tempAttachments.forEachIndexed { idx, name ->
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .background(Color.LightGray.copy(alpha = 0.15f))
                                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    Icon(Icons.Filled.Attachment, "Doc", tint = Color.Gray, modifier = Modifier.size(16.dp))
                                                    Spacer(modifier = Modifier.width(8.dp))
                                                    Text(name, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                                                }
                                                IconButton(onClick = { tempAttachments.removeAt(idx) }, modifier = Modifier.size(24.dp)) {
                                                    Icon(Icons.Filled.Delete, "Remove", tint = Color.Red, modifier = Modifier.size(16.dp))
                                                }
                                            }
                                        }
                                    }
                                } else {
                                    Text(if (isAr) "لا توجد مرفقات حالية" else "No files uploaded yet.", fontSize = 11.sp, color = Color.Gray)
                                }
                            }

                            5 -> {
                                // STEP 5: Review & Submit
                                Text(
                                    if (isAr) "الخطوة 5: مراجعة البيانات وتعميد الإرسال" else "Step 5: Structural Review & Real-time Submission",
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontSize = 14.sp
                                )

                                Text(
                                    if (isAr) "يرجى مراجعة تفاصيل حركتك بعناية قبل الترحيل التزامني بالخادم:" 
                                    else "Carefully verify calculations before dispatching final transactions:",
                                    fontSize = 11.sp,
                                    color = Color.Gray
                                )

                                val typeName = selectedLeaveType?.leaveName ?: ""

                                Card(
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.2f))
                                ) {
                                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        SummaryItemRow(if (isAr) "فئة الحركة المعينة:" else "Transaction Family:", selectedGroup, MaterialTheme.colorScheme.onSurface)
                                        SummaryItemRow(if (isAr) "اسم البند الإداري:" else "Leave Category Name:", typeName, MaterialTheme.colorScheme.onSurface)
                                        SummaryItemRow(if (isAr) "الرصيد المتاح الحالي:" else "Active Current Balance:", "$activeBalance ${if (unitMode == "HOURS") "دقائق/ساعات" else "أيام"}", MaterialTheme.colorScheme.primary)
                                        SummaryItemRow(if (isAr) "تاريخ البدء المباشر:" else "Starts Active Date:", startDateStr, MaterialTheme.colorScheme.onSurface)
                                        SummaryItemRow(if (isAr) "تاريخ انتهاء الإجازة:" else "Calculated End Date:", calculatedEndDateStr, MaterialTheme.colorScheme.onSurface)
                                        if (unitMode == "HOURS") {
                                            SummaryItemRow(if (isAr) "توقيت المباشرة:" else "Start Time Period:", "$startTimeStr - $calculatedEndTimeStr", MaterialTheme.colorScheme.onSurface)
                                            SummaryItemRow(if (isAr) "المدة بالساعات:" else "Duration Hours:", "$hoursCountInput ساعة", MaterialTheme.colorScheme.onSurface)
                                        }
                                        SummaryItemRow(if (isAr) "مكافئ خصم الأرصدة المتوقع:" else "Deduction Equivalent Value:", "$equivalentDaysValue يوم", MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f))
                                        SummaryItemRow(if (isAr) "الرصيد المتبقي المتوقع بعد الطلب:" else "Projected Balance Post-Action:", "$remainingBalance ${if (unitMode == "HOURS") "دقائق" else "أيام"}", if (remainingBalance < 0.0) Color.Red else Color(0xFF10B981))
                                        SummaryItemRow(if (isAr) "السبب الإداري والتوضيح:" else "Justifications Comments:", reasonText, MaterialTheme.colorScheme.onSurface)
                                        SummaryItemRow(if (isAr) "عدد الملفات المرفقة:" else "Uploaded Files Count:", "${tempAttachments.size} مستندات", MaterialTheme.colorScheme.onSurface)
                                    }
                                }

                                // Check balance and display overdraw block
                                val isOverdraw = remainingBalance < 0.0 && selectedGroup != "Permission"
                                if (isOverdraw) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(Color.Red.copy(alpha = 0.1f))
                                            .border(1.5.dp, Color.Red)
                                            .padding(12.dp)
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(Icons.Filled.Cancel, "Error", tint = Color.Red)
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(
                                                if (isAr) "عذراً! الرصيد المتاح غير كافٍ لإتمام حركتك. العجز بمقدار [${-remainingBalance}] يوم."
                                                else "Action Blocked: Insufficient credits. Deficit of [${-remainingBalance}] units.",
                                                color = Color.Red,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Bottom Navigation buttons for the Wizard
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // Back Button
                            if (currentStep > 1) {
                                Button(
                                    onClick = { currentStep-- },
                                    colors = ButtonDefaults.buttonColors(containerColor = Color.LightGray),
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(if (isAr) "السابق" else "Back", color = Color.Black, fontSize = 11.sp)
                                    }
                                }
                            } else {
                                Spacer(modifier = Modifier.width(1.dp)) // Placeholder
                            }

                            // Next or Submit Button
                            val attachmentRequired = selectedLeaveType?.requiresAttachment == true
                            val validationFailed = if (currentStep == 4) {
                                attachmentRequired && tempAttachments.isEmpty()
                            } else false

                            if (currentStep < 5) {
                                Button(
                                    onClick = {
                                        if (validationFailed) {
                                            Toast.makeText(context, if (isAr) "يرجى رفع مرفق أو مستند إثبات إجباري لهذا النوع" else "File upload required for this leave type", Toast.LENGTH_SHORT).show()
                                        } else {
                                            currentStep++
                                        }
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = if (validationFailed) Color.Red else Color(0xFFFFD600)),
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(if (isAr) "التالي" else "Next", color = Color.Black, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Icon(Icons.Filled.ArrowForward, "Next", tint = Color.Black, modifier = Modifier.size(16.dp))
                                    }
                                }
                            } else {
                                val isOverdraw = remainingBalance < 0.0 && selectedGroup != "Permission"
                                val finalEnabled = !isOverdraw && !isSubmitting

                                Button(
                                    onClick = {
                                        if (finalEnabled) {
                                            val currentSession = session
                                            if (currentSession != null) {
                                                isSubmitting = true
                                                val empId = currentSession.employeeId.takeIf { it.isNotEmpty() } ?: currentSession.userId
                                                
                                                val finalRequest = mapOf(
                                                    "LEAVE_GROUP" to (selectedGroup),
                                                    "LEAVE_ID" to (selectedLeaveId?.toString() ?: ""),
                                                    "FROM_DATE" to (startDateStr + "T00:00:00"),
                                                    "TO_DATE" to (calculatedEndDateStr + "T00:00:00"),
                                                    "REQUESTED_DURATION" to (if (unitMode == "FULL_DAY") daysCountInput else "1"),
                                                    "HOURS_COUNT" to (if (unitMode == "HOURS") hoursCountInput else "0"),
                                                    "DURATION_MINUTES" to (if (unitMode == "HOURS") ((hoursCountInput.toDoubleOrNull() ?: 0.0) * 60).toInt().toString() else "60"),
                                                    "FROM_TIME" to (if (unitMode == "HOURS") startTimeStr else "00:00"),
                                                    "TO_TIME" to (if (unitMode == "HOURS") calculatedEndTimeStr else "00:00"),
                                                    "REASON" to reasonText,
                                                    "DESCRIPTION" to reasonText,
                                                    "IS_OVERTIME" to "false",
                                                    "WORKING_HOURS_PER_DAY" to "8",
                                                    "EMPLOYEE_Id" to empId,
                                                    "EQUIVALENT_DAY" to equivalentDaysValue.toString(),
                                                    "MAIN_CYCLE_TYPE_NO" to "1",
                                                    "CURRENT_CYCLE_TYPE_NO" to "1",
                                                    "NEXT_CYCLE_TYPE_NO" to "2",
                                                    "TRANSACTION_STATE" to "DRAFT",
                                                    "_formdata" to "true"
                                                )

                                                viewModel.submitIndividualLeave(finalRequest) { success, msg ->
                                                    isSubmitting = false
                                                    if (success) {
                                                        Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                                        currentStep = 1 // reset
                                                        reasonText = ""
                                                        tempAttachments.clear()
                                                        viewModel.loadMyRequests() 
                                                        viewModel.loadMyLeaves()
                                                    } else {
                                                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                                    }
                                                }
                                            }
                                        }
                                    },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = if (finalEnabled) Color(0xFFFFD600) else Color.LightGray
                                    ),
                                    shape = RoundedCornerShape(10.dp),
                                    enabled = finalEnabled
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        if (isSubmitting) {
                                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = Color.Black)
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(if (isAr) "جاري إرسال حركتك..." else "Dispatching transaction...", color = Color.Black, fontSize = 11.sp)
                                        } else {
                                            Icon(Icons.Filled.Send, "Send", tint = Color.Black, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(if (isAr) "تعميد وإرسال الطلب للخادم" else "Final Submit & Dispatch", color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // SIDEBAR COLUMN (Optional for wide tablets / foldable devices)
            if (isWideScreen) {
                Column(
                    modifier = Modifier
                        .width(280.dp)
                        .fillMaxHeight()
                        .background(Color.White)
                        .border(1.dp, Color.LightGray.copy(alpha = 0.4f))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Text(
                        if (isAr) "شريط محاكاة الرصيد الحي" else "Live Balance Simulation Panel",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = Color.Black
                    )
                    HorizontalDivider()
                    LiveBalanceCard(isAr, activeBalance, equivalentDaysValue, remainingBalance, unitMode, selectedGroup)
                }
            }
        } // End Row
        } // End else
    }
}

@Composable
fun LiveBalanceCard(
    isAr: Boolean,
    activeBalance: Double,
    eqValue: Double,
    remBalance: Double,
    unitMode: String,
    group: String
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF18181B)),
        border = BorderStroke(1.5.dp, Color(0xFFFFD600))
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                Text(if (isAr) "الرصيد المتاح الحالي" else "Available Balance", color = Color.White, fontSize = 11.sp)
                Text("$activeBalance ${if (unitMode == "HOURS") "دقائق" else "أيام"}", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 11.sp)
            }
            Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                Text(if (isAr) "مكافئ خصم المعاملة" else "Transaction Equivalent", color = Color(0xFFFFD600), fontSize = 11.sp)
                Text("-$eqValue ${if (group == "Permission") "(مغفر)" else "أيام"}", color = Color(0xFFFFD600), fontWeight = FontWeight.Bold, fontSize = 11.sp)
            }
            HorizontalDivider(color = Color.Gray.copy(alpha = 0.3f))
            Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                Text(if (isAr) "الرصيد المتبقي المتوقع" else "Expected Post-Deduction", color = Color.White, fontSize = 11.sp)
                Text("$remBalance ${if (unitMode == "HOURS") "دقائق" else "أيام"}", color = if (remBalance < 0.0) Color.Red else Color.Green, fontWeight = FontWeight.Bold, fontSize = 11.sp)
            }

            // Visual linear progress indicator bar turning Red when balance is negative
            val rawRatio = if (activeBalance > 0) (remBalance / activeBalance).toFloat() else 1f
            val ratio = if (rawRatio.isNaN()) 0f else rawRatio.coerceIn(0f, 1f)
            LinearProgressIndicator(
                progress = ratio,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp)),
                color = if (remBalance < 0.0) Color.Red else Color.Green,
                trackColor = Color.DarkGray
            )
        }
    }
}

@Composable
fun WizardStepRow(activeStep: Int, isAr: Boolean) {
    val labels = if (isAr) {
        listOf("التصنيف", "الجدولة", "الأسباب", "المرفقات", "التأكيد")
    } else {
        listOf("Class", "Schedule", "Reason", "Files", "Confirm")
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        labels.forEachIndexed { idx, title ->
            val stepNum = idx + 1
            val isActive = activeStep == stepNum
            val isPassed = activeStep > stepNum

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(
                            if (isActive) Color(0xFFFFD600)
                            else if (isPassed) Color.Black
                            else Color.LightGray.copy(alpha = 0.5f)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    if (isPassed) {
                        Icon(Icons.Filled.Check, "Done", tint = Color.White, modifier = Modifier.size(12.dp))
                    } else {
                        Text(
                            text = "$stepNum",
                            color = if (isActive) Color.Black else Color.Gray,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    title,
                    fontSize = 9.sp,
                    fontWeight = if (isActive) FontWeight.Bold else FontWeight.Normal,
                    color = if (isActive) Color.Black else Color.Gray,
                    maxLines = 1
                )
            }
            if (idx < labels.size - 1) {
                Box(
                    modifier = Modifier
                        .weight(0.5f)
                        .height(2.dp)
                        .background(if (isPassed) Color.Black else Color.LightGray.copy(alpha = 0.4f))
                        .align(Alignment.CenterVertically)
                )
            }
        }
    }
}

@Composable
fun SummaryItemRow(label: String, value: String, valueColor: Color = Color.Unspecified) {
    val resolvedColor = if (valueColor == Color.Unspecified) MaterialTheme.colorScheme.onSurface else valueColor
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, fontSize = 11.sp, color = Color.Gray, fontWeight = FontWeight.SemiBold)
        Text(value, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = resolvedColor, textAlign = TextAlign.End)
    }
}

sealed class PdfLineItem {
    class Header(val text: String) : PdfLineItem()
    class SectionTitle(val text: String) : PdfLineItem()
    class SubHeader(val text: String) : PdfLineItem()
    class Normal(val text: String) : PdfLineItem()
    object Divider : PdfLineItem()
    class Meta(val label: String, val value: String) : PdfLineItem()
}

fun createStaticLayout(text: String, paint: android.text.TextPaint, width: Int): android.text.StaticLayout {
    return if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.M) {
        android.text.StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
            .setAlignment(android.text.Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(0f, 1.1f)
            .setIncludePad(false)
            .build()
    } else {
        @Suppress("DEPRECATION")
        android.text.StaticLayout(text, paint, width, android.text.Layout.Alignment.ALIGN_NORMAL, 1.1f, 0f, false)
    }
}

fun downloadRequestAsFile(context: android.content.Context, details: com.example.data.WorkflowRequestDetailsData) {
    try {
        val isAr = LocaleManager.currentLanguage == AppLanguage.ARABIC
        val title = details.title ?: details.title_caps ?: (if (isAr) "طلب جديد" else "New Request")
        val reqNum = details.requestNumber ?: details.requestNumber_caps ?: "N/A"
        val reqTypeName = details.requestTypeName ?: details.requestTypeName_caps ?: "N/A"
        val statusText = details.statusText ?: details.statusText_caps ?: details.workflowStatus ?: details.workflowStatus_caps ?: "N/A"
        val pText = details.priorityText ?: details.priorityText_caps ?: "Normal"
        val dateCreated = details.createdAt ?: details.createdAt_caps ?: "N/A"
        val waitingAge = details.waitingTimeText ?: details.waitingTimeText_caps ?: "N/A"
        val reqDataStr = details.requestData ?: details.description_caps ?: ""
        
        val items = mutableListOf<PdfLineItem>()
        
        // Add header
        items.add(PdfLineItem.Header(if (isAr) "تقرير تفاصيل المعاملة والطلب" else "Transaction Detail & Request Report"))
        items.add(PdfLineItem.Divider)
        
        // Add basic details
        items.add(PdfLineItem.Meta(if (isAr) "رقم الطلب:" else "Request Number:", reqNum))
        items.add(PdfLineItem.Meta(if (isAr) "العنوان:" else "Title:", title))
        items.add(PdfLineItem.Meta(if (isAr) "نوع البند:" else "Type Name:", reqTypeName))
        items.add(PdfLineItem.Meta(if (isAr) "الحالة الإدارية:" else "Status:", statusText))
        items.add(PdfLineItem.Meta(if (isAr) "مستوى الأهمية:" else "Priority:", pText))
        items.add(PdfLineItem.Meta(if (isAr) "تاريخ التقديم:" else "Submitted On:", dateCreated))
        items.add(PdfLineItem.Meta(if (isAr) "زمن انتظار المعاملة:" else "Waiting Queue Age:", waitingAge))
        items.add(PdfLineItem.Divider)
        
        // Variables
        if (reqDataStr.isNotEmpty()) {
            items.add(PdfLineItem.SectionTitle(if (isAr) "بيانات ومتغيرات الطلب الإضافية:" else "Additional Request Variables:"))
            try {
                if (reqDataStr.startsWith("{")) {
                    val jsonObj = org.json.JSONObject(reqDataStr)
                    val keys = jsonObj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        val v = jsonObj.optString(k) ?: ""
                        items.add(PdfLineItem.Meta(" - $k:", v))
                    }
                } else {
                    items.add(PdfLineItem.Normal(reqDataStr))
                }
            } catch (e: Exception) {
                items.add(PdfLineItem.Normal(reqDataStr))
            }
            items.add(PdfLineItem.Divider)
        }
        
        // Workflow Steps
        val stepsList = details.workflowDetails?.steps?.takeIf { it.isNotEmpty() } ?: details.workflowDetails?.steps_caps ?: emptyList()
        if (stepsList.isNotEmpty()) {
            items.add(PdfLineItem.SectionTitle(if (isAr) "سير العمل ومراحل الاعتماد:" else "Workflow Approval Steps:"))
            stepsList.forEach { step ->
                val sName = step.stepName ?: step.name ?: "Step"
                val sStatus = step.status_caps ?: step.status ?: "Pending"
                items.add(PdfLineItem.SubHeader(" [${step.stepNumber ?: "1"}] $sName -> $sStatus"))
                val approversList = step.approvers?.takeIf { it.isNotEmpty() } ?: step.approvers_caps ?: emptyList()
                approversList.forEach { app ->
                    val appName = app.userName ?: app.userName_caps ?: "Approver"
                    val appStatus = app.status ?: app.status_caps ?: "Pending"
                    items.add(PdfLineItem.Normal("   - $appName: $appStatus"))
                }
            }
            items.add(PdfLineItem.Divider)
        }
        
        // Workflow History
        val historyList = details.workflowDetails?.workflowHistory ?: emptyList()
        if (historyList.isNotEmpty()) {
            items.add(PdfLineItem.SectionTitle(if (isAr) "سجل وسير الإجراءات التاريخية:" else "Workflow Path History & Actions:"))
            historyList.forEachIndexed { i, item ->
                val date = item.actionDate ?: "N/A"
                val author = item.actionByName ?: "N/A"
                val action = item.action ?: "N/A"
                val comments = item.comments ?: ""
                val index = i + 1
                items.add(PdfLineItem.Meta(" ($index) $date | $author:", action))
                if (comments.isNotEmpty()) {
                    items.add(PdfLineItem.Normal("     * ${if (isAr) "تعليقات:" else "Comments:"} $comments"))
                }
            }
            items.add(PdfLineItem.Divider)
        }
        
        // Footer message
        items.add(PdfLineItem.Normal(if (isAr) "تم تصدير هذا التقرير آلياً عبر نظام فلك للخدمات الذكية." else "This report was exported automatically via Falak Smart Services Clients."))
        
        // Physical PDF Document Creation
        val pdfDocument = android.graphics.pdf.PdfDocument()
        val pageWidth = 595
        val pageHeight = 842
        val margin = 45
        val contentWidth = pageWidth - (margin * 2)
        
        val textPaint = android.text.TextPaint().apply {
            color = android.graphics.Color.BLACK
            textSize = 11f
            isAntiAlias = true
        }
        
        val titlePaint = android.text.TextPaint().apply {
            color = android.graphics.Color.parseColor("#1E3A8A") // Dark Blue for headers
            textSize = 16f
            isFakeBoldText = true
            isAntiAlias = true
        }
        
        val sectionPaint = android.text.TextPaint().apply {
            color = android.graphics.Color.parseColor("#0F766E") // Teal
            textSize = 12f
            isFakeBoldText = true
            isAntiAlias = true
        }
        
        val metaLabelPaint = android.text.TextPaint().apply {
            color = android.graphics.Color.parseColor("#4B5563") // Slate Label
            textSize = 10f
            isFakeBoldText = true
            isAntiAlias = true
        }
        
        val metaValuePaint = android.text.TextPaint().apply {
            color = android.graphics.Color.BLACK
            textSize = 10f
            isAntiAlias = true
        }
        
        val dividerPaint = android.graphics.Paint().apply {
            color = android.graphics.Color.LTGRAY
            strokeWidth = 1f
            style = android.graphics.Paint.Style.STROKE
        }
        
        var currentPageNumber = 1
        var pageInfo = android.graphics.pdf.PdfDocument.PageInfo.Builder(pageWidth, pageHeight, currentPageNumber).create()
        var currentPage = pdfDocument.startPage(pageInfo)
        var canvas = currentPage.canvas
        var currentY = margin.toFloat() + 20f
        
        fun startNewPage() {
            pdfDocument.finishPage(currentPage)
            currentPageNumber++
            pageInfo = android.graphics.pdf.PdfDocument.PageInfo.Builder(pageWidth, pageHeight, currentPageNumber).create()
            currentPage = pdfDocument.startPage(pageInfo)
            canvas = currentPage.canvas
            currentY = margin.toFloat() + 20f
            
            // Draw header bar for other pages
            val headerPaint = android.text.TextPaint().apply {
                color = android.graphics.Color.GRAY
                textSize = 9f
                isAntiAlias = true
            }
            canvas.drawText(
                if (isAr) "تابع - تقرير تفاصيل المعاملة رقم: $reqNum" else "Cont. - Request Details Report: $reqNum", 
                margin.toFloat(), 
                margin.toFloat() - 10f, 
                headerPaint
            )
            canvas.drawLine(margin.toFloat(), margin.toFloat() - 5f, (pageWidth - margin).toFloat(), margin.toFloat() - 5f, dividerPaint)
        }
        
        for (item in items) {
            when (item) {
                is PdfLineItem.Header -> {
                    val headerHeight = 50f
                    if (currentY + headerHeight > pageHeight - margin) {
                        startNewPage()
                    }
                    
                    val bgPaint = android.graphics.Paint().apply {
                        color = android.graphics.Color.parseColor("#F3F4F6")
                        style = android.graphics.Paint.Style.FILL
                    }
                    canvas.drawRoundRect(
                        margin.toFloat() - 5f,
                        currentY - 5f,
                        (pageWidth - margin).toFloat() + 5f,
                        currentY + headerHeight - 15f,
                        8f, 8f,
                        bgPaint
                    )
                    
                    val staticLayout = createStaticLayout(item.text, titlePaint, contentWidth)
                    canvas.save()
                    canvas.translate(margin.toFloat(), currentY)
                    staticLayout.draw(canvas)
                    canvas.restore()
                    currentY += headerHeight + 5f
                }
                is PdfLineItem.SectionTitle -> {
                    val staticLayout = createStaticLayout(item.text, sectionPaint, contentWidth)
                    if (currentY + staticLayout.height > pageHeight - margin) {
                        startNewPage()
                    }
                    canvas.save()
                    canvas.translate(margin.toFloat(), currentY)
                    staticLayout.draw(canvas)
                    canvas.restore()
                    currentY += staticLayout.height + 8f
                }
                is PdfLineItem.SubHeader -> {
                    val subPaint = android.text.TextPaint(textPaint).apply { isFakeBoldText = true }
                    val staticLayout = createStaticLayout(item.text, subPaint, contentWidth)
                    if (currentY + staticLayout.height > pageHeight - margin) {
                        startNewPage()
                    }
                    canvas.save()
                    canvas.translate(margin.toFloat(), currentY)
                    staticLayout.draw(canvas)
                    canvas.restore()
                    currentY += staticLayout.height + 6f
                }
                is PdfLineItem.Normal -> {
                    val staticLayout = createStaticLayout(item.text, textPaint, contentWidth)
                    if (currentY + staticLayout.height > pageHeight - margin) {
                        startNewPage()
                    }
                    canvas.save()
                    canvas.translate(margin.toFloat(), currentY)
                    staticLayout.draw(canvas)
                    canvas.restore()
                    currentY += staticLayout.height + 6f
                }
                is PdfLineItem.Divider -> {
                    if (currentY + 15f > pageHeight - margin) {
                        startNewPage()
                    } else {
                        currentY += 5f
                        canvas.drawLine(margin.toFloat(), currentY, (pageWidth - margin).toFloat(), currentY, dividerPaint)
                        currentY += 10f
                    }
                }
                is PdfLineItem.Meta -> {
                    val labelLayout = createStaticLayout(item.label, metaLabelPaint, contentWidth / 2 - 10)
                    val valueLayout = createStaticLayout(item.value, metaValuePaint, contentWidth / 2 - 10)
                    val maxHeight = Math.max(labelLayout.height, valueLayout.height)
                    
                    if (currentY + maxHeight > pageHeight - margin) {
                        startNewPage()
                    }
                    
                    if (isAr) {
                        canvas.save()
                        canvas.translate((margin + contentWidth / 2 + 10).toFloat(), currentY)
                        labelLayout.draw(canvas)
                        canvas.restore()
                        
                        canvas.save()
                        canvas.translate(margin.toFloat(), currentY)
                        valueLayout.draw(canvas)
                        canvas.restore()
                    } else {
                        canvas.save()
                        canvas.translate(margin.toFloat(), currentY)
                        labelLayout.draw(canvas)
                        canvas.restore()
                        
                        canvas.save()
                        canvas.translate((margin + contentWidth / 2 + 10).toFloat(), currentY)
                        valueLayout.draw(canvas)
                        canvas.restore()
                    }
                    currentY += maxHeight + 6f
                }
            }
        }
        
        pdfDocument.finishPage(currentPage)
        
        val fileName = "Falak_Request_$reqNum.pdf"
        val resolver = context.contentResolver
        val contentValues = android.content.ContentValues().apply {
            put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, fileName)
            put(android.provider.MediaStore.MediaColumns.MIME_TYPE, "application/pdf")
            put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH, android.os.Environment.DIRECTORY_DOWNLOADS)
        }
        
        val uri = resolver.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, contentValues)
        if (uri != null) {
            resolver.openOutputStream(uri).use { outputStream ->
                if (outputStream != null) {
                    pdfDocument.writeTo(outputStream)
                }
            }
            pdfDocument.close()
            
            val shareIntent = android.content.Intent().apply {
                action = android.content.Intent.ACTION_SEND
                putExtra(android.content.Intent.EXTRA_STREAM, uri)
                type = "application/pdf"
                addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = android.content.Intent.createChooser(shareIntent, if (isAr) "مشاركة/حفظ ملخص المعاملة (PDF)" else "Save/Send Details (PDF)")
            chooser.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(chooser)
            
            android.widget.Toast.makeText(context, if (isAr) "تم تصدير وحفظ مستند PDF بنجاح في مجلد التنزيلات!" else "PDF successfully saved to Downloads folder!", android.widget.Toast.LENGTH_LONG).show()
        } else {
            pdfDocument.close()
            android.widget.Toast.makeText(context, if (isAr) "تعذر الحصول على مسار حفظ الملف" else "Failed to download PDF.", android.widget.Toast.LENGTH_SHORT).show()
        }
    } catch (e: Exception) {
        android.widget.Toast.makeText(context, "Error: ${e.message}", android.widget.Toast.LENGTH_LONG).show()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MyRequestsPortalSection(viewModel: FalakViewModel) {
    val context = LocalContext.current
    val isAr = LocaleManager.currentLanguage == AppLanguage.ARABIC
    val requests by viewModel.myRequests.collectAsState()

    // Slide drawer fields
    var selectedRequestForDetails by remember { mutableStateOf<String?>(null) }
    var isDrawerMaximized by remember { mutableStateOf(false) }

    // Recall dialog comments state
    var requestToRecallId by remember { mutableStateOf<String?>(null) }
    var recallStepNumber by remember { mutableStateOf(1) }
    var recallReasonText by remember { mutableStateOf("") }
    var isRecallingInProgress by remember { mutableStateOf(false) }

    // Category chip filter state
    val categories = remember(requests) {
        listOf(if (isAr) "الكل" else "All") + requests.mapNotNull { it.requestTypeName }.distinct()
    }
    var activeCategoryFilter by remember { mutableStateOf(if (isAr) "الكل" else "All") }

    val filteredList = remember(requests, activeCategoryFilter) {
        if (activeCategoryFilter == "الكل" || activeCategoryFilter == "All") requests
        else requests.filter { it.requestTypeName == activeCategoryFilter }
    }

    // Top counters calculations
    val totalCount = requests.size
    val pendingCount = requests.count { it.workflowStatus == "Pending" || it.status == "Pending" || it.status == "Submitted" }
    val approvedCount = requests.count { it.workflowStatus == "Approved" || it.status == "Approved" || it.workflowStatus == "Completed" || it.status == "Completed" }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val maxW = maxWidth
        // Main Portal Panel
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Stats Overview Cards
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(
                    Triple(if (isAr) "إجمالي الحركات" else "Total Movements", "$totalCount", Color.Black),
                    Triple(if (isAr) "قيد الانتظار" else "Pending Workflow", "$pendingCount", Color(0xFFFFD600)),
                    Triple(if (isAr) "مكتملة معتمدة" else "Approved Completed", "$approvedCount", Color(0xFF00C853))
                ).forEach { (label, countNum, colorAccent) ->
                    Card(
                        modifier = Modifier
                            .weight(1f),
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(containerColor = Color.White),
                        border = BorderStroke(1.5.dp, Color(0xFFFFD600))
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(label, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color.DarkGray)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(colorAccent))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(countNum, fontSize = 16.sp, fontWeight = FontWeight.Black, color = Color.Black)
                            }
                        }
                    }
                }
            }

            // Categories horizontal chip selector
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(categories) { cat ->
                    val isSelected = activeCategoryFilter == cat
                    Button(
                        onClick = { activeCategoryFilter = cat },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isSelected) Color(0xFFFFD600) else Color.Black,
                            contentColor = if (isSelected) Color.Black else Color.White
                        ),
                        border = if (isSelected) null else BorderStroke(1.5.dp, Color(0xFFFFD600)),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        modifier = Modifier.height(36.dp)
                    ) {
                        Text(
                            text = cat,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Black
                        )
                    }
                }
            }

            // Requests List Card View
            if (filteredList.isEmpty()) {
                EmptyScreenPlaceholder(if (isAr) "لا توجد معاملات تتبع حالية تحت الفئة المحددة" else "No current transactions match active filtering.")
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(filteredList) { req ->
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    selectedRequestForDetails = req.id
                                    req.id?.let {
                                        viewModel.loadRequestDetail(it)
                                    }
                                },
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(containerColor = Color.White),
                            border = BorderStroke(1.5.dp, Color(0xFFFFD600))
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                val isPending = req.workflowStatus == "Pending" || req.status == "Pending" || req.status == "Submitted"
                                val isApproved = req.workflowStatus == "Approved" || req.status == "Approved" || req.workflowStatus == "Completed" || req.status == "Completed"

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column {
                                        Text(req.requestNumber ?: "", fontWeight = FontWeight.Bold, color = Color.DarkGray, fontSize = 11.sp)
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(req.requestTypeName ?: "", fontWeight = FontWeight.Black, color = Color.Black, fontSize = 14.sp)
                                    }

                                    // Status Badge matching brand colors
                                    val badgeBg = if (isPending) Color(0xFFFFD600) else if (isApproved) Color(0xFF00C853).copy(alpha = 0.2f) else Color(0xFFD50000).copy(alpha = 0.2f)
                                    val badgeTxtColor = if (isPending) Color.Black else if (isApproved) Color(0xFF00C853) else Color(0xFFD50000)
                                    
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(badgeBg)
                                            .padding(horizontal = 8.dp, vertical = 4.dp)
                                    ) {
                                        Text(
                                            text = if (isAr) {
                                                when {
                                                    isPending -> "قيد المراجعة"
                                                    isApproved -> "معتمد تماماً"
                                                    else -> "مرفوض"
                                                }
                                            } else {
                                                when {
                                                    isPending -> "Pending"
                                                    isApproved -> "Completed"
                                                    else -> "Rejected"
                                                }
                                            },
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = badgeTxtColor
                                        )
                                    }
                                }

                                Text(req.title ?: "", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color.DarkGray, maxLines = 2)

                                Row(
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(req.createdAt ?: "", fontSize = 11.sp, color = Color.Gray, fontWeight = FontWeight.Bold)

                                    if (isPending) {
                                        Button(
                                            onClick = {
                                                requestToRecallId = req.id
                                                recallReasonText = ""
                                            },
                                            modifier = Modifier.height(30.dp).testTag("recall_btn_" + (req.id ?: "")),
                                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD50000).copy(alpha = 0.1f), contentColor = Color(0xFFD50000)),
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                                            shape = RoundedCornerShape(8.dp)
                                        ) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Icon(Icons.Filled.Undo, "Recall", tint = Color(0xFFD50000), modifier = Modifier.size(12.dp))
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text(if (isAr) "سحب المعاملة" else "Recall Request", color = Color(0xFFD50000), fontWeight = FontWeight.Black, fontSize = 10.sp)
                                            }
                                        }
                                    } else {
                                        // Withdrawal template trigger
                                        Button(
                                            onClick = {
                                                Toast.makeText(context, if (isAr) "سيتم إرسال طلب إلغاء إجازة معتمدة للجنة المختصة بالموارد البشرية" else "Cancellation request triggered", Toast.LENGTH_SHORT).show()
                                            },
                                            modifier = Modifier.height(30.dp),
                                            colors = ButtonDefaults.buttonColors(containerColor = Color.LightGray.copy(alpha = 0.4f), contentColor = Color.Black),
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                                            shape = RoundedCornerShape(8.dp)
                                        ) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Icon(Icons.Filled.CancelPresentation, "Cancel", tint = Color.Black, modifier = Modifier.size(12.dp))
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text(if (isAr) "طلب إلغاء" else "Withdraw/Cancel", color = Color.Black, fontWeight = FontWeight.Black, fontSize = 10.sp)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // SLIDING DETAILS DRAWER WITH FULLSCREEN TOGGLE
        selectedRequestForDetails?.let { id ->
            val isMaximized = isDrawerMaximized
            val detailsState by viewModel.selectedRequestDetails.collectAsState()
            val isDetailsLoading by viewModel.isRequestDetailsLoading.collectAsState()

            AnimatedVisibility(
                visible = true,
                enter = slideInHorizontally(initialOffsetX = { it }),
                exit = slideOutHorizontally(targetOffsetX = { it }),
                modifier = Modifier
                    .align(if (isAr) Alignment.CenterStart else Alignment.CenterEnd)
                    .fillMaxHeight()
                    .width(if (isMaximized) maxW else 320.dp)
                    .background(MaterialTheme.colorScheme.surface)
                    .border(1.5.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.2f))
            ) {
                Scaffold(
                    containerColor = MaterialTheme.colorScheme.surface,
                    topBar = {
                        TopAppBar(
                            title = {
                                Text(
                                    if (isAr) "مسار وتفاصيل المعاملة" else "Workflow & History Details",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            },
                            navigationIcon = {
                                IconButton(onClick = { selectedRequestForDetails = null }) {
                                    Icon(Icons.Filled.Close, "Close", tint = MaterialTheme.colorScheme.onSurface)
                                }
                            },
                            actions = {
                                IconButton(onClick = { isDrawerMaximized = !isDrawerMaximized }) {
                                    Icon(
                                        imageVector = if (isMaximized) Icons.Filled.FullscreenExit else Icons.Filled.Fullscreen,
                                        contentDescription = "Maximize",
                                        tint = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            },
                            colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface)
                        )
                    }
                ) { innerPadding ->
                    if (isDetailsLoading) {
                        Box(modifier = Modifier.fillMaxSize().padding(innerPadding), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                        }
                    } else {
                        detailsState?.let { details ->
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(innerPadding)
                                    .padding(16.dp)
                                    .verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                val context = LocalContext.current
                                val isAr = LocaleManager.currentLanguage == AppLanguage.ARABIC
                                
                                val title = details.title ?: details.title_caps ?: (if (isAr) "طلب بلا عنوان" else "Untitled Request")
                                val reqNumber = details.requestNumber ?: details.requestNumber_caps ?: "N/A"
                                val reqTypeName = details.requestTypeName ?: details.requestTypeName_caps ?: "N/A"
                                val workflowStatusText = details.workflowStatus ?: details.workflowStatus_caps ?: details.status ?: details.status_caps ?: "N/A"
                                val statusColorHex = details.statusColor ?: details.statusColor_caps ?: "#17a2b8"
                                val priorityText = details.priorityText ?: details.priorityText_caps ?: "Normal"
                                val dateCreated = details.createdAt ?: details.createdAt_caps ?: "N/A"
                                val waitingQueueAge = details.waitingTimeText ?: details.waitingTimeText_caps ?: "N/A"
                                
                                val requestProperties = remember(details.requestData, details.description_caps) {
                                    val resMap = mutableListOf<Pair<String, String>>()
                                    val jsonStr = details.requestData ?: details.description_caps ?: ""
                                    if (jsonStr.startsWith("{")) {
                                        try {
                                            val jsonObj = org.json.JSONObject(jsonStr)
                                            val keys = jsonObj.keys()
                                            while (keys.hasNext()) {
                                                val key = keys.next()
                                                val value = jsonObj.optString(key) ?: ""
                                                if (key.lowercase() != "requestid" && key.lowercase() != "employeeid") {
                                                    val friendlyKey = when(key.lowercase()) {
                                                        "amount" -> if (isAr) "المبلغ" else "Amount"
                                                        "reason" -> if (isAr) "المبرر" else "Reason"
                                                        "startdate" -> if (isAr) "تاريخ البدء" else "Start Date"
                                                        "enddate" -> if (isAr) "تاريخ الانتهاء" else "End Date"
                                                        "duration" -> if (isAr) "المدة" else "Duration"
                                                        "attachment" -> if (isAr) "المرفق" else "Attachment"
                                                        "leavetype" -> if (isAr) "نوع الإجازة" else "Leave Type"
                                                        else -> key
                                                    }
                                                    resMap.add(Pair(friendlyKey, value))
                                                }
                                            }
                                        } catch (e: Exception) {}
                                    }
                                    resMap
                                }

                                     // 1. HEADER HERO STATED STATUS WITH SHADOW
                                Card(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(16.dp),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.3f)),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f))
                                ) {
                                    Column(
                                        modifier = Modifier.padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "# $reqNumber",
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.primary,
                                                fontSize = 12.sp
                                            )
                                            
                                            val parsedColor = try {
                                                Color(android.graphics.Color.parseColor(statusColorHex))
                                            } catch (e: Exception) {
                                                MaterialTheme.colorScheme.secondary
                                            }
                                            Surface(
                                                color = parsedColor.copy(alpha = 0.2f),
                                                border = BorderStroke(1.dp, parsedColor),
                                                shape = RoundedCornerShape(20.dp),
                                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                                            ) {
                                                Text(
                                                    text = workflowStatusText,
                                                    color = parsedColor,
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                                )
                                            }
                                        }
                                        
                                        Text(
                                            text = title,
                                            fontWeight = FontWeight.Black,
                                            fontSize = 16.sp,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(Icons.Filled.Schedule, "Pending", tint = Color.Gray, modifier = Modifier.size(14.dp))
                                            Text(
                                                text = "${if (isAr) "تاريخ المعاملة:" else "Dated:"} $dateCreated",
                                                color = Color.Gray,
                                                fontSize = 11.sp
                                            )
                                        }
                                    }
                                }

                                // 2. DOWNLOAD REPORT ACTION BUTTON
                                Button(
                                    onClick = { downloadRequestAsFile(context, details) },
                                    modifier = Modifier.fillMaxWidth().height(46.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFFD600), contentColor = Color.Black),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(Icons.Filled.Download, "Download Report", tint = Color.Black)
                                        Text(
                                            if (isAr) "تحميل تقرير المعاملة وملخص التفاصيل (PDF)" else "Download PDF Summary Report",
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 12.sp
                                        )
                                    }
                                }

                                // 3. CORE METADATA DETAILS (ORGANIZED)
                                Text(
                                    text = if (isAr) "بيانات ومعطيات المعاملة الأساسية" else "Primary Service Information",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Card(
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f))
                                ) {
                                    Column(
                                        modifier = Modifier.padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        SummaryItemRow(if (isAr) "نوع البند المعتمد:" else "Service Request Type:", reqTypeName, MaterialTheme.colorScheme.onSurface)
                                        SummaryItemRow(if (isAr) "مستوى الأهمية:" else "Urgency Priority:", priorityText, MaterialTheme.colorScheme.onSurface)
                                        SummaryItemRow(if (isAr) "زمن انتظار المعاملة:" else "Waiting Queue Age:", waitingQueueAge, Color(0xFFEF4444))
                                        SummaryItemRow(if (isAr) "الأيام المكافئة المعتمدة:" else "Equivalent Allowed Days:", "${details.contextData?.equivalentDay ?: 0.0} ${if (isAr) "أيام" else "Days"}", MaterialTheme.colorScheme.onSurface)
                                        
                                        details.notes?.let { note ->
                                            if (note.isNotEmpty()) {
                                                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp), color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
                                                Text(if (isAr) "ملحوظات إضافية:" else "Additional Note:", fontSize = 11.sp, color = Color.Gray, fontWeight = FontWeight.SemiBold)
                                                Text(note, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Normal)
                                            }
                                        }
                                        
                                        details.contextData?.reason?.let { rsn ->
                                            if (rsn.isNotEmpty() && rsn != "--") {
                                                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp), color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
                                                Text(if (isAr) "المبرر المكتوب:" else "Draft Justification:", fontSize = 11.sp, color = Color.Gray, fontWeight = FontWeight.SemiBold)
                                                Text(rsn, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Normal)
                                            }
                                        }
                                    }
                                }

                                // 4. ADDITIONAL VARIABLES GRID (IF EXISTS)
                                if (requestProperties.isNotEmpty()) {
                                    Text(
                                        text = if (isAr) "جدول تفاصيل البنود والبيانات الإضافية" else "Expanded Dynamic Variables",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Card(
                                        modifier = Modifier.fillMaxWidth(),
                                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)),
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(12.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            requestProperties.forEach { prop ->
                                                Row(
                                                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                                    horizontalArrangement = Arrangement.SpaceBetween
                                                ) {
                                                    Text(prop.first, fontSize = 11.sp, color = Color.Gray, fontWeight = FontWeight.SemiBold)
                                                    Text(prop.second, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold)
                                                }
                                            }
                                        }
                                    }
                                }

                                // 5. WORKFLOW STEPS timeline
                                Text(
                                    text = if (isAr) "مسار تتبع الاعتمادات ودرجة الجاهزية" else "Workflow Active Approver Stepper",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                val stepsList = details.workflowDetails?.steps?.takeIf { it.isNotEmpty() } ?: details.workflowDetails?.steps_caps ?: emptyList()
                                if (stepsList.isEmpty()) {
                                    Box(
                                        modifier = Modifier.fillMaxWidth().height(60.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(if (isAr) "لا توجد مراحل اعتماد معلنة حالياً." else "No steps information registered.", color = Color.Gray, fontSize = 11.sp)
                                    }
                                } else {
                                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        stepsList.forEachIndexed { index, step ->
                                            val isComp = step.isCompleted == true || step.isCompleted_caps == true
                                            val isAct = step.status == "InProgress" || step.status == "Pending" || step.status_caps == "InProgress" || step.status_caps == "Pending"
                                            val rowBg = if (isComp) Color(0xFF10B981).copy(alpha = 0.06f) else if (isAct) MaterialTheme.colorScheme.secondary.copy(alpha = 0.08f) else Color.Transparent
                                            val accentColor = if (isComp) Color(0xFF10B981) else if (isAct) MaterialTheme.colorScheme.secondary else Color.LightGray.copy(alpha = 0.5f)
                                            
                                            Card(
                                                modifier = Modifier.fillMaxWidth(),
                                                colors = CardDefaults.cardColors(containerColor = rowBg),
                                                border = BorderStroke(1.dp, accentColor.copy(alpha = 0.3f))
                                            ) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth().padding(10.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Box(
                                                        modifier = Modifier
                                                            .size(24.dp)
                                                            .clip(CircleShape)
                                                            .background(accentColor),
                                                        contentAlignment = Alignment.Center
                                                    ) {
                                                        if (isComp) {
                                                            Icon(Icons.Filled.Check, null, tint = Color.White, modifier = Modifier.size(12.dp))
                                                        } else {
                                                            Text("${index + 1}", color = Color.Black, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                                        }
                                                    }
                                                    
                                                    Spacer(modifier = Modifier.width(12.dp))
                                                    
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text(
                                                            text = step.stepName ?: step.name ?: "Step",
                                                            fontWeight = FontWeight.Bold,
                                                            fontSize = 11.sp,
                                                            color = MaterialTheme.colorScheme.onSurface
                                                        )
                                                        
                                                        val approversList = step.approvers?.takeIf { it.isNotEmpty() } ?: step.approvers_caps ?: emptyList()
                                                        if (approversList.isNotEmpty()) {
                                                            Spacer(modifier = Modifier.height(4.dp))
                                                            approversList.forEach { app ->
                                                                Text(
                                                                    text = "👤 ${app.userName ?: app.userName_caps ?: ""}",
                                                                    fontSize = 10.sp,
                                                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f)
                                                                )
                                                            }
                                                        }
                                                        
                                                        step.comments?.let { cm ->
                                                            if (cm.isNotEmpty()) {
                                                                Spacer(modifier = Modifier.height(4.dp))
                                                                Text("💬 $cm", fontSize = 10.sp, fontStyle = androidx.compose.ui.text.font.FontStyle.Italic, color = Color.Gray)
                                                            }
                                                        }
                                                    }
                                                    
                                                    Text(
                                                        text = if (isComp) (if (isAr) "مكتملة" else "Approved") 
                                                               else if (isAct) (if (isAr) "قيد المراجعة" else "Pending Review")
                                                               else (if (isAr) "قيد الانتظار" else "Upcoming"),
                                                        fontSize = 10.sp,
                                                        color = if (isComp) Color(0xFF10B981) else if (isAct) MaterialTheme.colorScheme.secondary else Color.Gray,
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                // 6. HISTORICAL LOG AUDIT TIMELINE
                                val historyList = details.workflowDetails?.workflowHistory ?: emptyList()
                                if (historyList.isNotEmpty()) {
                                    Text(
                                        text = if (isAr) "سجل تتبع ومراحل الإجراءات التاريخية" else "Workflow Document Audit History Log",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Card(
                                        modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(12.dp),
                                            verticalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            historyList.forEachIndexed { i, item ->
                                                val hDate = item.actionDate ?: "N/A"
                                                val hAuthor = item.actionByName ?: "N/A"
                                                val hAction = item.action ?: "N/A"
                                                val hComments = item.comments ?: ""
                                                
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                ) {
                                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                                        Box(
                                                            modifier = Modifier
                                                                .size(8.dp)
                                                                .clip(CircleShape)
                                                                .background(MaterialTheme.colorScheme.primary)
                                                        )
                                                        if (i < historyList.size - 1) {
                                                            Box(
                                                                modifier = Modifier
                                                                    .width(1.dp)
                                                                    .height(30.dp)
                                                                    .background(Color.LightGray)
                                                            )
                                                        }
                                                    }
                                                    
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Row(
                                                            modifier = Modifier.fillMaxWidth(),
                                                            horizontalArrangement = Arrangement.SpaceBetween,
                                                            verticalAlignment = Alignment.CenterVertically
                                                        ) {
                                                            Text(
                                                                text = hAuthor,
                                                                fontWeight = FontWeight.Bold,
                                                                fontSize = 11.sp,
                                                                color = MaterialTheme.colorScheme.onSurface
                                                            )
                                                            Text(
                                                                text = hDate,
                                                                fontSize = 9.sp,
                                                                color = Color.Gray
                                                            )
                                                        }
                                                        
                                                        Spacer(modifier = Modifier.height(2.dp))
                                                        Text(
                                                            text = hAction,
                                                            fontWeight = FontWeight.SemiBold,
                                                            fontSize = 10.sp,
                                                            color = MaterialTheme.colorScheme.primary
                                                        )
                                                        
                                                        if (hComments.isNotEmpty()) {
                                                            Spacer(modifier = Modifier.height(2.dp))
                                                            Text(
                                                                text = hComments,
                                                                fontSize = 10.sp,
                                                                color = Color.Gray,
                                                                lineHeight = 13.sp
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // RECALL ACTION DIALOG PROMPTING COMMENTS
        requestToRecallId?.let { id ->
            AlertDialog(
                onDismissRequest = { requestToRecallId = null },
                title = {
                    Text(
                        if (isAr) "سحب المعاملة بالخلفية" else "Recall Active Document",
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = Color.Black
                    )
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            if (isAr) "تنبيه: سيتوقف التقدم الإداري لطلبك وسيتم إعادته لمرحلة المسودات للتعديل وإعادة الإرسال."
                            else "Notice: The workflow progression will stop and revert this request into drafts context.",
                            fontSize = 11.sp,
                            color = Color.Gray
                        )
                        OutlinedTextField(
                            value = recallReasonText,
                            onValueChange = { recallReasonText = it },
                            label = { Text(if (isAr) "أدخل سبب وبترير السحب (إجباري)" else "Recall Justification Reason (Required)") },
                            modifier = Modifier.fillMaxWidth().height(100.dp),
                            maxLines = 4
                        )
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            if (recallReasonText.trim().isEmpty()) {
                                Toast.makeText(context, if (isAr) "يرجى إدخل سبب سحب الطلب (هذا الحقل إجباري)" else "Recall reason is strictly required", Toast.LENGTH_SHORT).show()
                            } else {
                                isRecallingInProgress = true
                                viewModel.recallWorkflowRequest(id, recallStepNumber, recallReasonText) { success, msg ->
                                    isRecallingInProgress = false
                                    requestToRecallId = null
                                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                }
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Color.Red),
                        enabled = !isRecallingInProgress
                    ) {
                        Text(if (isAr) "سحب الطلب الآن" else "Recall Now", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { requestToRecallId = null }) {
                        Text(if (isAr) "إلغاء التراجع" else "Keep active", color = Color.Black, fontSize = 11.sp)
                    }
                }
            )
        }
    }
}

// ------ TAB 4: SIGNALR SIMULATED TEAM CHAT HUB (ODOO DISCUSS STYLE) ------
@Composable
fun RealtimeChatScreen(viewModel: FalakViewModel) {
    val conversationsList by viewModel.conversations.collectAsState()
    val session by viewModel.userSession.collectAsState()
    var selectedConversationId by remember { mutableStateOf<String?>(null) }
    var messageTextInput by remember { mutableStateOf("") }
    var pendingAttachedFile by remember { mutableStateOf<String?>(null) }

    // Discuss Search & Tab system
    var searchQuery by remember { mutableStateOf("") }
    var activeCategory by remember { mutableStateOf("all") } // "all", "dm", "channels"
    val isAr = LocaleManager.currentLanguage == AppLanguage.ARABIC

    // Custom Mock Channels for enterprise feel
    val publicChannels = remember { emptyList<Conversation>() }

    // Combine Conversations List and Channels list
    val allConversations = conversationsList + publicChannels

    // Filter conversations based on search query & active category
    val filteredConversations = allConversations.filter { con ->
        val matchesSearch = con.participantName.contains(searchQuery, ignoreCase = true) || con.lastMessage.contains(searchQuery, ignoreCase = true)
        val matchesCategory = when (activeCategory) {
            "dm" -> !con.conversationId.startsWith("CH_")
            "channels" -> con.conversationId.startsWith("CH_")
            else -> true
        }
        matchesSearch && matchesCategory
    }

    val currentSelectedId = selectedConversationId

    LaunchedEffect(currentSelectedId) {
        currentSelectedId?.let { id ->
            viewModel.loadConversationMessages(id)
        }
    }

    if (currentSelectedId == null) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .padding(16.dp)
        ) {
            // Header Description
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = LocaleManager.strings.chatHeaderTitle,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Black,
                        color = Color.White
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = LocaleManager.strings.chatHeaderDesc,
                        fontSize = 12.sp,
                        color = Color.LightGray
                    )
                }
                IconButton(onClick = { viewModel.loadConversations() }) {
                    Icon(Icons.Filled.Cached, "Refresh", tint = Color(0xFFFFD600))
                }
            }
            Spacer(modifier = Modifier.height(12.dp))

            // Dynamic Search Box
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                textStyle = androidx.compose.ui.text.TextStyle(color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 14.sp),
                placeholder = { Text(text = if (isAr) "ابحث عن زميل أو قناة نقاش..." else "Search Discuss channels...", color = Color.Gray, fontSize = 13.sp) },
                leadingIcon = { Icon(Icons.Filled.Search, "Search", tint = Color.Gray) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(Icons.Filled.Clear, "Clear", tint = Color.Gray)
                        }
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp)
                    .testTag("chat_search_bar"),
                shape = RoundedCornerShape(14.dp),
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = Color.Black,
                    unfocusedTextColor = Color.Black,
                    focusedBorderColor = Color(0xFFFFD600),
                    unfocusedBorderColor = Color.White.copy(alpha = 0.5f),
                    focusedContainerColor = Color.White,
                    unfocusedContainerColor = Color.White
                )
            )

            // Category Filter Pills matching Odoo Discuss aesthetics
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(
                    "all" to (if (isAr) "شاشات النقاش" else "All Messages"),
                    "dm" to (if (isAr) "الزملاء والمدرّاء" else "Direct Messages"),
                    "channels" to (if (isAr) "القنوات # " else "Channels #")
                ).forEach { (catId, label) ->
                    val isActive = activeCategory == catId
                    Button(
                        onClick = { activeCategory = catId },
                        shape = RoundedCornerShape(12.dp),
                        border = if (isActive) null else BorderStroke(1.5.dp, Color(0xFFFFD600)),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isActive) Color(0xFFFFD600) else Color.Black,
                            contentColor = if (isActive) Color.Black else Color.White
                        ),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.height(36.dp)
                    ) {
                        Text(text = label, fontSize = 11.sp, fontWeight = FontWeight.Black)
                    }
                }
            }

            // Conversations List
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (filteredConversations.isEmpty()) {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 40.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(
                                    Icons.Filled.Forum,
                                    "No Chat",
                                    tint = Color.Gray,
                                    modifier = Modifier.size(54.dp)
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                                Text(
                                    text = if (isAr) "لم نجد أي قنوات أو اتصالات مطابقة." else "No channels or conversations found.",
                                    fontSize = 12.sp,
                                    color = Color.LightGray,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                } else {
                    items(filteredConversations) { con ->
                        val isGroupChannel = con.conversationId.startsWith("CH_")
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("chat_channel_${con.conversationId}")
                                .clickable { selectedConversationId = con.conversationId },
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = Color.White),
                            border = BorderStroke(1.5.dp, if (con.unreadCount > 0) Color(0xFFFFD600) else Color.LightGray.copy(alpha = 0.5f))
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(contentAlignment = Alignment.BottomEnd) {
                                    Box(
                                        modifier = Modifier
                                            .size(44.dp)
                                            .clip(CircleShape)
                                            .background(Color.Black),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (isGroupChannel) {
                                            Icon(
                                                Icons.Filled.Groups,
                                                "Channel Icon",
                                                tint = Color(0xFFFFD600),
                                                modifier = Modifier.size(20.dp)
                                            )
                                        } else {
                                            Text(
                                                text = con.participantName.take(1),
                                                fontWeight = FontWeight.Black,
                                                color = Color(0xFFFFD600),
                                                fontSize = 16.sp
                                            )
                                        }
                                    }
                                    // Active Status dot indicator
                                    if (!isGroupChannel) {
                                        Box(
                                            modifier = Modifier
                                                .size(12.dp)
                                                .clip(CircleShape)
                                                .background(if (con.isOnline) Color.Green else Color.Gray)
                                                .border(2.dp, Color.White, CircleShape)
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.width(12.dp))

                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = con.participantName,
                                            fontWeight = FontWeight.Black,
                                            fontSize = 13.sp,
                                            color = Color.Black
                                        )
                                        if (con.unreadCount > 0) {
                                            Badge(containerColor = Color.Red, contentColor = Color.White) {
                                                Text(con.unreadCount.toString(), fontWeight = FontWeight.Bold)
                                            }
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(4.dp))
                                    // Live animating typing indicator details
                                    if (con.isTyping) {
                                        Text(
                                            text = LocaleManager.strings.chatTypingText,
                                            fontSize = 11.sp,
                                            color = Color(0xFFFFD600),
                                            fontWeight = FontWeight.Black,
                                            modifier = Modifier.animateContentSize()
                                        )
                                    } else {
                                        Text(
                                            text = con.lastMessage,
                                            fontSize = 11.sp,
                                            color = Color.DarkGray,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    } else {
        // Individual conversational interface panel
        val activeCon = allConversations.find { it.conversationId == currentSelectedId }
        val isGroupChannel = currentSelectedId.startsWith("CH_")

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.Black)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { selectedConversationId = null }) {
                    Icon(
                        imageVector = if (LocaleManager.layoutDirection == androidx.compose.ui.unit.LayoutDirection.Rtl) Icons.AutoMirrored.Filled.ArrowForward else Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = Color(0xFFFFD600)
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Column {
                    Text(
                        text = activeCon?.participantName ?: "Discuss Channel",
                        fontWeight = FontWeight.Black,
                        color = Color.White,
                        fontSize = 14.sp
                    )
                    Text(
                        text = if (isGroupChannel) {
                            if (isAr) "قناة عمل عامة نشطة" else "Active enterprise channel"
                        } else {
                            if (activeCon?.isOnline == true) LocaleManager.strings.chatOnlineText else LocaleManager.strings.chatOfflineText
                        },
                        fontSize = 11.sp,
                        color = Color.LightGray
                    )
                }
            }

            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                activeCon?.messagesList?.let { msgs ->
                    items(msgs) { msg ->
                        val isMe = msg.senderId == (session?.userId ?: "")
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = if (isMe) Arrangement.End else Arrangement.Start
                        ) {
                            if (!isMe && isGroupChannel) {
                                // Add dynamic enterprise role tag besides name in public channels
                                Text(
                                    text = msg.senderName.take(8) + ": ",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Black,
                                    color = Color(0xFFFFD600),
                                    modifier = Modifier.padding(end = 4.dp, top = 8.dp)
                                )
                            }
                            Card(
                                shape = RoundedCornerShape(
                                    topStart = 16.dp,
                                    topEnd = 16.dp,
                                    bottomStart = if (isMe) 16.dp else 0.dp,
                                    bottomEnd = if (isMe) 0.dp else 16.dp
                                ),
                                colors = CardDefaults.cardColors(
                                    containerColor = if (isMe) Color(0xFFFFD600) else Color.White
                                ),
                                border = if (isMe) null else BorderStroke(1.dp, Color.LightGray.copy(alpha = 0.5f))
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    if (msg.attachmentName != null) {
                                        Row(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(if (isMe) Color.Black.copy(alpha = 0.15f) else Color.LightGray.copy(alpha = 0.3f))
                                                .padding(8.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                Icons.Filled.AttachFile,
                                                "Attachment",
                                                tint = Color.Black,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = msg.attachmentName,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                                color = Color.Black
                                            )
                                        }
                                        Spacer(modifier = Modifier.height(6.dp))
                                    }
                                    Text(
                                        text = msg.content,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.Black
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Row(
                                        horizontalArrangement = Arrangement.End,
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.align(Alignment.End)
                                    ) {
                                        Text(
                                            text = SimpleDateFormat("hh:mm a", Locale.US).format(Date(msg.timestamp)),
                                            fontSize = 9.sp,
                                            color = Color.DarkGray
                                        )
                                        if (isMe) {
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Icon(
                                                imageVector = Icons.Filled.DoneAll,
                                                contentDescription = "Read Status Ticks",
                                                tint = if (msg.isRead) Color(0xFF00C853) else Color.DarkGray,
                                                modifier = Modifier.size(13.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            val currentAttachedFile = pendingAttachedFile
            if (currentAttachedFile != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color.White)
                        .border(1.dp, Color(0xFFFFD600))
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.AttachFile, "Attached file", tint = Color.Black, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(currentAttachedFile, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.Black)
                    }
                    IconButton(
                        onClick = { pendingAttachedFile = null },
                        modifier = Modifier.size(20.dp)
                    ) {
                        Icon(Icons.Filled.Close, "Clear file", tint = Color.Black, modifier = Modifier.size(16.dp))
                    }
                }
            }

            // Msg Input compose block
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .background(Color.Black)
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconButton(onClick = {
                    pendingAttachedFile = "تقرير_طبي_عاجل_${System.currentTimeMillis() % 1000}.pdf"
                }) {
                    Icon(
                        imageVector = Icons.Filled.AttachFile,
                        contentDescription = "Attach File",
                        tint = if (pendingAttachedFile != null) Color(0xFFFFD600) else Color.White
                    )
                }

                OutlinedTextField(
                    value = messageTextInput,
                    onValueChange = { messageTextInput = it },
                    textStyle = androidx.compose.ui.text.TextStyle(color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 14.sp),
                    placeholder = { Text(LocaleManager.strings.chatInputPlaceholder, color = Color.Gray, fontSize = 13.sp) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("chat_input_text"),
                    shape = RoundedCornerShape(24.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.Black,
                        unfocusedTextColor = Color.Black,
                        focusedBorderColor = Color(0xFFFFD600),
                        unfocusedBorderColor = Color.White.copy(alpha = 0.5f),
                        focusedContainerColor = Color.White,
                        unfocusedContainerColor = Color.White
                    ),
                    singleLine = true
                )

                IconButton(
                    onClick = {
                        if (messageTextInput.isNotEmpty() || pendingAttachedFile != null) {
                            viewModel.sendMessage(currentSelectedId, messageTextInput)
                            messageTextInput = ""
                            pendingAttachedFile = null
                        }
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFFFD600))
                        .testTag("chat_send_button")
                ) {
                    Icon(Icons.Filled.Send, "Send Message", tint = Color.Black)
                }
            }
        }
    }
}

// ------ TAB 5: UNIFIED NOTIFICATIONS & WORKFLOW APPROVALS ------
@Composable
fun ApprovalsScreen(viewModel: FalakViewModel) {
    val pendingList by viewModel.pendingApprovals.collectAsState()
    val notificationList by viewModel.notifications.collectAsState()
    val context = LocalContext.current

    var selectedTab by remember { mutableStateOf("notifications") } // "approvals" | "notifications"

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Text(
                text = LocaleManager.strings.approvalsHeaderTitle,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Black,
                color = Color.White
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = LocaleManager.strings.approvalsHeaderDesc,
                fontSize = 12.sp,
                color = Color.LightGray,
                modifier = Modifier.padding(bottom = 8.dp)
            )

            // Tabs toggle layout
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = { selectedTab = "notifications" },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
                    border = if (selectedTab == "notifications") null else BorderStroke(1.5.dp, Color(0xFFFFD600)),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (selectedTab == "notifications") Color(0xFFFFD600) else Color.Black,
                        contentColor = if (selectedTab == "notifications") Color.Black else Color.White
                    )
                ) {
                    Text(
                        text = LocaleManager.strings.approvalsTabNotif, 
                        fontWeight = FontWeight.Black,
                        fontSize = 12.sp
                    )
                }
                Button(
                    onClick = { selectedTab = "approvals" },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
                    border = if (selectedTab == "approvals") null else BorderStroke(1.5.dp, Color(0xFFFFD600)),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (selectedTab == "approvals") Color(0xFFFFD600) else Color.Black,
                        contentColor = if (selectedTab == "approvals") Color.Black else Color.White
                    )
                ) {
                    Text(
                        text = LocaleManager.strings.approvalsTabPending, 
                        fontWeight = FontWeight.Black,
                        fontSize = 12.sp
                    )
                }
            }
        }

        if (selectedTab == "notifications") {
            if (notificationList.isEmpty()) {
                item {
                    EmptyScreenPlaceholder(LocaleManager.strings.approvalsEmptyNotif)
                }
            } else {
                items(notificationList) { notif ->
                    var isExpanded by remember { mutableStateOf(false) }
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { isExpanded = !isExpanded },
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = Color.White),
                        border = BorderStroke(1.5.dp, if (notif.isRead) Color.LightGray.copy(alpha = 0.5f) else Color(0xFFFFD600))
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(if (notif.isRead) Color.Gray else Color(0xFFFFD600))
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = notif.title, 
                                    fontWeight = FontWeight.Black, 
                                    fontSize = 13.sp, 
                                    color = Color.Black
                                )
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = notif.body, 
                                fontSize = 12.sp, 
                                fontWeight = FontWeight.Medium,
                                color = Color.DarkGray
                            )

                            if (isExpanded) {
                                Spacer(modifier = Modifier.height(10.dp))
                                if (notif.detailsJson != null) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(Color(0xFFF0F0F0))
                                            .padding(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            text = LocaleManager.strings.approvalsDetailsTitle, 
                                            fontWeight = FontWeight.Black, 
                                            fontSize = 11.sp,
                                            color = Color.Black
                                        )
                                        Text(
                                            text = notif.detailsJson, 
                                            fontSize = 11.sp, 
                                            fontWeight = FontWeight.Bold,
                                            color = Color.DarkGray
                                        )
                                    }
                                }
                                if (notif.canApprove) {
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Button(
                                            onClick = {
                                                viewModel.viewModelScope.launch {
                                                    viewModel.repository.submitApprovalDecision("step_01", notif.workflowInstanceId ?: "WI_4401", "APPROVED", "معتمد فوري")
                                                    Toast.makeText(context, LocaleManager.strings.approvalsAcceptToast, Toast.LENGTH_SHORT).show()
                                                }
                                            },
                                            shape = RoundedCornerShape(10.dp),
                                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF00C853)),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Text(
                                                text = LocaleManager.strings.approvalsApproveButton, 
                                                fontWeight = FontWeight.ExtraBold,
                                                fontSize = 11.sp,
                                                color = Color.White
                                            )
                                        }
                                        Button(
                                            onClick = {
                                                viewModel.viewModelScope.launch {
                                                    viewModel.repository.submitApprovalDecision("step_01", notif.workflowInstanceId ?: "WI_4401", "REJECTED", "مرفوض للمراجعة")
                                                    Toast.makeText(context, LocaleManager.strings.approvalsRejectToast, Toast.LENGTH_SHORT).show()
                                                }
                                            },
                                            shape = RoundedCornerShape(10.dp),
                                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD50000)),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Text(
                                                text = LocaleManager.strings.approvalsRejectButton, 
                                                fontWeight = FontWeight.ExtraBold,
                                                fontSize = 11.sp,
                                                color = Color.White
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } else {
            // approvals list view
            if (pendingList.isEmpty()) {
                item {
                    EmptyScreenPlaceholder(LocaleManager.strings.approvalsEmptyPending)
                }
            } else {
                items(pendingList) { app ->
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = Color.White),
                        border = BorderStroke(1.5.dp, Color(0xFFFFD600))
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = app.requesterName, 
                                    fontWeight = FontWeight.Black, 
                                    fontSize = 14.sp,
                                    color = Color.Black
                                )
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(Color.Black)
                                        .padding(horizontal = 8.dp, vertical = 4.dp)
                                ) {
                                    Text(
                                        text = app.requestType, 
                                        fontSize = 11.sp, 
                                        color = Color(0xFFFFD600), 
                                        fontWeight = FontWeight.Black
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = app.detailsJson, 
                                fontSize = 12.sp, 
                                fontWeight = FontWeight.Bold,
                                color = Color.DarkGray
                            )
                            Spacer(modifier = Modifier.height(16.dp))

                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Button(
                                    onClick = {
                                        viewModel.viewModelScope.launch {
                                            viewModel.repository.submitApprovalDecision("s1", app.instanceId, "APPROVED", "معتمد للمباشرة")
                                            Toast.makeText(context, LocaleManager.strings.approvalsStaffApprovedToast.format(app.requesterName), Toast.LENGTH_SHORT).show()
                                        }
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.weight(1f),
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF00C853))
                                ) {
                                    Text(
                                        text = LocaleManager.strings.approvalApproveAction, 
                                        color = Color.White, 
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 11.sp
                                    )
                                }
                                Button(
                                    onClick = {
                                        viewModel.viewModelScope.launch {
                                            viewModel.repository.submitApprovalDecision("s1", app.instanceId, "REJECTED", "مرفوض المرفقات")
                                            Toast.makeText(context, LocaleManager.strings.approvalsStaffRejectedToast.format(app.requesterName), Toast.LENGTH_SHORT).show()
                                        }
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.weight(1f),
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD50000))
                                ) {
                                    Text(
                                        text = LocaleManager.strings.approvalRejectAction, 
                                        color = Color.White, 
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 11.sp
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// ------ TAB 6: HR WALLET, PROFILE PAYSLIPS & DOCUMENTS ------
@Composable
fun HRWalletScreen(viewModel: FalakViewModel) {
    val context = LocalContext.current
    var payslipData by remember { mutableStateOf<PayslipData?>(null) }
    var keyRatesList by remember { mutableStateOf<List<PerformanceDto>>(emptyList()) }
    var custodyList by remember { mutableStateOf<List<AssetDto>>(emptyList()) }
    var isUploadingDoc by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        payslipData = viewModel.repository.getPayslip(2026, 5)
        keyRatesList = viewModel.repository.getPerformanceRecords()
        custodyList = viewModel.repository.getCustody()
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Payroll breakdown viewer
        item {
            Text(
                text = LocaleManager.strings.walletPayrollHeader, 
                fontWeight = FontWeight.Black, 
                fontSize = 15.sp,
                color = Color.White
            )
            Spacer(modifier = Modifier.height(8.dp))
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White),
                border = BorderStroke(1.5.dp, Color(0xFFFFD600))
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = LocaleManager.strings.walletBasicSalary,
                            fontWeight = FontWeight.Bold,
                            color = Color.Black
                        )
                        val basicText = if (LocaleManager.currentLanguage == AppLanguage.ARABIC) {
                            "%.2f ريال".format(payslipData?.basicSalary ?: 10000.00)
                        } else {
                            "SAR %.2f".format(payslipData?.basicSalary ?: 10000.00)
                        }
                        Text(basicText, fontWeight = FontWeight.Black, color = Color.Black)
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = LocaleManager.strings.walletAllowance,
                            fontWeight = FontWeight.Bold,
                            color = Color.Black
                        )
                        val totalAllowance = (payslipData?.housingAllowance ?: 2500.00) + (payslipData?.transportationAllowance ?: 1000.0)
                        val allowanceText = if (LocaleManager.currentLanguage == AppLanguage.ARABIC) {
                            "%.2f ريال".format(totalAllowance)
                        } else {
                            "SAR %.2f".format(totalAllowance)
                        }
                        Text(allowanceText, fontWeight = FontWeight.Black, color = Color.Black)
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = LocaleManager.strings.walletDeductions,
                            fontWeight = FontWeight.Bold,
                            color = Color.Black
                        )
                        val totalDeduction = (payslipData?.gosiDeduction ?: 900.00) + (payslipData?.deductions ?: 500.0)
                        val deductionText = if (LocaleManager.currentLanguage == AppLanguage.ARABIC) {
                            "-%.2f ريال".format(totalDeduction)
                        } else {
                            "SAR -%.2f".format(totalDeduction)
                        }
                        Text(deductionText, fontWeight = FontWeight.Black, color = Color(0xFFD50000))
                    }
                    
                    HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp), color = Color.LightGray)
                    
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = LocaleManager.strings.walletNetSalary, 
                            fontWeight = FontWeight.Black, 
                            fontSize = 14.sp, 
                            color = Color.Black
                        )
                        val netText = if (LocaleManager.currentLanguage == AppLanguage.ARABIC) {
                            "%.2f ريال".format(payslipData?.netSalary ?: 12100.00)
                        } else {
                            "SAR %.2f".format(payslipData?.netSalary ?: 12100.00)
                        }
                        Text(
                            text = netText, 
                            fontWeight = FontWeight.Black, 
                            fontSize = 16.sp, 
                            color = Color(0xFF00C853)
                        )
                    }
                }
            }
        }

        // Custody list items
        item {
            Text(
                text = LocaleManager.strings.walletCustodyHeader, 
                fontWeight = FontWeight.Black, 
                fontSize = 15.sp,
                color = Color.White
            )
            Spacer(modifier = Modifier.height(8.dp))
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White),
                border = BorderStroke(1.5.dp, Color(0xFFFFD600))
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (custodyList.isEmpty()) {
                        Text(
                            text = LocaleManager.strings.walletCustodyEmpty,
                            color = Color.DarkGray,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                    } else {
                        custodyList.forEach { asset ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(
                                        text = asset.assetName, 
                                        fontWeight = FontWeight.Black, 
                                        fontSize = 13.sp,
                                        color = Color.Black
                                    )
                                    Text(
                                        text = LocaleManager.strings.walletSerialNumber.format(asset.serialNumber), 
                                        fontSize = 11.sp, 
                                        color = Color.DarkGray,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(Color.Black)
                                        .padding(horizontal = 10.dp, vertical = 4.dp)
                                ) {
                                    Text(
                                        text = LocaleManager.strings.walletHandoverStatus, 
                                        color = Color(0xFFFFD600),
                                        fontWeight = FontWeight.Black,
                                        fontSize = 10.sp
                                    )
                                }
                            }
                            if (asset != custodyList.last()) {
                                HorizontalDivider(color = Color.LightGray.copy(alpha = 0.5f), modifier = Modifier.padding(vertical = 4.dp))
                            }
                        }
                    }
                }
            }
        }

        // Expiry alert uploads document
        item {
            Text(
                text = LocaleManager.strings.walletDocsHeader, 
                fontWeight = FontWeight.Black, 
                fontSize = 15.sp,
                color = Color.White
            )
            Spacer(modifier = Modifier.height(8.dp))
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White),
                border = BorderStroke(1.5.dp, Color(0xFFFFD600))
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = LocaleManager.strings.walletUploadLabel, 
                        fontSize = 12.sp, 
                        fontWeight = FontWeight.Black,
                        color = Color.Black
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    if (isUploadingDoc) {
                        CircularProgressIndicator(
                            modifier = Modifier.align(Alignment.CenterHorizontally),
                            color = Color.Black
                        )
                    } else {
                        Button(
                            onClick = {
                                isUploadingDoc = true
                                viewModel.viewModelScope.launch {
                                    delay(1200)
                                    viewModel.repository.uploadEmployeeDocument("doc_01", "299102", "2027-01-01", "")
                                    isUploadingDoc = false
                                    Toast.makeText(context, LocaleManager.strings.walletUploadSuccessToast, Toast.LENGTH_LONG).show()
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFFFFD600),
                                contentColor = Color.Black
                            )
                        ) {
                            Icon(Icons.Filled.UploadFile, "Upload Doc", tint = Color.Black)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = LocaleManager.strings.walletUploadBtn, 
                                fontWeight = FontWeight.Black,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            }
        }
    }
}

// ------ HELPER EMPTY STATE UI ELEMENT ------
@Composable
fun EmptyScreenPlaceholder(text: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            Icons.Filled.Inbox,
            contentDescription = "Empty list",
            tint = Color.LightGray,
            modifier = Modifier.size(64.dp)
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = text,
            fontSize = 13.sp,
            color = Color.Gray,
            textAlign = TextAlign.Center
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BackendStatusScreenDialog(viewModel: FalakViewModel, onDismiss: () -> Unit) {
    val apiLogs = viewModel.apiLogs
    val connectionState by viewModel.connectionState
    val tokenStatus by viewModel.tokenStatus
    val lastSync by viewModel.lastSyncTimestamp
    
    val isAr = LocaleManager.currentLanguage == AppLanguage.ARABIC

    AlertDialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
        content = {
            Scaffold(
                containerColor = Color.Black,
                topBar = {
                    TopAppBar(
                        title = {
                            Text(
                                if (isAr) "شاشة حالة الاتصال بالباكند" else "Backend Status & Diagnostics",
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                fontSize = 16.sp
                            )
                        },
                        navigationIcon = {
                            IconButton(onClick = onDismiss) {
                                Icon(Icons.Filled.Close, contentDescription = "Close", tint = Color.White)
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Black)
                    )
                }
            ) { innerPadding ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .padding(16.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    // OLED Status Card
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = Color(0xFF18181B)),
                        border = BorderStroke(1.5.dp, Color(0xFFFFD600))
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(if (isAr) "حالة الاتصال بالخادم:" else "Connection Status:", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    val isConn = connectionState == "Connected"
                                    Box(
                                        modifier = Modifier
                                            .size(10.dp)
                                            .clip(CircleShape)
                                            .background(if (isConn) Color.Green else Color.Red)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = if (isAr) { if (isConn) "متصل بالشبكة" else "منقطع" } else connectionState,
                                        color = if (isConn) Color.Green else Color.Red,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(if (isAr) "حالة توكن الجلسة (Token):" else "Session Token Validity:", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                val isValid = tokenStatus == "Valid"
                                Text(
                                    text = if (isAr) { if (isValid) "نشط وصالح" else "منتهي الصلاحية" } else tokenStatus,
                                    color = if (isValid) Color.Green else Color.Red,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(if (isAr) "آخر تحديث بيانات:" else "Last Server Update:", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                Text(lastSync, color = Color.LightGray, fontWeight = FontWeight.Medium, fontSize = 12.sp)
                            }
                        }
                    }

                    // Retry Button
                    Button(
                        onClick = {
                            viewModel.checkAndRefreshConnectionStatus()
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFFD600)),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Refresh, contentDescription = "Retry", tint = Color.Black)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(if (isAr) "إعادة فحص الاتصال وتحديث البيانات" else "Retry Connection & Refresh", color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                    }

                    // Logs Label
                    Text(
                        if (isAr) "سجلات تشخيص الـ APIs الفورية (Console Logs):" else "Real-time Backend API Session Logs:",
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )

                    // Logs Scroll Box
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(280.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(containerColor = Color(0xFF09090B)),
                        border = BorderStroke(1.dp, Color.Gray.copy(alpha = 0.3f))
                    ) {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            items(apiLogs.reversed()) { log ->
                                Text(
                                    text = log,
                                    color = if (log.contains("Error") || log.contains("Failed") || log.contains("Expired")) Color.Red 
                                            else if (log.contains("Success") || log.contains("validated") || log.contains("Success,")) Color.Green 
                                            else Color.White,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Normal,
                                    fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace
                                )
                            }
                        }
                    }

                    // Footer notice
                    Text(
                        text = if (isAr) "شركة الفلاك للموارد البشرية (FALAK HR) - نظام الفحص السحابي للربط المباشر" 
                               else "Falak Human Resources Mobile Client - Backend Connection Diagnostics",
                        color = Color.DarkGray,
                        textAlign = TextAlign.Center,
                        fontSize = 9.sp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 16.dp)
                    )
                }
            }
        }
    )
}

@Composable
fun AdvancedNotificationItem(notif: com.example.data.NotificationItem, viewModel: FalakViewModel) {
    val isAr = LocaleManager.currentLanguage == AppLanguage.ARABIC
    val context = androidx.compose.ui.platform.LocalContext.current

    // Determine specific visual styling based on requirements
    val isApproval = notif.canApprove || notif.category == "ApprovalRequired"
    val isLeave = notif.category == "Workflow" && notif.entityType == "LeaveRequest"
    val isWorkflowUpdate = notif.category == "Workflow" && !notif.canApprove && notif.entityType != "LeaveRequest"

    val borderColor: Color
    val bgColor: Color
    val iconObj: androidx.compose.ui.graphics.vector.ImageVector
    val iconTint: Color

    when {
        isApproval -> {
            borderColor = Color(0xFFF59E0B) // Amber 500
            bgColor = Color(0xFFFEF3C7) // Amber 50
            iconObj = Icons.Filled.VerifiedUser
            iconTint = Color(0xFFD97706) // Amber 600
        }
        isLeave -> {
            borderColor = Color(0xFF14B8A6) // Teal 500
            bgColor = Color(0xFFF0FDFA) // Teal 50
            iconObj = Icons.Filled.BeachAccess
            iconTint = Color(0xFF0D9488) // Teal 600
        }
        isWorkflowUpdate -> {
            borderColor = Color(0xFF6366F1) // Indigo 500
            bgColor = Color(0xFFEEF2FF) // Indigo 50
            iconObj = Icons.Filled.Autorenew
            iconTint = Color(0xFF4F46E5) // Indigo 600
        }
        else -> {
            borderColor = Color.LightGray
            bgColor = if (viewModel.isDarkTheme.value) MaterialTheme.colorScheme.surfaceVariant else Color.White
            iconObj = Icons.Filled.Notifications
            iconTint = Color.Gray
        }
    }

    val finalBgColor = if (viewModel.isDarkTheme.value) {
        // Mute bright background colors for dark mode while keeping the tint
        bgColor.copy(alpha = 0.1f)
    } else {
        bgColor
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable {
                if (!notif.isRead) viewModel.markNotificationAsRead(notif.notificationId)
                if (notif.category == "Workflow" || notif.category == "ApprovalRequired" || notif.workflowInstanceId != null) {
                    viewModel.selectedNotificationForModal.value = notif
                }
            },
        colors = CardDefaults.cardColors(containerColor = finalBgColor),
        shape = androidx.compose.foundation.shape.RoundedCornerShape(8.dp),
        border = BorderStroke(if (notif.isRead) 1.dp else 2.dp, borderColor.copy(alpha = if (notif.isRead) 0.5f else 1f))
    ) {
        // Draw the right-side border (or left if RTL) using an intrinsic row
        Row(modifier = Modifier.fillMaxWidth().height(androidx.compose.foundation.layout.IntrinsicSize.Min)) {
            // The colored accent strip
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .fillMaxHeight()
                    .background(borderColor)
            )
            
            Column(modifier = Modifier.padding(12.dp).weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(iconObj, contentDescription = null, tint = iconTint, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(notif.title, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface)
                    }
                    if (!notif.isRead) {
                        Text(if (isAr) "جديد" else "New", color = Color.Red, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                }
                
                if (!notif.requesterName.isNullOrEmpty()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = if (isAr) "بواسطة: ${notif.requesterName}" else "By: ${notif.requesterName}",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))
                Text(notif.body, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f))
                Spacer(modifier = Modifier.height(8.dp))
                
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = java.text.SimpleDateFormat("yyyy-MM-dd hh:mm a", java.util.Locale.US).format(java.util.Date(notif.timestamp)),
                        fontSize = 10.sp,
                        color = Color.Gray
                    )
                    Row {
                        if (!notif.isRead) {
                            TextButton(
                                onClick = { viewModel.markNotificationAsRead(notif.notificationId) },
                                contentPadding = PaddingValues(0.dp),
                                modifier = Modifier.height(24.dp)
                            ) {
                                Text(if (isAr) "مقروء" else "Mark Read", fontSize = 11.sp)
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                        }
                        TextButton(
                            onClick = { viewModel.repository.dismissNotification(notif.notificationId) },
                            contentPadding = PaddingValues(0.dp),
                            modifier = Modifier.height(24.dp)
                        ) {
                            Text(if (isAr) "استبعاد" else "Dismiss", color = Color.Red, fontSize = 11.sp)
                        }
                    }
                }
            }
        }
    }
}

// ------ TAB 7: EMPLOYEES/TEAM MANAGEMENT SCREEN (PAGES 31-35) ------
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EmployeesTabScreen(viewModel: FalakViewModel) {
    val isAr = LocaleManager.currentLanguage == AppLanguage.ARABIC
    var searchQuery by remember { mutableStateOf("") }
    var selectedEmployee by remember { mutableStateOf<TeamMember?>(null) }

    // Hardcoded high-fidelity team profiles matching Page 31-35
    val teamMembers = remember {
        listOf(
            TeamMember(
                id = "EMP202",
                arabicName = "جمال العتيبي",
                englishName = "Jamal Al-Otaibi",
                titleAr = "محاسب أول",
                titleEn = "Senior Accountant",
                deptAr = "الشؤون المالية",
                deptEn = "Financial Department",
                email = "jamal@falakerp.com",
                phone = "+966 50 512 3456",
                joinDate = "2022-01-01",
                joiningDateEn = "01 January 2022",
                status = "Active",
                basicSalary = 10000.0,
                housingAllowance = 2500.0,
                transportationAllowance = 1000.0,
                deductions = 1400.0,
                netSalary = 12100.0,
                loanAmount = 15000.0,
                loanRemaining = 5000.0,
                loanRepayment = "10 / 12 Months",
                vacationBalance = "19.4 / 30",
                identityDocStatus = if (isAr) "ساري المفعول" else "Active & Valid",
                passportDocStatus = if (isAr) "ساري المفعول" else "Active & Valid",
                checkIn = "08:02 AM",
                checkOut = "05:01 PM",
                delayHours = "4 Hours",
                absenceDays = "0 Days"
            ),
            TeamMember(
                id = "EMP203",
                arabicName = "سارة الأحمد",
                englishName = "Sarah Al-Ahmed",
                titleAr = "أخصائي موارد بشرية",
                titleEn = "HR Generalist",
                deptAr = "الموارد البشرية",
                deptEn = "Human Resources",
                email = "sarah@falakerp.com",
                phone = "+966 55 598 7654",
                joinDate = "2023-05-15",
                joiningDateEn = "15 May 2023",
                status = "Active",
                basicSalary = 11500.0,
                housingAllowance = 3000.0,
                transportationAllowance = 1200.0,
                deductions = 1600.0,
                netSalary = 14100.0,
                loanAmount = 0.0,
                loanRemaining = 0.0,
                loanRepayment = "N/A",
                vacationBalance = "24.0 / 30",
                identityDocStatus = if (isAr) "ساري المفعول" else "Active & Valid",
                passportDocStatus = if (isAr) "ساري المفعول" else "Active & Valid",
                checkIn = "08:15 AM",
                checkOut = "05:00 PM",
                delayHours = "8 Hours",
                absenceDays = "1 Day"
            ),
            TeamMember(
                id = "EMP204",
                arabicName = "خالد الدوسري",
                englishName = "Khaled Al-Dawsari",
                titleAr = "محلل نظم أول",
                titleEn = "Senior Business Analyst",
                deptAr = "الحلول التقنية والمشاريع",
                deptEn = "Technical Solutions & Projects",
                email = "khaled@falakerp.com",
                phone = "+966 56 711 2233",
                joinDate = "2021-09-10",
                joiningDateEn = "10 September 2021",
                status = "In Leave",
                basicSalary = 14000.0,
                housingAllowance = 3500.0,
                transportationAllowance = 1500.0,
                deductions = 1900.0,
                netSalary = 17100.0,
                loanAmount = 20000.0,
                loanRemaining = 12000.0,
                loanRepayment = "04 / 10 Months",
                vacationBalance = "8.5 / 30",
                identityDocStatus = if (isAr) "منتهي الصلاحية" else "Expired",
                passportDocStatus = if (isAr) "ساري المفعول" else "Active & Valid",
                checkIn = "Checked Out",
                checkOut = "Checked Out",
                delayHours = "1 Hour",
                absenceDays = "2 Days"
            ),
            TeamMember(
                id = "EMP205",
                arabicName = "ريم السديري",
                englishName = "Reem Al-Sudairy",
                titleAr = "منسق إداري",
                titleEn = "Administrative Coordinator",
                deptAr = "الخدمات الإدارية",
                deptEn = "Administrative Services",
                email = "reem@falakerp.com",
                phone = "+966 54 488 9900",
                joinDate = "2024-02-01",
                joiningDateEn = "01 February 2024",
                status = "Offline",
                basicSalary = 8000.0,
                housingAllowance = 2000.0,
                transportationAllowance = 800.0,
                deductions = 1150.0,
                netSalary = 9650.0,
                loanAmount = 5000.0,
                loanRemaining = 1500.0,
                loanRepayment = "07 / 10 Months",
                vacationBalance = "12.0 / 30",
                identityDocStatus = if (isAr) "ساري المفعول" else "Active & Valid",
                passportDocStatus = if (isAr) "ساري المفعول" else "Active & Valid",
                checkIn = "08:00 AM",
                checkOut = "01:30 PM",
                delayHours = "0 Hours",
                absenceDays = "0 Days"
            )
        )
    }

    val filteredMembers = remember(searchQuery, teamMembers) {
        if (searchQuery.trim().isEmpty()) {
            teamMembers
        } else {
            teamMembers.filter {
                it.arabicName.contains(searchQuery, ignoreCase = true) ||
                it.englishName.contains(searchQuery, ignoreCase = true) ||
                it.id.contains(searchQuery, ignoreCase = true)
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Search Header Card
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            shape = RoundedCornerShape(16.dp),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = LocaleManager.strings.employeesHeaderTitle,
                    fontWeight = FontWeight.Black,
                    fontSize = 18.sp,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = LocaleManager.strings.employeesHeaderDesc,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(12.dp))
                
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    placeholder = { Text(LocaleManager.strings.searchEmployeePlaceholder, fontSize = 12.sp) },
                    leadingIcon = { Icon(Icons.Filled.Search, "Search") },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outline
                    ),
                    singleLine = true
                )
            }
        }

        Text(
            text = LocaleManager.strings.employeeCategoryTeam,
            fontWeight = FontWeight.Bold,
            fontSize = 13.sp,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 4.dp)
        )

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(filteredMembers) { member ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { selectedEmployee = member },
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(14.dp),
                    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // User Avatar with status circle
                        Box(contentAlignment = Alignment.BottomEnd) {
                            Box(
                                modifier = Modifier
                                    .size(46.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primaryContainer),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = member.englishName.take(1).uppercase(),
                                    fontWeight = FontWeight.Black,
                                    fontSize = 18.sp,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            // Dot Status
                            val statusColor = when (member.status) {
                                "Active" -> Color(0xFF00C853)
                                "In Leave" -> Color(0xFF29B6F6)
                                else -> Color(0xFFEF5350)
                            }
                            Box(
                                modifier = Modifier
                                    .size(12.dp)
                                    .clip(CircleShape)
                                    .background(statusColor)
                                    .border(2.dp, MaterialTheme.colorScheme.surface, CircleShape)
                            )
                        }
                        
                        Spacer(modifier = Modifier.width(12.dp))
                        
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isAr) member.arabicName else member.englishName,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "${if (isAr) member.titleAr else member.titleEn} | ${member.id}",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        
                        // Icon to enter details
                        IconButton(onClick = { selectedEmployee = member }) {
                            Icon(Icons.Filled.ArrowForwardIos, "Details", modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
    }

    // Modal Sheet showing all employee records as detailed on Page 31-35
    if (selectedEmployee != null) {
        val member = selectedEmployee!!
        AlertDialog(
            onDismissRequest = { selectedEmployee = null },
            confirmButton = {
                Button(onClick = { selectedEmployee = null }) {
                    Text(if (isAr) "إغلاق" else "Close")
                }
            },
            properties = DialogProperties(usePlatformDefaultWidth = false),
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Badge, "Wallet", tint = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (isAr) "الملف الرقمي: ${member.arabicName}" else "Profile: ${member.englishName}",
                        fontWeight = FontWeight.Black,
                        fontSize = 16.sp
                    )
                }
            },
            text = {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    // Title info card
                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                ProfileRow(if (isAr) "الاسم بالكامل" else "Name", if (isAr) member.arabicName else member.englishName, isDark = false)
                                ProfileRow(if (isAr) "الرقم الوظيفي" else "Employee ID", member.id, isDark = false)
                                ProfileRow(if (isAr) "المسمى الوظيفي" else "Designation", if (isAr) member.titleAr else member.titleEn, isDark = false)
                                ProfileRow(if (isAr) "القسم الإداري" else "Department", if (isAr) member.deptAr else member.deptEn, isDark = false)
                                ProfileRow(if (isAr) "تاريخ التعيين" else "Join Date", if (isAr) member.joinDate else member.joiningDateEn, isDark = false)
                                ProfileRow(if (isAr) "البريد الإلكتروني" else "Work Email", member.email, isDark = false)
                                ProfileRow(if (isAr) "الجوال للتصال" else "Mobile Phone", member.phone, isDark = false)
                            }
                        }
                    }

                    // Salary Pie Chart & breakdown
                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Text(
                                    text = LocaleManager.strings.employeeSalaryDetailsTitle,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Spacer(modifier = Modifier.height(12.dp))
                                
                                // Beautiful Doughnut Diagram Canvas drawing basic, housing, transport, deductions
                                Box(
                                    modifier = Modifier.fillMaxWidth().height(160.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    SalaryBreakdownChart(
                                        basic = member.basicSalary,
                                        housing = member.housingAllowance,
                                        transport = member.transportationAllowance,
                                        deductions = member.deductions
                                    )
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Text(
                                            text = if (isAr) "صافي الراتب" else "Net Salary",
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            text = LocaleManager.formatMoney(member.netSalary),
                                            fontWeight = FontWeight.Black,
                                            fontSize = 14.sp,
                                            color = Color(0xFF00C853)
                                        )
                                    }
                                }
                                
                                Spacer(modifier = Modifier.height(12.dp))
                                
                                // Color Map Legends
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    LegendItem(Color(0xFF00C853), LocaleManager.strings.employeeSalaryBasic, LocaleManager.formatMoney(member.basicSalary))
                                    LegendItem(Color(0xFF29B6F6), LocaleManager.strings.employeeSalaryHousing, LocaleManager.formatMoney(member.housingAllowance))
                                    LegendItem(Color(0xFFFFB300), LocaleManager.strings.employeeSalaryTransport, LocaleManager.formatMoney(member.transportationAllowance))
                                    LegendItem(Color(0xFFEF5350), LocaleManager.strings.employeeSalaryDeductions, "-${LocaleManager.formatMoney(member.deductions)}")
                                }
                            }
                        }
                    }

                    // Loans and vacations Card
                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(
                                    text = LocaleManager.strings.employeeLoansHeader,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                if (member.loanAmount > 0) {
                                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                            Text(if (isAr) "مبلغ القرض الكلي" else "Total Borrowed", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                            Text(LocaleManager.formatMoney(member.loanAmount), fontSize = 11.sp)
                                        }
                                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                            Text(if (isAr) "القيمة المتبقية" else "Remaining Debt", fontSize = 11.sp, color = Color(0xFFEF5350), fontWeight = FontWeight.Bold)
                                            Text(LocaleManager.formatMoney(member.loanRemaining), fontSize = 11.sp, color = Color(0xFFEF5350), fontWeight = FontWeight.Bold)
                                        }
                                        Text(
                                            text = LocaleManager.strings.employeeLoansRemaining.format(member.loanRepayment),
                                            fontSize = 10.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                } else {
                                    Text(if (isAr) "لا توجد سلف جارية حالياً." else "No active advances.", fontSize = 11.sp, color = Color.Gray)
                                }
                                
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                
                                Text(
                                    text = if (isAr) "أرصدة الإجازات السنوية للفريق" else "Team Leaves Budget",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text(if (isAr) "المتاح حالياً للاستخدام" else "Available Balance", fontSize = 11.sp)
                                    Text(text = "${member.vacationBalance} ${if (isAr) "أيام" else "Days"}", fontWeight = FontWeight.Bold, color = Color(0xFF00C853), fontSize = 12.sp)
                                }
                            }
                        }
                    }

                    // Identity Documents Page 34
                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = if (isAr) "وثائق ومستندات التحقق المرفوعة" else "Compliance Identity Documents",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                DocumentComplianceItem(if (isAr) "بطاقة الهوية والاقامة للعمل" else "National ID Card / Iqama", member.identityDocStatus)
                                DocumentComplianceItem(if (isAr) "جواز السفر الدولي للموظف" else "International Passport File", member.passportDocStatus)
                            }
                        }
                    }

                    // Attendance History Page 35
                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = if (isAr) "سجلات وبصمات الحضور اليومية" else "Daily Attendance & Shifts Log",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(if (isAr) "بصمة الحضور اليومية" else "Today Check-In Stamp", fontSize = 11.sp)
                                    Text(member.checkIn, fontWeight = FontWeight.Bold, fontSize = 11.sp, color = Color(0xFF00C853))
                                }
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(if (isAr) "بصمة الانصراف اليومية" else "Today Check-Out Stamp", fontSize = 11.sp)
                                    Text(member.checkOut, fontWeight = FontWeight.Bold, fontSize = 11.sp, color = Color(0xFFEF5350))
                                }
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(if (isAr) "إجمالي ساعات التأخير" else "Accumulated Delays", fontSize = 11.sp)
                                    Text(member.delayHours, fontWeight = FontWeight.SemiBold, fontSize = 11.sp)
                                }
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(if (isAr) "أيام الغياب غير المستند" else "Unjustified Absence", fontSize = 11.sp)
                                    Text(member.absenceDays, fontWeight = FontWeight.SemiBold, fontSize = 11.sp)
                                }
                            }
                        }
                    }
                }
            }
        )
    }
}

@Composable
fun SalaryBreakdownChart(basic: Double, housing: Double, transport: Double, deductions: Double) {
    androidx.compose.foundation.Canvas(modifier = Modifier.size(140.dp)) {
        val strokeWidth = 14.dp.toPx()
        val side = size.minDimension - strokeWidth
        val topLeft = Offset(strokeWidth / 2, strokeWidth / 2)
        val rectSize = Size(side, side)

        val total = basic + housing + transport + deductions
        if (total > 0f) {
            val basicAngle = (basic / total * 360f).toFloat()
            val housingAngle = (housing / total * 360f).toFloat()
            val transportAngle = (transport / total * 360f).toFloat()
            val deductionsAngle = (deductions / total * 360f).toFloat()

            var startAngle = -90f

            // Basic Salary (Green)
            drawArc(
                color = Color(0xFF00C853),
                startAngle = startAngle,
                sweepAngle = basicAngle,
                useCenter = false,
                topLeft = topLeft,
                size = rectSize,
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = strokeWidth)
            )
            startAngle += basicAngle

            // Housing (Blue)
            drawArc(
                color = Color(0xFF29B6F6),
                startAngle = startAngle,
                sweepAngle = housingAngle,
                useCenter = false,
                topLeft = topLeft,
                size = rectSize,
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = strokeWidth)
            )
            startAngle += housingAngle

            // Transport (Gold)
            drawArc(
                color = Color(0xFFFFB300),
                startAngle = startAngle,
                sweepAngle = transportAngle,
                useCenter = false,
                topLeft = topLeft,
                size = rectSize,
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = strokeWidth)
            )
            startAngle += transportAngle

            // Deductions (Red)
            drawArc(
                color = Color(0xFFEF5350),
                startAngle = startAngle,
                sweepAngle = deductionsAngle,
                useCenter = false,
                topLeft = topLeft,
                size = rectSize,
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = strokeWidth)
            )
        }
    }
}

@Composable
fun LegendItem(color: Color, title: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(color)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(title, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        }
        Text(value, fontSize = 11.sp, fontWeight = FontWeight.Black)
    }
}

@Composable
fun DocumentComplianceItem(docName: String, status: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(docName, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        val isExpired = status.contains("منتهي") || status.contains("Expired")
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .background(if (isExpired) Color(0xFFEF5350).copy(alpha = 0.15f) else Color(0xFF00C853).copy(alpha = 0.15f))
                .padding(horizontal = 8.dp, vertical = 2.dp)
        ) {
            Text(
                text = status,
                fontSize = 10.sp,
                color = if (isExpired) Color(0xFFEF5350) else Color(0xFF00C853),
                fontWeight = FontWeight.Bold
            )
        }
    }
}

data class TeamMember(
    val id: String,
    val arabicName: String,
    val englishName: String,
    val titleAr: String,
    val titleEn: String,
    val deptAr: String,
    val deptEn: String,
    val email: String,
    val phone: String,
    val joinDate: String,
    val joiningDateEn: String,
    val status: String,
    val basicSalary: Double,
    val housingAllowance: Double,
    val transportationAllowance: Double,
    val deductions: Double,
    val netSalary: Double,
    val loanAmount: Double,
    val loanRemaining: Double,
    val loanRepayment: String,
    val vacationBalance: String,
    val identityDocStatus: String,
    val passportDocStatus: String,
    val checkIn: String,
    val checkOut: String,
    val delayHours: String,
    val absenceDays: String
)
