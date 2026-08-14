package com.example.data

import android.content.Context
import android.util.Log
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.*
import java.util.concurrent.TimeUnit
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import com.squareup.moshi.Json

// 1. Dynamic Backend Configuration Store
class BackendConfigManager(context: Context) {
    private val prefs = context.getSharedPreferences("backend_config_prefs", Context.MODE_PRIVATE)

    fun getApiDomain(): String {
        val domain = prefs.getString("api_domain", "https://api.falakerp.com/") ?: "https://api.falakerp.com/"
        return if (domain.endsWith("/")) domain else "$domain/"
    }

    fun getEnvironment(): String {
        return prefs.getString("environment", "Development") ?: "Development"
    }

    fun isConfigured(): Boolean {
        return prefs.getBoolean("is_configured", false)
    }

    fun setConfig(domain: String, env: String) {
        prefs.edit()
            .putString("api_domain", domain)
            .putString("environment", env)
            .putBoolean("is_configured", true)
            .apply()
    }

    fun getThemeIsDark(): Boolean {
        return prefs.getBoolean("theme_is_dark", true)
    }

    fun setThemeIsDark(isDark: Boolean) {
        prefs.edit().putBoolean("theme_is_dark", isDark).apply()
    }

    fun getThemeStyle(): String {
        return prefs.getString("theme_style", "corporate") ?: "corporate"
    }

    fun setThemeStyle(style: String) {
        prefs.edit().putString("theme_style", style).apply()
    }

    fun reset() {
        prefs.edit().clear().apply()
    }
}

// 2. Data Transfer Objects for API request/response

data class LoginRequest(
    @Json(name = "Username") val username: String,
    @Json(name = "Password") val password: String,
    @Json(name = "Subdomain") val subdomain: String = "",
    @Json(name = "BranchNo") val branchNo: String = "1",
    @Json(name = "YearNo") val yearNo: String = "2025"
)

data class BiometricLoginRequest(
    @Json(name = "BiometricToken") val biometricToken: String,
    @Json(name = "DeviceFingerprint") val deviceFingerprint: String,
    @Json(name = "BranchNo") val branchNo: String = "1",
    @Json(name = "YearNo") val yearNo: String = "2025"
)

data class LeaveReportDto(
    @Json(name = "LeaveId") val leaveId: String,
    @Json(name = "LeaveType") val leaveType: String,
    @Json(name = "StartDate") val startDate: String,
    @Json(name = "EndDate") val endDate: String,
    @Json(name = "Status") val status: String
)

data class WorkflowRequestDto(
    @Json(name = "Id") val id: String? = null,
    @Json(name = "RequestNumber") val requestNumber: String? = null,
    @Json(name = "Title") val title: String? = null,
    @Json(name = "RequestTypeName") val requestTypeName: String? = null,
    @Json(name = "WorkflowStatus") val workflowStatus: String? = null,
    @Json(name = "Status") val status: String? = null,
    @Json(name = "StatusText") val statusText: String? = null,
    @Json(name = "StatusColor") val statusColor: String? = null,
    @Json(name = "PriorityText") val priorityText: String? = null,
    @Json(name = "Priority") val priority: String? = null,
    @Json(name = "CreatedAt") val createdAt: String? = null,
    @Json(name = "WaitingTimeText") val waitingTimeText: String? = null,
    @Json(name = "WorkflowInstanceId") val workflowInstanceId: String? = null,
    @Json(name = "Description") val description: String? = null,
    @Json(name = "SubmittedAt") val submittedAt: String? = null,
    @Json(name = "CompletedAt") val completedAt: String? = null,
    @Json(name = "WaitingDays") val waitingDays: Int? = null,
    @Json(name = "RequesterName") val requesterName: String? = null,
    @Json(name = "WorkflowName") val workflowName: String? = null,
    @Json(name = "WorkflowCurrentStep") val workflowCurrentStep: Int? = null
)

data class MyRequestsResponse(
    @Json(name = "Status") val status: Int?,
    @Json(name = "Data") val data: List<WorkflowRequestDto>? = emptyList(),
    @Json(name = "Title") val title: String?,
    @Json(name = "MessageKey") val messageKey: String?
)

data class LoginResponse(
    @Json(name = "Status") val status: Int?,
    @Json(name = "Data") val data: UserSessionData?
)

data class UserSessionData(
    @Json(name = "AccessToken") val accessToken: String? = null,
    @Json(name = "accessToken") val accessToken_lc: String? = null,
    @Json(name = "jwtToken") val jwtToken: String? = null,
    
    @Json(name = "RefreshToken") val refreshToken: String? = null,
    @Json(name = "refreshToken") val refreshToken_lc: String? = null,
    
    @Json(name = "TokenType") val tokenType: String? = null,
    @Json(name = "Username") val username: String? = null,
    @Json(name = "TenantId") val tenantId: String? = null,
    @Json(name = "BranchNo") val branchNo: String? = null,
    @Json(name = "YearNo") val yearNo: String? = null,
    @Json(name = "ExpiresIn") val expiresIn: Int? = null,

    // User Id lookups
    @Json(name = "UserNo") val userNo: String? = null,
    @Json(name = "userNo") val userNo_lc: String? = null,
    @Json(name = "UserId") val userId: String? = null,
    @Json(name = "userId") val userId_lc: String? = null,
    @Json(name = "Id") val id: String? = null,
    @Json(name = "id") val id_lc: String? = null,

    // User Display name lookups
    @Json(name = "UserDisplayName") val userDisplayName: String? = null,
    @Json(name = "userDisplayName") val userDisplayName_lc: String? = null,
    @Json(name = "DisplayName") val displayName: String? = null,
    @Json(name = "displayName") val displayName_lc: String? = null,
    @Json(name = "FullName") val fullName: String? = null,
    @Json(name = "fullName") val fullName_lc: String? = null,

    // Employee references
    @Json(name = "IsEmployee") val isEmployee: Boolean? = null,
    @Json(name = "isEmployee") val isEmployee_lc: Boolean? = null,
    
    @Json(name = "EMPLOYEE_Id") val employeeId_caps: String? = null,
    @Json(name = "EmployeeId") val employeeId_mid: String? = null,
    @Json(name = "employeeId") val employeeId_lc: String? = null,
    @Json(name = "EmployeeID") val employeeId_caps2: String? = null,

    @Json(name = "EMPLOYEE_NUMBER") val employeeNumber_caps: String? = null,
    @Json(name = "EmployeeNumber") val employeeNumber_mid: String? = null,
    @Json(name = "employeeNumber") val employeeNumber_lc: String? = null,
    @Json(name = "EmployeeNo") val employeeNo_mid: String? = null,
    
    @Json(name = "Role") val role: String? = null,
    @Json(name = "role") val role_lc: String? = null,
    @Json(name = "EmployeeNameEn") val employeeNameEn: String? = null
)

data class RefreshResponse(
    val jwtToken: String,
    val refreshToken: String
)

data class ProfileResponse(
    @Json(name = "Status") val status: Int?,
    @Json(name = "Data") val data: ProfileData?
)

data class ProfileData(
    @Json(name = "EmployeeId") val employeeId: String?,
    @Json(name = "EmployeeNo") val employeeNo: Int?,
    @Json(name = "ArabicName") val arabicName: String?,
    @Json(name = "EnglishName") val englishName: String?,
    @Json(name = "FirstName") val firstName: String?,
    @Json(name = "MiddleName") val middleName: String?,
    @Json(name = "LastName") val lastName: String?,
    @Json(name = "DateOfBirth") val dateOfBirth: String?,
    @Json(name = "Gender") val gender: String?,
    @Json(name = "MaritalStatus") val maritalStatus: String?,
    @Json(name = "CivilIdentityNumber") val civilIdentityNumber: String?,
    @Json(name = "Mobile") val mobile: String?,
    @Json(name = "MobileCode") val mobileCode: String?,
    @Json(name = "WorkEmail") val workEmail: String?,
    @Json(name = "Address") val address: String?,
    @Json(name = "EmergencyContact") val emergencyContact: String?,
    @Json(name = "ExtensionNumber") val extensionNumber: String?,
    @Json(name = "PhotoPath") val photoPath: String?,
    @Json(name = "JoiningDate") val joiningDate: String?,
    @Json(name = "EmployeeStatus") val employeeStatus: String?,
    @Json(name = "DepartmentId") val departmentId: String?,
    @Json(name = "DepartmentName") val departmentName: String?,
    @Json(name = "JobTitleId") val jobTitleId: String?,
    @Json(name = "JobTitleName") val jobTitleName: String?,
    @Json(name = "JobGradeName") val jobGradeName: String?,
    @Json(name = "ContractTypeName") val contractTypeName: String?,
    @Json(name = "LineManagerName") val lineManagerName: String?,
    @Json(name = "PhotoFileName") val photoFileName: String?,
    @Json(name = "VacationAllowance") val vacationAllowance: Int? = null,
    @Json(name = "JobGradeId") val jobGradeId: String? = null,
    @Json(name = "ContractTypeId") val contractTypeId: String? = null,
    @Json(name = "ContractStatus") val contractStatus: String? = null,
    @Json(name = "ContractExpiration") val contractExpiration: String? = null,
    @Json(name = "LineManagerId") val lineManagerId: String? = null,
    @Json(name = "LineManagerEmail") val lineManagerEmail: String? = null,
    @Json(name = "PassportNumber") val passportNumber: String? = null,
    @Json(name = "PassportExpiration") val passportExpiration: String? = null,
    @Json(name = "IqamaExpiration") val iqamaExpiration: String? = null,
    @Json(name = "GosNumber") val gosNumber: String? = null
)

data class PunchRequest(
    val employeeId: String,
    val punchTime: String,
    val punchType: String,
    val latitude: Double,
    val longitude: Double,
    val deviceInfo: String,
    val isOffline: Boolean = false
)

data class PunchResponse(
    val Status: Int,
    val Title: String,
    val Data: PunchResponseData
)
data class PunchResponseData(val punchId: String, val time: String)

data class LeaveRequestData(
    val START_DATE: String,
    val END_DATE: String,
    val DELEGATE_TO_REPLACER: Boolean,
    val CONTACT_Id_DURING_LEAVE: String,
    val NOTE: String
)

data class LeaveResponseData(
    @Json(name = "Id") val id: String? = null
)

data class LeaveResponse(
    @Json(name = "Status") val status: Int? = null,
    @Json(name = "Title") val title: String? = null,
    @Json(name = "MessageKey") val messageKey: String? = null,
    @Json(name = "Data") val data: LeaveResponseData? = null
)

data class GenericApiResponse(
    @Json(name = "code") val code: Int? = null,
    @Json(name = "message") val message: String? = null,
    @Json(name = "data") val data: Any? = null
)

data class CommonResponse(
    val status: String,
    val message: String
)

data class PayslipData(
    val basicSalary: Double,
    val housingAllowance: Double,
    val transportationAllowance: Double,
    val deductions: Double,
    val gosiDeduction: Double,
    val netSalary: Double
)

data class PayslipResponse(
    val Status: Int,
    val Data: PayslipData
)

data class AssetDto(
    val assetId: String,
    val assetName: String,
    val serialNumber: String,
    val assignedDate: String
)

data class AssetsResponse(
    val items: List<AssetDto>
)

data class PerformanceDto(
    val period: String,
    val kpiScore: Double,
    val comments: String,
    val rating: String // "A" | "B" | "C" | etc
)

data class PerformanceResponse(
    val records: List<PerformanceDto>
)

data class TaskDto(
    val taskId: String,
    val title: String,
    val status: String, // "New" | "In_Progress" | "Completed"
    val dueDate: String
)

data class TasksResponse(
    val items: List<TaskDto>
)

data class LeaveTypeDto(
    @Json(name = "LEAVE_ID") val leaveId: Int? = null,
    @Json(name = "LEAVE_NAME") val leaveName: String?,
    @Json(name = "LeaveGroup") val leaveGroup: String? = null,
    @Json(name = "RequiresAttachment") val requiresAttachment: Boolean? = false,
    @Json(name = "MIN_UNIT") val minUnit: Double? = null,
    @Json(name = "UNIT") val unit: String? = null
)

data class LeaveTypeResponse(
    @Json(name = "Status") val status: Int? = null,
    @Json(name = "Data") val data: LeaveTypeDataWrapper? = null
)

data class LeaveTypeDataWrapper(
    @Json(name = "ITEMS") val items: List<LeaveTypeDto>? = emptyList()
)

data class EmployeeBalanceDto(
    @Json(name = "LeaveTypeId") val leaveTypeId: String? = null,
    @Json(name = "LeaveId") val leaveId: Int? = null,
    @Json(name = "LeaveType") val leaveType: Int? = null,
    @Json(name = "LeaveName") val leaveName: String? = null,
    @Json(name = "LeaveName_A") val leaveNameA: String? = null,
    @Json(name = "LeaveName_E") val leaveNameE: String? = null,
    @Json(name = "IsInitialized") val isInitialized: Boolean? = null,
    @Json(name = "LeaveRemaining") val leaveRemaining: Double? = null,
    @Json(name = "CurrentLimit") val currentLimit: Double? = null,
    @Json(name = "LeaveUsed") val leaveUsed: Double? = null,
    @Json(name = "LeaveGroup") val leaveGroup: String? = null,
    @Json(name = "UNIT") val unit: String? = null,
    @Json(name = "MIN_UNIT") val minUnit: Double? = null,
    @Json(name = "RequiresAttachment") val requiresAttachment: Boolean? = false,
    @Json(name = "LeaveTypeName") val leaveTypeName: String? = null,
    @Json(name = "LeaveLimit") val leaveLimit: Double? = null,
    @Json(name = "TotalDays") val totalDays: Int? = null,
    @Json(name = "DefaultLimit") val defaultLimit: Double? = null,
    @Json(name = "UsedDays") val usedDays: Int? = null,
    @Json(name = "RemainingDays") val remainingDays: Int? = null,
    @Json(name = "LeaveReserved") val leaveReserved: Double? = null,
    @Json(name = "OpeningBalance") val openingBalance: Double? = null,
    @Json(name = "CarriedForwardBalance") val carriedForwardBalance: Double? = null,
    @Json(name = "ExpiredBalance") val expiredBalance: Double? = null,
    @Json(name = "EarnedThisPeriod") val earnedThisPeriod: Double? = null,
    @Json(name = "LastLeaveDate") val lastLeaveDate: String? = null,
    @Json(name = "LastIncrementDate") val lastIncrementDate: String? = null,
    @Json(name = "HasBalance") val hasBalance: Boolean? = null,
    @Json(name = "Status") val status: String? = null,
    @Json(name = "CLASSIFY") val classify: String? = null,
    @Json(name = "VACATION_OR_PROSS") val vacationOrPross: String? = null
)

data class EmployeeBalanceResponse(
    @Json(name = "Status") val status: Int? = null,
    @Json(name = "Data") val data: EmployeeBalanceData? = null
)

data class EmployeeBalanceData(
    @Json(name = "EmployeeId") val employeeId: String? = null,
    @Json(name = "EmployeeName") val employeeName: String? = null,
    @Json(name = "Leaves") val leaves: List<EmployeeBalanceDto>? = emptyList()
)

data class EmployeeShiftResponse(
    @Json(name = "Success") val success: Boolean? = null,
    @Json(name = "Data") val data: EmployeeShiftData? = null
)

data class EmployeeShiftData(
    @Json(name = "EmployeeId") val employeeId: String? = null,
    @Json(name = "NumRunId") val numRunId: Int? = null,
    @Json(name = "NumRunName") val numRunName: String? = null,
    @Json(name = "HasShift") val hasShift: Boolean? = null
)

data class ShiftDetailsResponse(
    @Json(name = "Status") val status: Int? = null,
    @Json(name = "Data") val data: ShiftDetailsData? = null
)

data class ShiftDetailsData(
    @Json(name = "NUM_RUN_ID") val numRunId: Int? = null,
    @Json(name = "NAME") val name: String? = null,
    @Json(name = "START_DATE") val startDate: String? = null,
    @Json(name = "END_DATE") val endDate: String? = null,
    @Json(name = "WORK_MINS") val workMins: Int? = null
)

data class MyLeavesReportResponse(
    @Json(name = "BalanceSummary") val balanceSummary: BalanceSummaryDto? = null,
    @Json(name = "History") val history: List<LeaveHistoryDto>? = emptyList()
)

data class BalanceSummaryDto(
    @Json(name = "EmployeeId") val employeeId: String? = null,
    @Json(name = "EmployeeName") val employeeName: String? = null,
    @Json(name = "EMPLOYEE_NUMBER") val employeeNumber: Int? = null,
    @Json(name = "DepartmentId") val departmentId: String? = null,
    @Json(name = "DepartmentName") val departmentName: String? = null,
    @Json(name = "JOINING_DATE") val joiningDate: String? = null,
    @Json(name = "TotalLeaveLimit") val totalLeaveLimit: Double? = null,
    @Json(name = "TotalLeaveUsed") val totalLeaveUsed: Double? = null,
    @Json(name = "TotalLeaveRemaining") val totalLeaveRemaining: Double? = null,
    @Json(name = "TotalOpeningBalance") val totalOpeningBalance: Double? = null,
    @Json(name = "TotalCarriedForwardBalance") val totalCarriedForwardBalance: Double? = null,
    @Json(name = "TotalExpiredBalance") val totalExpiredBalance: Double? = null,
    @Json(name = "TotalEarnedThisPeriod") val totalEarnedThisPeriod: Double? = null,
    @Json(name = "TotalLeaveTypes") val totalLeaveTypes: Int? = null,
    @Json(name = "LeaveTypesWithBalance") val leaveTypesWithBalance: Int? = null,
    @Json(name = "Leaves") val leaves: List<EmployeeBalanceDto>? = emptyList(),
    @Json(name = "Note") val note: String? = null,
    @Json(name = "IsInitialized") val isInitialized: Boolean? = null,
    @Json(name = "BalanceStatus") val balanceStatus: String? = null,
    @Json(name = "LastBalanceUpdate") val lastBalanceUpdate: String? = null
)

data class LeaveHistoryDto(
    @Json(name = "TransactionNumber") val transactionNumber: String? = null,
    @Json(name = "CreatedAt") val createdAt: String? = null,
    @Json(name = "LeaveStartDate") val leaveStartDate: String? = null,
    @Json(name = "LeaveEndDate") val leaveEndDate: String? = null,
    @Json(name = "LeaveTypeId") val leaveTypeId: String? = null,
    @Json(name = "LeaveReason") val leaveReason: String? = null,
    @Json(name = "Status") val status: String? = null,
    @Json(name = "LeaveNameArabic") val leaveNameArabic: String? = null,
    @Json(name = "LeaveNameEnglish") val leaveNameEnglish: String? = null,
    @Json(name = "ProcessCategory") val processCategory: String? = null
)

data class MyShiftRequest(
    @Json(name = "StartDate") val startDate: String,
    @Json(name = "EndDate") val endDate: String
)

data class MyShiftResponse(
    @Json(name = "Success") val success: Boolean?,
    @Json(name = "Data") val data: MyShiftDataDto?
)

data class MyShiftDataDto(
    @Json(name = "Schedule") val schedule: MyShiftScheduleDto?,
    @Json(name = "Statistics") val statistics: MyShiftStatisticsDto?,
    @Json(name = "AutoSelectedPeriod") val autoSelectedPeriod: Boolean?
)

data class MyShiftScheduleDto(
    @Json(name = "WorkSchedule") val workSchedule: MyShiftWorkScheduleDto?,
    @Json(name = "Periods") val periods: List<Any>? = emptyList(),
    @Json(name = "Attendance") val attendance: MyShiftAttendanceDto?,
    @Json(name = "WeekDays") val weekDays: List<Any>? = emptyList(),
    @Json(name = "DailyWork") val dailyWork: List<Any>? = emptyList(),
    @Json(name = "Exceptions") val exceptions: List<Any>? = emptyList(),
    @Json(name = "SelectedPeriodId") val selectedPeriodId: Int?
)

data class MyShiftWorkScheduleDto(
    @Json(name = "NUM_RUN_ID") val numRunId: Int?,
    @Json(name = "NAME") val name: String?,
    @Json(name = "START_DATE") val startDate: String?,
    @Json(name = "END_DATE") val endDate: String?,
    @Json(name = "CYCLE") val cycle: Int?,
    @Json(name = "UNITS") val units: String?,
    @Json(name = "WORK_MINS") val workMins: Int?,
    @Json(name = "IS_STOP") val isStop: String?
)

data class MyShiftAttendanceDto(
    @Json(name = "PeriodName") val periodName: String?,
    @Json(name = "CheckInTime1") val checkInTime1: String?,
    @Json(name = "CheckInTime2") val checkInTime2: String?,
    @Json(name = "CheckOutTime1") val checkOutTime1: String?,
    @Json(name = "CheckOutTime2") val checkOutTime2: String?,
    @Json(name = "EndTimeSugIn") val endTimeSugIn: String?,
    @Json(name = "StartTimeSugOut") val startTimeSugOut: String?,
    @Json(name = "EndTimeSugInLate") val endTimeSugInLate: String?,
    @Json(name = "StartTimeSugOutLate") val startTimeSugOutLate: String?
)

data class MyShiftStatisticsDto(
    @Json(name = "TotalDays") val totalDays: Int?,
    @Json(name = "WorkingDays") val workingDays: Int?,
    @Json(name = "Weekends") val weekends: Int?,
    @Json(name = "TotalWorkMinutes") val totalWorkMinutes: Int?,
    @Json(name = "OfficialHolidays") val officialHolidays: Int?,
    @Json(name = "TotalWorkingHours") val totalWorkingHours: Double?,
    @Json(name = "TotalRequiredMinutes") val totalRequiredMinutes: Int?,
    @Json(name = "AverageWorkingHoursPerDay") val averageWorkingHoursPerDay: Double?,
    @Json(name = "TotalHoursFormatted") val totalHoursFormatted: String?
)

data class RunShiftDayDto(
    @Json(name = "Date") val date: String?,
    @Json(name = "IsWorkDay") val isWorkDay: Boolean?,
    @Json(name = "Status") val status: String? = null
)

data class RunShiftDayResponse(
    @Json(name = "Data") val data: List<RunShiftDayDto>? = emptyList()
)

data class SubmitLeaveRequest(
    @Json(name = "EMPLOYEE_Id") val employeeId: String,
    @Json(name = "LEAVE_GROUP") val leaveGroup: String,
    @Json(name = "LEAVE_ID") val leaveId: Int?,
    @Json(name = "FROM_DATE") val fromDate: String,
    @Json(name = "TO_DATE") val toDate: String,
    @Json(name = "FROM_TIME") val fromTime: String = "00:00",
    @Json(name = "TO_TIME") val toTime: String = "00:00",
    @Json(name = "REQUESTED_DURATION") val requestedDuration: Double,
    @Json(name = "HOURS_COUNT") val hoursCount: Double = 0.0,
    @Json(name = "DURATION_MINUTES") val durationMinutes: Double = 0.0,
    @Json(name = "EQUIVALENT_DAY") val equivalentDay: Double,
    @Json(name = "REASON") val reason: String,
    @Json(name = "DESCRIPTION") val description: String,
    @Json(name = "ATTACHMENTS") val attachments: List<LeaveAttachmentDto> = emptyList(),
    @Json(name = "MAIN_CYCLE_TYPE_NO") val mainCycleTypeNo: Int = 1,
    @Json(name = "CURRENT_CYCLE_TYPE_NO") val currentCycleTypeNo: Int = 1,
    @Json(name = "NEXT_CYCLE_TYPE_NO") val nextCycleTypeNo: Int = 2,
    @Json(name = "TRANSACTION_STATE") val transactionState: String = "DRAFT",
    @Json(name = "IS_OVERTIME") val isOvertime: Boolean = false
)

data class LeaveAttachmentDto(
    @Json(name = "operation") val operation: String = "add",
    @Json(name = "file") val file: String,
    @Json(name = "path") val path: String,
    @Json(name = "index") val index: Int = 0
)

data class RecallWorkflowRequest(
    @Json(name = "WorkflowInstanceId") val workflowInstanceId: String,
    @Json(name = "CurrentStepNumber") val currentStepNumber: Int,
    @Json(name = "Reason") val reason: String,
    @Json(name = "RecalledBy") val recalledBy: String = ""
)

data class RecallResponse(
    @Json(name = "code") val code: Int? = null,
    @Json(name = "message") val message: String? = null
)

data class WorkflowRequestDetailsResponse(
    @Json(name = "code") val code: Int? = null,
    @Json(name = "Status") val status: Int? = null,
    @Json(name = "data") val data: WorkflowRequestDetailsData? = null,
    @Json(name = "Data") val data_caps: WorkflowRequestDetailsData? = null,
    @Json(name = "message") val message: String? = null
)

data class WorkflowRequestDetailsData(
    @Json(name = "id") val id: String? = null,
    @Json(name = "Id") val id_caps: String? = null,
    @Json(name = "requestNumber") val requestNumber: String? = null,
    @Json(name = "RequestNumber") val requestNumber_caps: String? = null,
    @Json(name = "title") val title: String? = null,
    @Json(name = "Title") val title_caps: String? = null,
    @Json(name = "requestTypeName") val requestTypeName: String? = null,
    @Json(name = "RequestTypeName") val requestTypeName_caps: String? = null,
    @Json(name = "workflowStatus") val workflowStatus: String? = null,
    @Json(name = "WorkflowStatus") val workflowStatus_caps: String? = null,
    @Json(name = "status") val status: String? = null,
    @Json(name = "Status") val status_caps: String? = null,
    @Json(name = "statusText") val statusText: String? = null,
    @Json(name = "StatusText") val statusText_caps: String? = null,
    @Json(name = "statusColor") val statusColor: String? = null,
    @Json(name = "StatusColor") val statusColor_caps: String? = null,
    @Json(name = "priority") val priority: String? = null,
    @Json(name = "Priority") val priority_caps: String? = null,
    @Json(name = "priorityText") val priorityText: String? = null,
    @Json(name = "PriorityText") val priorityText_caps: String? = null,
    @Json(name = "createdAt") val createdAt: String? = null,
    @Json(name = "CreatedAt") val createdAt_caps: String? = null,
    @Json(name = "submittedAt") val submittedAt: String? = null,
    @Json(name = "SubmittedAt") val submittedAt_caps: String? = null,
    @Json(name = "completedAt") val completedAt: String? = null,
    @Json(name = "CompletedAt") val completedAt_caps: String? = null,
    @Json(name = "waitingTimeText") val waitingTimeText: String? = null,
    @Json(name = "WaitingTimeText") val waitingTimeText_caps: String? = null,
    @Json(name = "progressPercentage") val progressPercentage: Int? = null,
    @Json(name = "ProgressPercentage") val progressPercentage_caps: Int? = null,
    @Json(name = "workflowDetails") val workflowDetails: WorkflowDetailsDto? = null,
    @Json(name = "WorkflowDetails") val workflowDetails_caps: WorkflowDetailsDto? = null,
    @Json(name = "contextData") val contextData: WorkflowContextDataDto? = null,
    @Json(name = "notes") val notes: String? = null,
    @Json(name = "Description") val description_caps: String? = null,
    @Json(name = "RequestData") val requestData: String? = null,
    @Json(name = "RequesterName") val requesterName: String? = null,
    @Json(name = "RequesterEmail") val requesterEmail: String? = null,
    @Json(name = "WorkflowName") val workflowName: String? = null,
    @Json(name = "RequestType") val requestType: String? = null
)

data class WorkflowDetailsDto(
    @Json(name = "steps") val steps: List<WorkflowStepWrapperDto>? = emptyList(),
    @Json(name = "Steps") val steps_caps: List<WorkflowStepWrapperDto>? = emptyList(),
    @Json(name = "WorkflowInstanceId") val workflowInstanceId: String? = null,
    @Json(name = "WorkflowName") val workflowName: String? = null,
    @Json(name = "WorkflowStatus") val workflowStatus: String? = null,
    @Json(name = "CurrentStepNumber") val currentStepNumber: Int? = null,
    @Json(name = "TotalSteps") val totalSteps: Int? = null,
    @Json(name = "WorkflowHistory") val workflowHistory: List<WorkflowHistoryItemDto>? = emptyList()
)

data class WorkflowStepWrapperDto(
    @Json(name = "name") val name: String? = null,
    @Json(name = "StepName") val stepName: String? = null,
    @Json(name = "status") val status: String? = null,
    @Json(name = "Status") val status_caps: String? = null,
    @Json(name = "isCompleted") val isCompleted: Boolean? = null,
    @Json(name = "IsCompleted") val isCompleted_caps: Boolean? = null,
    @Json(name = "completedAt") val completedAt: String? = null,
    @Json(name = "CompletedAt") val completedAt_caps: String? = null,
    @Json(name = "approvers") val approvers: List<WorkflowApproverDto>? = emptyList(),
    @Json(name = "Approvers") val approvers_caps: List<WorkflowApproverDto>? = emptyList(),
    @Json(name = "StepNumber") val stepNumber: Int? = null,
    @Json(name = "Comments") val comments: String? = null,
    @Json(name = "RejectionReason") val rejectionReason: String? = null
)

data class WorkflowApproverDto(
    @Json(name = "userName") val userName: String? = null,
    @Json(name = "UserName") val userName_caps: String? = null,
    @Json(name = "status") val status: String? = null,
    @Json(name = "Status") val status_caps: String? = null,
    @Json(name = "isApproved") val isApproved: Boolean? = null,
    @Json(name = "IsApproved") val isApproved_caps: Boolean? = null,
    @Json(name = "responseAt") val responseAt: String? = null,
    @Json(name = "ResponseAt") val responseAt_caps: String? = null,
    @Json(name = "UserId") val userId: String? = null,
    @Json(name = "Comment") val comment: String? = null,
    @Json(name = "IsRequired") val isRequired: Boolean? = null,
    @Json(name = "IsRejected") val isRejected: Boolean? = null,
    @Json(name = "IsPending") val isPending: Boolean? = null
)

data class WorkflowHistoryItemDto(
    @Json(name = "Id") val id: String? = null,
    @Json(name = "APP_INSTANCE_Id") val appInstanceId: String? = null,
    @Json(name = "REQUEST_TYPE") val requestType: String? = null,
    @Json(name = "APP_STATUS") val appStatus: String? = null,
    @Json(name = "ACTION") val action: String? = null,
    @Json(name = "ACTION_BY") val actionBy: String? = null,
    @Json(name = "ACTION_BY_NAME") val actionByName: String? = null,
    @Json(name = "ACTION_DATE") val actionDate: String? = null,
    @Json(name = "COMMENTS") val comments: String? = null,
    @Json(name = "APPROVAL_LEVEL") val approvalLevel: Int? = null,
    @Json(name = "NEXT_APPROVER") val nextApprover: String? = null,
    @Json(name = "NEXT_APPROVER_NAME") val nextApproverName: String? = null
)

data class WorkflowContextDataDto(
    @Json(name = "REASON") val reason: String? = null,
    @Json(name = "EQUIVALENT_DAY") val equivalentDay: Double? = null
)

data class ApprovalDto(
    val approvalStepId: String,
    val workflowInstanceId: String,
    val requesterName: String,
    val requestType: String,
    val requestDate: String,
    val amountOrDuration: String,
    val reason: String
)

data class ApprovalDecisionRequest(
    val workflowInstanceId: String,
    val action: String, // "Approve" | "Reject" | "Return"
    val comment: String
)

// 3. Retrofit Router API Endpoints
interface FalakApiService {

    @POST("/api/KeycloakAuth/login")
    suspend fun login(@Body request: LoginRequest): LoginResponse

    @POST("/api/KeycloakAuth/biometric-login")
    suspend fun biometricLogin(@Body request: BiometricLoginRequest): LoginResponse

    @GET("/api/v1/ATTENDANCE_SYSTEM/LeaveBalance/getMyVacationBalances")
    suspend fun getMyVacationBalances(): EmployeeBalanceResponse

    @GET("/api/v1/WORK_FLOW/Request/my-requests")
    suspend fun getMyRequests(): MyRequestsResponse

    @POST("/api/v1/ATTENDANCE_SYSTEM/EmployeeShift/my-shift")
    suspend fun getMyShiftPost(@Body request: MyShiftRequest): MyShiftResponse

    @GET("/api/Workflow/GetPendingApprovals")
    suspend fun getPendingApprovalsNoId(): List<ApprovalDto>

    @POST("/auth/refresh")
    suspend fun refreshTokens(@Header("Authorization") expiredToken: String, @Query("refreshToken") refresh: String): RefreshResponse

    @GET("/api/KeycloakAuth/my-profile")
    suspend fun getProfile(): ProfileResponse

    @POST("/ATTENDANCE_SYSTEM/daily-attendance/punch")
    suspend fun punch(@Body request: PunchRequest): PunchResponse

    @GET("/ATTENDANCE_SYSTEM/getMyShift")
    suspend fun getMyShift(
        @Query("startDate") start: String,
        @Query("endDate") end: String
    ): List<CachedShiftDto>

    @POST("/api/LeaveRequests/SubmitIndividualLeaveRequest")
    suspend fun submitLeave(@Body request: LeaveRequestData): LeaveResponse

    @POST("/SELF_SERVICES_SYSTEM/CreateHALF_DAY_LEAVE_REQUEST")
    suspend fun submitHalfDayLeave(@Body request: Map<String, Any>): CommonResponse

    @POST("/SELF_SERVICES_SYSTEM/CreateCANCEL_LEAVE_REQUEST")
    suspend fun submitCancelLeave(@Body request: Map<String, Any>): CommonResponse

    @POST("/SELF_SERVICES_SYSTEM/CreateTIME_CORRECTION_REQUEST")
    suspend fun submitTimeCorrection(@Body request: Map<String, Any>): CommonResponse

    @POST("/SELF_SERVICES_SYSTEM/CreateWORK_FROM_HOME_REQUEST")
    suspend fun submitWorkFromHome(@Body request: Map<String, Any>): CommonResponse

    @POST("/SELF_SERVICES_SYSTEM/CreateMEDICAL_CASH_CLAIM_REQUEST")
    suspend fun submitMedicalCashClaim(@Body request: Map<String, Any>): CommonResponse

    @POST("/SELF_SERVICES_SYSTEM/CreateCASH_ADVANCE_REQUEST")
    suspend fun submitCashAdvance(@Body request: Map<String, Any>): CommonResponse

    @GET("/PAYROLL_SYSTEM/payroll/payslip-details")
    suspend fun getPayslipDetails(@Query("year") year: Int, @Query("month") month: Int): PayslipResponse

    @POST("/HR_SYSTEM/GetPageASSETS")
    suspend fun getAssets(): AssetsResponse

    @POST("/HR_SYSTEM/CreateEMPLOYEE_DOCUMENT")
    suspend fun uploadDocument(@Body request: Map<String, Any>): CommonResponse

    @POST("/HR_SYSTEM/GetPageSalaryPerformanceReport")
    suspend fun getPerformanceReport(): PerformanceResponse

    @POST("/ATTENDANCE_SYSTEM/GetPageTASKSPAGE")
    suspend fun getTasks(): TasksResponse

    @GET("/api/v1/WORK_FLOW/AdvancedWorkflow/all-notifications")
    suspend fun getAllNotifications(
        @Query("unreadOnly") unreadOnly: Boolean?,
        @Query("type") type: String?
    ): GenericApiResponse

    @PUT("/api/v1/WORK_FLOW/AdvancedWorkflow/mark-notification-read/{notificationId}")
    suspend fun markNotificationAsRead(
        @Path("notificationId") notificationId: String
    ): GenericApiResponse

    @GET("/api/v1/WORK_FLOW/SmartReminder/user")
    suspend fun getSmartReminders(): GenericApiResponse

    @POST("/api/v1/WORK_FLOW/SmartReminder/acknowledge/{notificationId}")
    suspend fun acknowledgeReminder(
        @Path("notificationId") notificationId: String
    ): GenericApiResponse

    @GET("/WORK_FLOW/AdvancedWorkflow/approval-steps/pending/{approverId}")
    suspend fun getPendingApprovals(@Path("approverId") approverId: String): List<ApprovalDto>

    @POST("/WORK_FLOW/AdvancedWorkflow/workflow/approve")
    suspend fun approveWorkflow(@Body request: ApprovalDecisionRequest): CommonResponse

    // --- Vacation Tasks & Balance Endpoints ---
    @POST("/api/v1/ATTENDANCE_SYSTEM/GetAllLEAVE_CLASS")
    suspend fun getAllLeaveType(@Body request: Map<String, Any>): LeaveTypeResponse

    @POST("/api/v1/ATTENDANCE_SYSTEM/LeaveBalance/getEmployeeVacationBalances")
    suspend fun getEmployeeBalances(@Body request: Map<String, String>): EmployeeBalanceResponse

    @POST("/api/v1/ATTENDANCE_SYSTEM/EmployeeShift/getByEmployee")
    suspend fun getEmployeeShift(@Body request: Map<String, String>): EmployeeShiftResponse

    @GET("/api/v1/ATTENDANCE_SYSTEM/GetByIdNUM_RUN")
    suspend fun getShiftDetails(@Query("NUM_RUN_ID") numRunId: String): ShiftDetailsResponse

    @POST("/api/v1/ATTENDANCE_SYSTEM/LeaveBalance/my-leaves-report")
    suspend fun getMyLeavesReport(@Body request: Map<String, Any> = mapOf()): MyLeavesReportResponse

    @GET("/api/v1/NumRun/GetRunShiftDay")
    suspend fun getRunShiftDay(
        @Query("numRunId") numRunId: String,
        @Query("shiftId") shiftId: String,
        @Query("startDate") startDate: String,
        @Query("endDate") endDate: String
    ): RunShiftDayResponse

    @FormUrlEncoded
    @POST("/api/v1/SELF_SERVICES_SYSTEM/SubmitMyLeaveRequest")
    suspend fun submitIndividualLeaveRequest(@FieldMap fields: Map<String, String>): LeaveResponse

    @POST("/api/v1/WORK_FLOW/AdvancedWorkflow/recall-step")
    suspend fun recallWorkflow(@Body request: RecallWorkflowRequest): RecallResponse

    @GET("/api/v1/WORK_FLOW/Request/request/{id}")
    suspend fun getRequestDetails(@Path("id") id: String): WorkflowRequestDetailsResponse

    @GET("/api/v1/WORK_FLOW/Chat/conversations")
    suspend fun getConversations(
        @Query("take") take: Int
    ): ChatConversationsResponse

    @GET("/api/v1/WORK_FLOW/Chat/conversations/{id}/messages")
    suspend fun getConversationMessages(
        @Path("id") conversationId: String,
        @Query("pageNumber") pageNumber: Int,
        @Query("pageSize") pageSize: Int
    ): ChatMessagesResponse

    @GET("/api/v1/WORK_FLOW/AdvancedWorkflow/custom-notifications/{userId}")
    suspend fun getNotifications(
        @Path("userId") userId: String,
        @Query("unreadOnly") unreadOnly: Boolean
    ): NotificationsResponse

    @POST("/api/v1/WORK_FLOW/Chat/conversations/{id}/messages")
    suspend fun sendMessage(
        @Path("id") conversationId: String,
        @Body request: SendMessageRequest
    ): SendMessageResponse
}

data class SendMessageRequest(@Json(name = "content") val content: String)
data class SendMessageResponse(@Json(name = "Status") val status: Int?)

data class ChatConversationsResponse(
    @Json(name = "Status") val status: Int?,
    @Json(name = "Data") val data: ChatConversationsDataDto?
)

data class ChatConversationsDataDto(
    @Json(name = "Items") val items: List<ChatIndividualConversationDto>?,
    @Json(name = "items") val itemsLower: List<ChatIndividualConversationDto>?
)

data class ChatIndividualConversationDto(
    @Json(name = "conversationId") val conversationId: String?,
    @Json(name = "ConversationId") val conversationIdUpper: String?,
    @Json(name = "title") val title: String?,
    @Json(name = "Title") val titleUpper: String?,
    @Json(name = "isGroup") val isGroup: Boolean?,
    @Json(name = "unreadCount") val unreadCount: Int?,
    @Json(name = "lastMessagePreview") val lastMessagePreview: String?,
    @Json(name = "updatedAt") val updatedAt: String?,
    @Json(name = "lastMessageAt") val lastMessageAt: String?,
    @Json(name = "participants") val participants: List<ChatParticipantDto>?,
    @Json(name = "Participants") val participantsUpper: List<ChatParticipantDto>?
)

data class ChatParticipantDto(
    @Json(name = "UserId") val userId: String,
    @Json(name = "DisplayName") val displayName: String?,
    @Json(name = "IsOnline") val isOnline: Boolean?
)

data class ChatMessagesResponse(
    @Json(name = "Status") val status: Int?,
    @Json(name = "Data") val data: ChatMessagesDataDto?
)

data class ChatMessagesDataDto(
    @Json(name = "PageNumber") val pageNumber: Int?,
    @Json(name = "PageSize") val pageSize: Int?,
    @Json(name = "TotalCount") val totalCount: Int?,
    @Json(name = "Items") val items: List<ChatMessageDto>?
)

data class ChatMessageDto(
    @Json(name = "Id") val id: String,
    @Json(name = "ConversationId") val conversationId: String,
    @Json(name = "SenderUserId") val senderUserId: String,
    @Json(name = "SenderName") val senderName: String?,
    @Json(name = "Content") val content: String?,
    @Json(name = "MessageType") val messageType: String?,
    @Json(name = "SentAt") val sentAt: String?,
    @Json(name = "SentAtFormatted") val sentAtFormatted: String?,
    @Json(name = "SentTime") val sentTime: String?,
    @Json(name = "ReceiptStatusForCurrentUser") val receiptStatusForCurrentUser: String?
)

data class NotificationsResponse(
    @Json(name = "Status") val status: Int?,
    @Json(name = "Data") val data: NotificationsDataDto?
)

data class NotificationsDataDto(
    @Json(name = "Count") val count: Int?,
    @Json(name = "Data") val data: List<NotificationDto>?
)

data class NotificationDto(
    @Json(name = "id") val id: String?,
    @Json(name = "Id") val idUpper: String?,
    @Json(name = "category") val category: String?,
    @Json(name = "Category") val categoryUpper: String?,
    @Json(name = "title") val title: String?,
    @Json(name = "Title") val titleUpper: String?,
    @Json(name = "body") val body: String?,
    @Json(name = "Body") val bodyUpper: String?,
    @Json(name = "message") val message: String?,
    @Json(name = "Message") val messageUpper: String?,
    @Json(name = "content") val content: String?,
    @Json(name = "Content") val contentUpper: String?,
    @Json(name = "sentAt") val sentAt: String?,
    @Json(name = "SentAt") val sentAtUpper: String?,
    @Json(name = "isRead") val isRead: Boolean?,
    @Json(name = "IsRead") val isReadUpper: Boolean?,
    @Json(name = "canApprove") val canApprove: Boolean?,
    @Json(name = "CanApprove") val canApproveUpper: Boolean?,
    @Json(name = "entityType") val entityType: String?,
    @Json(name = "EntityType") val entityTypeUpper: String?,
    @Json(name = "workflowInstanceId") val workflowInstanceId: String?,
    @Json(name = "WorkflowInstanceId") val workflowInstanceIdUpper: String?,
    @Json(name = "requesterName") val requesterName: String?,
    @Json(name = "RequesterName") val requesterNameUpper: String?
)

data class CachedShiftDto(
    val shiftId: String,
    val shiftNameAr: String,
    val shiftNameEn: String,
    val startTime: String,
    val endTime: String,
    val gracePeriodMinutes: Int,
    val allowedGeoLat: Double,
    val allowedGeoLng: Double,
    val allowedRadiusMeters: Double
)

// 4. Token Rotation and Secure API Integration Client Helper
class NetworkClient(
    private val context: Context,
    private val configManager: BackendConfigManager,
    private val database: AppDatabase
) {
    private val moshi = Moshi.Builder()
        .add(KotlinJsonAdapterFactory())
        .build()

    private val authInterceptor = Interceptor { chain ->
        val originalRequest = chain.request()
        
        // Read the cached session token synchronously without blocking coroutine contexts
        val session = try {
            database.userSessionDao().getSessionSyncNonSuspend()
        } catch (e: Exception) {
            android.util.Log.e("NetworkClient", "Failed to retrieve session synchronously", e)
            null
        }

        var requestBuilder = originalRequest.newBuilder()
            .header("Accept-Language", "ar") // ALWAYS add this

        if (session != null) {
            val token = session.accessToken
            requestBuilder = requestBuilder.header("Authorization", "Bearer $token")
        }

        val request = requestBuilder.build()
        val response = chain.proceed(request)

        if (response.code == 401 && session != null) {
            // Force logout immediately
            try {
                database.userSessionDao().clearSessionSyncNonSuspend()
            } catch (e: Exception) {
                android.util.Log.e("NetworkClient", "Failed to clear session synchronously", e)
            }
        }
        response
    }

    private fun triggerSilentRefresh(expiredToken: String, refreshToken: String): RefreshResponse? {
        val logging = HttpLoggingInterceptor().apply { level = HttpLoggingInterceptor.Level.BODY }
        val rawClient = OkHttpClient.Builder()
            .addInterceptor(logging)
            .connectTimeout(5, TimeUnit.SECONDS)
            .build()

        val retrofit = Retrofit.Builder()
            .baseUrl(configManager.getApiDomain())
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .client(rawClient)
            .build()

        val service = retrofit.create(FalakApiService::class.java)
        return try {
            kotlinx.coroutines.runBlocking {
                service.refreshTokens(expiredToken, refreshToken)
            }
        } catch (e: Exception) {
            null
        }
    }

    private var _cachedService: FalakApiService? = null
    private var _cachedDomain: String? = null

    val retrofitService: FalakApiService
        get() {
            val currentDomain = configManager.getApiDomain()
            if (_cachedService == null || _cachedDomain != currentDomain) {
                _cachedDomain = currentDomain
                val logging = HttpLoggingInterceptor().apply {
                    level = HttpLoggingInterceptor.Level.BODY
                }

                val okHttpClient = OkHttpClient.Builder()
                    .addInterceptor(authInterceptor)
                    .addInterceptor(logging)
                    .connectTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
                    .readTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
                    .build()

                _cachedService = Retrofit.Builder()
                    .baseUrl(currentDomain)
                    .addConverterFactory(MoshiConverterFactory.create(moshi))
                    .client(okHttpClient)
                    .build()
                    .create(FalakApiService::class.java)
            }
            return _cachedService!!
        }
}
