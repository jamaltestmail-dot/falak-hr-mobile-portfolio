package com.example.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.LayoutDirection
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class AppLanguage {
    ARABIC,
    ENGLISH
}

object LocaleManager {
    var currentLanguage by mutableStateOf(AppLanguage.ARABIC) // Arabic is the default language across the entire app

    val strings: AppStrings
        get() = when (currentLanguage) {
            AppLanguage.ARABIC -> ArabicStrings
            AppLanguage.ENGLISH -> EnglishStrings
        }

    val layoutDirection: LayoutDirection
        get() = when (currentLanguage) {
            AppLanguage.ARABIC -> LayoutDirection.Rtl
            AppLanguage.ENGLISH -> LayoutDirection.Ltr
        }

    // Locale helper for dates and numbers matching target requirements
    val activeLocale: Locale
        get() = when (currentLanguage) {
            AppLanguage.ARABIC -> Locale("ar", "SA") // Default regional Saudi Arabia / Yemen/ GCC standards
            AppLanguage.ENGLISH -> Locale.US
        }

    // Properly formats money / salary according to GCC standards (Arabic/English numerals)
    fun formatMoney(amount: Double): String {
        val numberFormat = NumberFormat.getNumberInstance(activeLocale)
        numberFormat.minimumFractionDigits = 2
        numberFormat.maximumFractionDigits = 2
        val formattedNumber = numberFormat.format(amount)
        return when (currentLanguage) {
            AppLanguage.ARABIC -> "$formattedNumber ريال"
            AppLanguage.ENGLISH -> "$formattedNumber SAR"
        }
    }

    // Localizes dates using Arabic months and regional standards
    fun formatDateString(dateStr: String): String {
        return try {
            val parseFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)
            val date = parseFormat.parse(dateStr) ?: Date()
            val outputFormat = SimpleDateFormat("dd MMMM yyyy", activeLocale)
            outputFormat.format(date)
        } catch (e: Exception) {
            // Fallback to localized standard if format fails
            dateStr
        }
    }

    // Localizes message or operation timestamp logs
    fun formatTime(timestamp: Long): String {
        val timeFormat = SimpleDateFormat("hh:mm a", activeLocale)
        return timeFormat.format(Date(timestamp))
    }

    // Localizes decimal percentage scales or stats counters
    fun formatDecimal(value: Double): String {
        val numberFormat = NumberFormat.getNumberInstance(activeLocale)
        numberFormat.maximumFractionDigits = 1
        return numberFormat.format(value)
    }
}

interface AppStrings {
    val appConfigTitle: String
    val configHeader: String
    val configDesc: String
    val domainInputLabel: String
    val envInputLabel: String
    val configSuccessToast: String
    val configUrlError: String
    val configSaveButton: String

    val loginTitle: String
    val systemSub: String
    val credentialsHeader: String
    val usernameLabel: String
    val passwordLabel: String
    val loginErrorRequired: String
    val loginErrorAuth: String
    val loginButtonText: String
    val demoTitle: String
    val demoStaff: String
    val demoManager: String

    val otpTitle: String
    val otpWelcome: String
    val otpDescription: String
    val otpInputLabel: String
    val otpBypassLabel: String
    val otpInvalidError: String
    val otpSuccessToast: String
    val otpSubmitButton: String

    val appNavigationTitle: String
    val syncToastText: String
    val tabHome: String
    val tabPunch: String
    val tabServices: String
    val tabChat: String
    val tabApprovals: String
    val tabWallet: String

    val dashboardSessionTitle: String
    val dashboardConnectionState: String
    val dashboardAvatarNote: String
    val dashboardUserIdLabel: String
    val dashboardBranchLabel: String
    val leaveBalanceHeader: String
    val leaveCasualLabel: String
    val leaveProgressText: String
    val shiftMorningRiyadh: String
    val shiftHoursLabel: String

    val punchHeaderTitle: String
    val punchDescription: String
    val punchSimulateToggle: String
    val punchSimulateSub: String
    val punchLatLabel: String
    val punchLngLabel: String
    val punchInButton: String
    val punchOutButton: String

    val servicesHeaderTitle: String
    val servicesDescription: String
    val serviceLeave: String
    val serviceHalfday: String
    val serviceCancelLeave: String
    val serviceCorrection: String
    val serviceWfh: String
    val serviceMedical: String
    val serviceLoan: String

    val selfServiceHeaderTitle: String
    val selfServiceDescription: String
    val serviceRegularLeave: String
    val serviceHalfDayLeave: String

    val formLeaveTitle: String
    val formHalfdayTitle: String
    val formCancelLeaveTitle: String
    val formCorrectionTitle: String
    val formWfhTitle: String
    val formMedicalTitle: String
    val formLoanTitle: String

    val formRegularLeaveTitle: String
    val formHalfDayLeaveTitle: String

    val fieldStartDate: String
    val fieldEndDate: String
    val fieldDelegateToggle: String
    val fieldReasonLabel: String
    val fieldSubmitButton: String
    val fieldAbsenceDate: String
    val fieldTimeFrom: String
    val fieldTimeTo: String
    val fieldSendButton: String
    val fieldLeaveTargetId: String
    val fieldRevokeSubmit: String
    val fieldCorrectionDate: String
    val fieldProposedTime: String
    val fieldCorrectionSubmit: String
    val fieldWfhSubmit: String
    val fieldMedicalAmount: String
    val fieldMedicalProvider: String
    val fieldInvoiceNo: String
    val fieldMedicalSubmit: String
    val fieldLoanAmount: String
    val fieldLoanMonths: String
    val fieldLoanSubmit: String

    val leaveFormStart: String
    val leaveFormEnd: String
    val leaveFormDelegate: String
    val leaveFormReason: String
    val formSubmitButton: String
    val halfDayFormDate: String
    val halfDayFormFrom: String
    val halfDayFormTo: String
    val halfDayFormReason: String
    val halfDaySuccessToast: String
    val formSendButton: String
    val cancelLeaveFormSelect: String
    val cancelLeaveFormReason: String
    val cancelLeaveSuccessToast: String
    val cancelLeaveFormSubmit: String
    val correctionFormDate: String
    val correctionFormProposed: String
    val correctionFormReason: String
    val correctionSuccessToast: String
    val correctionFormSubmit: String
    val wfhFormStart: String
    val wfhFormEnd: String
    val wfhFormReason: String
    val wfhSuccessToast: String
    val medicalFormAmount: String
    val medicalFormHospital: String
    val medicalFormInvoice: String
    val medicalSuccessToast: String
    val medicalFormSubmit: String
    val loanFormAmount: String
    val loanFormDuration: String
    val loanFormReason: String
    val loanSuccessToast: String
    val loanFormSubmit: String

    val successHalfdayToast: String
    val successCancelToast: String
    val successCorrectionToast: String
    val successWfhToast: String
    val successMedicalToast: String
    val successLoanToast: String

    val chatHeaderTitle: String
    val chatDescription: String
    val chatTypingIndicator: String
    val chatOnlineStatus: String
    val chatOfflineStatus: String
    val chatInputPlaceholder: String

    val chatHeaderDesc: String
    val chatTypingText: String
    val chatOnlineText: String
    val chatOfflineText: String

    val approvalsHeaderTitle: String
    val approvalsDescription: String
    val approvalsTabNotifications: String
    val approvalsTabPaths: String
    val approvalsEmptyNotifications: String
    val approvalsEmptyPaths: String
    val approvalsDetailTitle: String
    val approvalsButtonQuickApprove: String
    val approvalsButtonRejectReason: String
    val approvalsButtonApproveImmediate: String
    val approvalsButtonRejectRevision: String

    val approvalsHeaderDesc: String
    val approvalsTabNotif: String
    val approvalsTabPending: String
    val approvalsEmptyNotif: String
    val approvalsDetailsTitle: String
    val approvalsAcceptToast: String
    val approvalsRejectToast: String
    val approvalsApproveButton: String
    val approvalsRejectButton: String
    val approvalsEmptyPending: String
    val approvalsStaffApprovedToast: String
    val approvalsStaffRejectedToast: String
    val approvalApproveAction: String
    val approvalRejectAction: String

    val paySlipHeader: String
    val payBasicLabel: String
    val payAllowancesLabel: String
    val payDeductionsLabel: String
    val payNetLabel: String

    val walletPayrollHeader: String
    val walletBasicSalary: String
    val walletAllowance: String
    val walletDeductions: String
    val walletNetSalary: String

    val custodySectionHeader: String
    val custodyEmptyText: String
    val custodySerialLabel: String
    val custodyStatusReceived: String

    val walletCustodyHeader: String
    val walletCustodyEmpty: String
    val walletSerialNumber: String
    val walletHandoverStatus: String

    val docUploadHeader: String
    val docUploadActionLabel: String
    val docUploadButton: String
    val docUploadSuccessToast: String

    val walletDocsHeader: String
    val walletUploadLabel: String
    val walletUploadBtn: String
    val walletUploadSuccessToast: String

    val emptyScreenMessage: String

    val tabEmployees: String
    val employeesHeaderTitle: String
    val employeesHeaderDesc: String
    val searchEmployeePlaceholder: String
    val employeeStatusActive: String
    val employeeStatusOnLeave: String
    val employeeStatusOffline: String
    val employeeSalaryDetailsTitle: String
    val employeeCategoryTeam: String
    val employeeSalaryBasic: String
    val employeeSalaryHousing: String
    val employeeSalaryTransport: String
    val employeeSalaryDeductions: String
    val employeeLoansHeader: String
    val employeeLoansRemaining: String
    val employeeDocumentStatus: String
}

object ArabicStrings : AppStrings {
    override val appConfigTitle = "إعداد خادم فلك | System Config"
    override val configHeader = "Falak ERP Gateway Configuration"
    override val configDesc = "قم بضبط وإدخال عنوان البوابة ونوع البيئة التشغيلية ديناميكياً للاتصال بقاعدة بيانات ERP بالميدان."
    override val domainInputLabel = "عنوان الباك أند (Domain URL)"
    override val envInputLabel = "بيئة التشغيل (Environment)"
    override val configSuccessToast = "تم تحديث إعدادات النطاق الميداني بنجاح!"
    override val configUrlError = "برجاء إدخال رابط بروتوكولي صحيح يبدأ بـ http:// أو https://"
    override val configSaveButton = "ربط بوابي واعتماد"

    override val loginTitle = "بوابة فلك لخدمات الموظفين"
    override val systemSub = "Falak ERP Enterprise Security"
    override val credentialsHeader = "بيانات الدخول الآمن"
    override val usernameLabel = "اسم المستخدم أو الرقم الوظيفي"
    override val passwordLabel = "كلمة المرور"
    override val loginErrorRequired = "اسم المستخدم وكلمة المرور مطلوبة للتحقق."
    override val loginErrorAuth = "خطأ في الاتصال بالخادم الرئيسي لقنوات فلك."
    override val loginButtonText = "تسجيل دخول مصرح"
    override val demoTitle = "اختصارات محاكاة التقييم السريع:"
    override val demoStaff = "موظف عادي"
    override val demoManager = "مدير معتمد"

    override val otpTitle = "المصادقة التحققية الثنائية"
    override val otpWelcome = "مرحباً بك في فلك"
    override val otpDescription = "تم إرسال رمز الأمان للتحقق المزدوج لمرة واحدة للهاتف المسجل برقمك."
    override val otpInputLabel = "أدخل رمز التحقق (OTP)"
    override val otpBypassLabel = "رمز التقييم السريع: 170223"
    override val otpInvalidError = "رمز التحقق المدخل غير صحيح."
    override val otpSuccessToast = "تم التحقق الأمني بنجاح!"
    override val otpSubmitButton = "تأكيد ومتابعة"

    override val appNavigationTitle = "Falak ERP Companion"
    override val syncToastText = "تمت محاولة المزامنة لعدد %d عناصر معلقة."
    override val tabHome = "الرئيسية"
    override val tabPunch = "البصمة"
    override val tabServices = "الخدمات"
    override val tabChat = "الدردشة"
    override val tabApprovals = "الاعتمادات"
    override val tabWallet = "محفظتي"

    override val dashboardSessionTitle = "وقت الجلسة الفعلي النشص"
    override val dashboardConnectionState = "متصل آمن بكى كلوك"
    override val dashboardAvatarNote = "جمال العتيبي"
    override val dashboardUserIdLabel = "الرقم الوظيفي (ID)"
    override val dashboardBranchLabel = "الفرع المعتمد (Branch)"
    override val leaveBalanceHeader = "أرصدة الإجازات السنوية"
    override val leaveCasualLabel = "إجازة اعتيادية"
    override val leaveProgressText = "19.4 / 30 يوم"
    override val shiftMorningRiyadh = "الوردية الصباحية - الرياض"
    override val shiftHoursLabel = "ساعات الدوام اليومي: 08:00 ص - 17:00 م"

    override val punchHeaderTitle = "البصمة الجيوفيزيائية الذكية"
    override val punchDescription = "يتحقق النظام من مطابقة الإحداثيات الجغرافية المعتمدة للوردية قبل إطلاق البصمة الحيوية لتسجيل الحضور."
    override val punchSimulateToggle = "محاكاة الحضور بفرع العليا المعتمد"
    override val punchSimulateSub = "تخطي فوات الـ GPS بالـ Emulator"
    override val punchLatLabel = "خط العرض Lat"
    override val punchLngLabel = "خط الطول Lng"
    override val punchInButton = "بصمة حضور"
    override val punchOutButton = "بصمة انصراف"

    override val servicesHeaderTitle = "بوابة الخدمات الذاتية الميدانية"
    override val servicesDescription = "اختر الخدمة أو الاستحقاق لتقديم المعاملة وتوجيهها ومزامنتها تلقائياً مع خوارزميات الموافقات الذكية."
    override val serviceLeave = "إجازة اعتيادية"
    override val serviceHalfday = "إجازة نصف يوم"
    override val serviceCancelLeave = "إلغاء طلب إجازة"
    override val serviceCorrection = "تصحيح بصمة"
    override val serviceWfh = "العمل عن بعد"
    override val serviceMedical = "تعويض مالي طبي"
    override val serviceLoan = "سلفة مالية وقرض"

    override val selfServiceHeaderTitle = "بوابة الخدمات الذاتية الميدانية"
    override val selfServiceDescription = "اختر الخدمة أو الاستحقاق لتقديم المعاملة وتوجيهها ومزامنتها تلقائياً مع خوارزميات الموافقات الذكية."
    override val serviceRegularLeave = "إجازة اعتيادية"
    override val serviceHalfDayLeave = "إجازة نصف يوم"

    override val formLeaveTitle = "طلب إجازة اعتيادية"
    override val formHalfdayTitle = "إجازة نصف يوم"
    override val formCancelLeaveTitle = "طلب إلغاء إجازة"
    override val formCorrectionTitle = "طلب تصحيح حضور"
    override val formWfhTitle = "العمل خارج المقر"
    override val formMedicalTitle = "طلب مطالبة طبية"
    override val formLoanTitle = "سلف وقروض طارئة"

    override val formRegularLeaveTitle = "طلب إجازة اعتيادية"
    override val formHalfDayLeaveTitle = "إجازة نصف يوم"

    override val fieldStartDate = "تاريخ بدء الإجازة"
    override val fieldEndDate = "تاريخ نهاية الإجازة"
    override val fieldDelegateToggle = "تفويض البديل بمهامي التلقائية"
    override val fieldReasonLabel = "سبب ومبرر الإجراء"
    override val fieldSubmitButton = "تقديم لمعالجة الموافقات"
    override val fieldAbsenceDate = "تاريخ الغياب"
    override val fieldTimeFrom = "من الساعة"
    override val fieldTimeTo = "إلى الساعة"
    override val fieldSendButton = "إرسال الطلب"
    override val fieldLeaveTargetId = "طلب الإجازة المطلوب إلغاؤه"
    override val fieldRevokeSubmit = "إرسال طلب إلغاء معتمد"
    override val fieldCorrectionDate = "تاريخ يوم التعديل"
    override val fieldProposedTime = "توقيت البصمة المقترح حضور/انصراف"
    override val fieldCorrectionSubmit = "اعتماد تعديل البصمة"
    override val fieldWfhSubmit = "رفع الطلب"
    override val fieldMedicalAmount = "قيمة الفاتورة الطبية (ريال)"
    override val fieldMedicalProvider = "الجهة الطبية / المستشفى"
    override val fieldInvoiceNo = "رقم الفاتورة الأصلية"
    override val fieldMedicalSubmit = "إرسال مطالبة مالية طبية"
    override val fieldLoanAmount = "المبلغ المطلوب للاقتراض (ريال)"
    override val fieldLoanMonths = "تفاصيل وتسهيلات السداد بالشهور (أشهر)"
    override val fieldLoanSubmit = "طلب قرض عاجل سلفة"

    override val leaveFormStart = "تاريخ بدء الإجازة"
    override val leaveFormEnd = "تاريخ نهاية الإجازة"
    override val leaveFormDelegate = "تفويض البديل بمهامي التلقائية"
    override val leaveFormReason = "سبب ومبرر الإجراء"
    override val formSubmitButton = "تقديم لمعالجة الموافقات"
    override val halfDayFormDate = "تاريخ الغياب"
    override val halfDayFormFrom = "من الساعة"
    override val halfDayFormTo = "إلى الساعة"
    override val halfDayFormReason = "سبب ومبرر الإجراء"
    override val halfDaySuccessToast = "تم رفع طلب إجازة نصف يوم بنجاح للمدير."
    override val formSendButton = "إرسال الطلب"
    override val cancelLeaveFormSelect = "طلب الإجازة المطلوب إلغاؤه"
    override val cancelLeaveFormReason = "سبب ومبرر الإجراء"
    override val cancelLeaveSuccessToast = "تم التقدم بطلب إلغاء الإجازة والعهدة التابعة لها."
    override val cancelLeaveFormSubmit = "إرسال طلب إلغاء معتمد"
    override val correctionFormDate = "تاريخ يوم التعديل"
    override val correctionFormProposed = "توقيت البصمة المقترح حضور/انصراف"
    override val correctionFormReason = "سبب ومبرر الإجراء"
    override val correctionSuccessToast = "تم رفع طلب تعديل الحركة. وسيتم ربطه بتقرير البصمة."
    override val correctionFormSubmit = "اعتماد تعديل البصمة"
    override val wfhFormStart = "تاريخ بدء العمل عن بعد"
    override val wfhFormEnd = "تاريخ نهاية العمل عن بعد"
    override val wfhFormReason = "سبب ومبرر الإجراء"
    override val wfhSuccessToast = "تم إرسال طلب تسيير العمل عن بعد لمسئول الموارد البشرية."
    override val medicalFormAmount = "قيمة الفاتورة الطبية (ريال)"
    override val medicalFormHospital = "الجهة الطبية / المستشفى"
    override val medicalFormInvoice = "رقم الفاتورة الأصلية"
    override val medicalSuccessToast = "تم استلام الفاتورة الطبية للمراجعة المالية والتعويض المباشر."
    override val medicalFormSubmit = "إرسال مطالبة مالية طبية"
    override val loanFormAmount = "المبلغ المطلوب للاقتراض (ريال)"
    override val loanFormDuration = "تفاصيل وتسهيلات السداد بالشهور (أشهر)"
    override val loanFormReason = "سبب ومبرر الإجراء"
    override val loanSuccessToast = "تم إرسال طلب السلفة المعتمد المالي."
    override val loanFormSubmit = "طلب قرض عاجل سلفة"

    override val successHalfdayToast = "تم رفع طلب إجازة نصف يوم بنجاح للمدير."
    override val successCancelToast = "تم التقدم بطلب إلغاء الإجازة والعهدة التابعة لها."
    override val successCorrectionToast = "تم رفع طلب تعديل الحركة. وسيتم ربطه بتقرير البصمة."
    override val successWfhToast = "تم إرسال طلب تسيير العمل عن بعد لمسئول الموارد البشرية."
    override val successMedicalToast = "تم استلام الفاتورة الطبية للمراجعة المالية والتعويض المباشر."
    override val successLoanToast = "تم إرسال طلب السلفة المعتمد المالي."

    override val chatHeaderTitle = "شبكة تواصل فلك الداخلية"
    override val chatDescription = "محادثات تفاعلية فورية ومباشرة مدعومة ببروتوكولات SignalR لتنظيم المهام وتنسيق حركات العمل."
    override val chatTypingIndicator = "يكتب الآن..."
    override val chatOnlineStatus = "متصل الآن (Online)"
    override val chatOfflineStatus = "غير متصل (Offline)"
    override val chatInputPlaceholder = "اكتب رسالتك الميدانية..."

    override val chatHeaderDesc = "محادثات تفاعلية فورية ومباشرة مدعومة ببروتوكولات SignalR لتنظيم المهام وتنسيق حركات العمل."
    override val chatTypingText = "يكتب الآن..."
    override val chatOnlineText = "متصل الآن (Online)"
    override val chatOfflineText = "غير متصل (Offline)"

    override val approvalsHeaderTitle = "مركز الموافقات والمهام الموحد"
    override val approvalsDescription = "لوحة للمدراء والموظفين لمراجعة مسارات الاعتمادات، تحديثات الإشعارات، والبت الميداني المباشر بالرفض أو القبول."
    override val approvalsTabNotifications = "الإشعارات والتنبيهات"
    override val approvalsTabPaths = "مسارات الاعتمادات المعلقة"
    override val approvalsEmptyNotifications = "لا يوجد إشعارات نشطة حالياً."
    override val approvalsEmptyPaths = "لا يوجد طلبات انتظار موافقة للموظفين بالفرع حالياً."
    override val approvalsDetailTitle = "تفصيل المعاملة المعتمدة:"
    override val approvalsButtonQuickApprove = "اعتماد فوري ✅"
    override val approvalsButtonRejectReason = "رفض مع المبرر ❌"
    override val approvalsButtonApproveImmediate = "موافقة فورا"
    override val approvalsButtonRejectRevision = "رفض وتعديل"

    override val approvalsHeaderDesc = "لوحة للمدراء والموظفين لمراجعة مسارات الاعتمادات، تحديثات الإشعارات، والبت الميداني المباشر بالرفض أو القبول."
    override val approvalsTabNotif = "الإشعارات والتنبيهات"
    override val approvalsTabPending = "مسارات الاعتمادات المعلقة"
    override val approvalsEmptyNotif = "لا يوجد إشعارات نشطة حالياً."
    override val approvalsDetailsTitle = "تفصيل المعاملة المعتمدة:"
    override val approvalsAcceptToast = "تم قبول المعاملة مسار فوري!"
    override val approvalsRejectToast = "تم رفض المعاملة وإحالتها للموارد البشرية للتدقيق."
    override val approvalsApproveButton = "اعتماد فوري ✅"
    override val approvalsRejectButton = "رفض مع المبرر ❌"
    override val approvalsEmptyPending = "لا يوجد طلبات انتظار موافقة للموظفين بالفرع حالياً."
    override val approvalsStaffApprovedToast = "تم اعتماد طلب الموظف %s!"
    override val approvalsStaffRejectedToast = "تم إرجاع وتدقيق الطلب لدى %s."
    override val approvalApproveAction = "موافقة فورا"
    override val approvalRejectAction = "رفض وتعديل"

    override val paySlipHeader = "مسير الراتب المعتمد"
    override val payBasicLabel = "الراتب الأساسي (Basic)"
    override val payAllowancesLabel = "بدل السكن والمواصلات"
    override val payDeductionsLabel = "الاستقطاعات والتأمينات (Social)"
    override val payNetLabel = "صافي الأجر المحول (Net)"

    override val walletPayrollHeader = "مسير الراتب المعتمد لشهر مايو 2026"
    override val walletBasicSalary = "الراتب الأساسي (Basic)"
    override val walletAllowance = "بدل السكن والمواصلات"
    override val walletDeductions = "الاستقطاعات والتأمينات (Social)"
    override val walletNetSalary = "صافي الأجر المحول (Net)"

    override val custodySectionHeader = "محفظة العهد المستلمة (Custody)"
    override val custodyEmptyText = "لا يوجد عهد مسجلة باسم الموظف."
    override val custodySerialLabel = "رقم تسلسلي"
    override val custodyStatusReceived = "مسلم وموقع"

    override val walletCustodyHeader = "محفظة العهد المستلمة (Custody)"
    override val walletCustodyEmpty = "لا يوجد عهد مسجلة باسم الموظف."
    override val walletSerialNumber = "رقم تسلسلي: %s"
    override val walletHandoverStatus = "مسلم وموقع"

    override val docUploadHeader = "مركز رفع الوثائق وتنبيهات انتهاء الصلاحية"
    override val docUploadActionLabel = "رفع مستند الهوية / الإقامة للتحقق الدوري:"
    override val docUploadButton = "أرفق الهوية الوطنية / الإقامة (PDF/Camera)"
    override val docUploadSuccessToast = "تم رفع وتحليل الهوية بنجاح وجدولة تاريخ انتهاء الصلاحية!"

    override val walletDocsHeader = "مركز رفع الوثائق وتنبيهات انتهاء الصلاحية"
    override val walletUploadLabel = "رفع مستند الهوية / الإقامة للتحقق الدوري:"
    override val walletUploadBtn = "أرفق الهوية الوطنية / الإقامة (PDF/Camera)"
    override val walletUploadSuccessToast = "تم رفع وتحليل الهوية بنجاح وجدولة تاريخ انتهاء الصلاحية!"

    override val emptyScreenMessage = "لا يوجد عناصر نشطة حالياً."

    override val tabEmployees = "الموظفين"
    override val employeesHeaderTitle = "دليل إدارة ملفات الموظفين"
    override val employeesHeaderDesc = "بوابة للمدير لمراجعة السير الحركي والمالي والحضور لأعضاء الفريق."
    override val searchEmployeePlaceholder = "البحث باسم الموظف أو الرقم الوظيفي..."
    override val employeeStatusActive = "نشط حالياً"
    override val employeeStatusOnLeave = "في إجازة رسمية"
    override val employeeStatusOffline = "خارج المكتب"
    override val employeeSalaryDetailsTitle = "التفاصيل المالية وتوزيع الراتب"
    override val employeeCategoryTeam = "أعضاء فريقك المباشر"
    override val employeeSalaryBasic = "الراتب الأساسي"
    override val employeeSalaryHousing = "بدل السكن"
    override val employeeSalaryTransport = "بدل الانتقال"
    override val employeeSalaryDeductions = "الاستقطاعات والتأمينات"
    override val employeeLoansHeader = "سجل وجدول السلف والقروض"
    override val employeeLoansRemaining = "المتبقي للسداد: %s"
    override val employeeDocumentStatus = "حالة الوثيقة: %s"
}

object EnglishStrings : AppStrings {
    override val appConfigTitle = "Configure Falak Server | System Config"
    override val configHeader = "Falak ERP Gateway Configuration"
    override val configDesc = "Configure and enter the API gateway URL and client environment dynamically."
    override val domainInputLabel = "Backend URL (Domain URL)"
    override val envInputLabel = "Deployment Environment (Environment)"
    override val configSuccessToast = "Dynamic server domain configuration updated successfully!"
    override val configUrlError = "Please input a valid URI starting with http:// or https://"
    override val configSaveButton = "Link & Save Configuration"

    override val loginTitle = "Falak Employee Services Portal"
    override val systemSub = "Falak ERP Enterprise Security"
    override val credentialsHeader = "Secure Login Credentials"
    override val usernameLabel = "Username or Employee ID"
    override val passwordLabel = "Password"
    override val loginErrorRequired = "Username and password are required."
    override val loginErrorAuth = "Falak main authentication channel communication error."
    override val loginButtonText = "Secure Authorized Login"
    override val demoTitle = "Evaluation Shortcut Profiles:"
    override val demoStaff = "Staff Member"
    override val demoManager = "Authorized Manager"

    override val otpTitle = "Multi-Factor Authentication"
    override val otpWelcome = "Welcome to Falak ERP"
    override val otpDescription = "A secure verification code has been dispatched to your registered phone."
    override val otpInputLabel = "Enter Verification Code (OTP)"
    override val otpBypassLabel = "Bypass OTP: 170223"
    override val otpInvalidError = "The security code you entered is invalid."
    override val otpSuccessToast = "Security verification complete!"
    override val otpSubmitButton = "Verify & Proceed"

    override val appNavigationTitle = "Falak ERP Companion"
    override val syncToastText = "Attempted synchronization for %d pending offline records."
    override val tabHome = "Home"
    override val tabPunch = "Punch"
    override val tabServices = "Services"
    override val tabChat = "Chat"
    override val tabApprovals = "Approvals"
    override val tabWallet = "My Wallet"

    override val dashboardSessionTitle = "Current Active Session time"
    override val dashboardConnectionState = "Keycloak Secured Connection"
    override val dashboardAvatarNote = "Jamal Al-Otaibi"
    override val dashboardUserIdLabel = "Employee ID"
    override val dashboardBranchLabel = "Authorized Branch"
    override val leaveBalanceHeader = "Annual Vacation Balances"
    override val leaveCasualLabel = "Casual Vacation Balance"
    override val leaveProgressText = "19.4 / 30 Days"
    override val shiftMorningRiyadh = "Morning Shift - Riyadh Head Office"
    override val shiftHoursLabel = "Duty Hours: 08:00 AM - 05:00 PM"

    override val punchHeaderTitle = "Smart Geofenced Punching"
    override val punchDescription = "The system automatically matches GPS coordinates with authorized parameters before activating the entry/exit punch transaction."
    override val punchSimulateToggle = "Simulate Presence at العليا HQ"
    override val punchSimulateSub = "Override Emulator GPS limitations"
    override val punchLatLabel = "Latitude"
    override val punchLngLabel = "Longitude"
    override val punchInButton = "Punch IN"
    override val punchOutButton = "Punch OUT"

    override val servicesHeaderTitle = "Self-Services Field Portal"
    override val servicesDescription = "Choose a service category or dynamic claim to commit a workflow transaction."
    override val serviceLeave = "Annual Leave"
    override val serviceHalfday = "Half-Day Absence"
    override val serviceCancelLeave = "Revoke Casual Leave"
    override val serviceCorrection = "Punch Correction"
    override val serviceWfh = "Work From Home"
    override val serviceMedical = "Medical Expense Claim"
    override val serviceLoan = "Salary Loan / Advance"

    override val selfServiceHeaderTitle = "Self-Services Field Portal"
    override val selfServiceDescription = "Choose a service category or dynamic claim to commit a workflow transaction."
    override val serviceRegularLeave = "Annual Leave"
    override val serviceHalfDayLeave = "Half-Day Absence"

    override val formLeaveTitle = "Request Casual Leave"
    override val formHalfdayTitle = "Request Half-Day Absence"
    override val formCancelLeaveTitle = "Request Leave Revocation"
    override val formCorrectionTitle = "Request Punch Modification"
    override val formWfhTitle = "Request Telecommuting (WFH)"
    override val formMedicalTitle = "Request Medical Compensation"
    override val formLoanTitle = "Request Salary Loan"

    override val formRegularLeaveTitle = "Request Casual Leave"
    override val formHalfDayLeaveTitle = "Request Half-Day Absence"

    override val fieldStartDate = "Vacation Start Date"
    override val fieldEndDate = "Vacation End Date"
    override val fieldDelegateToggle = "Delegate active tasks to proxy assignee"
    override val fieldReasonLabel = "Justification Comments"
    override val fieldSubmitButton = "Commit Request to Queue"
    override val fieldAbsenceDate = "Absence Date"
    override val fieldTimeFrom = "Start hour"
    override val fieldTimeTo = "End hour"
    override val fieldSendButton = "Transmit Request"
    override val fieldLeaveTargetId = "Target leave record ID"
    override val fieldRevokeSubmit = "Commit Revocation"
    override val fieldCorrectionDate = "Target adjustment date"
    override val fieldProposedTime = "Proposed hours (In/Out)"
    override val fieldCorrectionSubmit = "Record adjustment"
    override val fieldWfhSubmit = "Apply for WFH"
    override val fieldMedicalAmount = "Receipt Value (Rial)"
    override val fieldMedicalProvider = "Medical Hospital Provider"
    override val fieldInvoiceNo = "Official Receipt No."
    override val fieldMedicalSubmit = "Process Medical Reimbursement"
    override val fieldLoanAmount = "Desired Capital (Rial)"
    override val fieldLoanMonths = "Installment period (Months)"
    override val fieldLoanSubmit = "Apply for Salary Advance"

    override val leaveFormStart = "Vacation Start Date"
    override val leaveFormEnd = "Vacation End Date"
    override val leaveFormDelegate = "Delegate active tasks to proxy assignee"
    override val leaveFormReason = "Justification Comments"
    override val formSubmitButton = "Commit Request to Queue"
    override val halfDayFormDate = "Absence Date"
    override val halfDayFormFrom = "Start hour"
    override val halfDayFormTo = "End hour"
    override val halfDayFormReason = "Justification Comments"
    override val halfDaySuccessToast = "Half-day absence request queued successfully for review."
    override val formSendButton = "Transmit Request"
    override val cancelLeaveFormSelect = "Target leave record ID"
    override val cancelLeaveFormReason = "Justification Comments"
    override val cancelLeaveSuccessToast = "Casual leave cancellation request transmitted."
    override val cancelLeaveFormSubmit = "Commit Revocation"
    override val correctionFormDate = "Target adjustment date"
    override val correctionFormProposed = "Proposed hours (In/Out)"
    override val correctionFormReason = "Justification Comments"
    override val correctionSuccessToast = "Punch adjustment logged. Record queued for geo-audit."
    override val correctionFormSubmit = "Record adjustment"
    override val wfhFormStart = "Vacation Start Date"
    override val wfhFormEnd = "Vacation End Date"
    override val wfhFormReason = "Justification Comments"
    override val wfhSuccessToast = "Telecommuting schedule application logged for HR analysis."
    override val medicalFormAmount = "Receipt Value (Rial)"
    override val medicalFormHospital = "Medical Hospital Provider"
    override val medicalFormInvoice = "Official Receipt No."
    override val medicalSuccessToast = "Medical claim receipt recorded for finance verification."
    override val medicalFormSubmit = "Process Medical Reimbursement"
    override val loanFormAmount = "Desired Capital (Rial)"
    override val loanFormDuration = "Installment period (Months)"
    override val loanFormReason = "Justification Comments"
    override val loanSuccessToast = "Advance loan request processed to audit queue."
    override val loanFormSubmit = "Apply for Salary Advance"

    override val successHalfdayToast = "Half-day absence request queued successfully for review."
    override val successCancelToast = "Casual leave cancellation request transmitted."
    override val successCorrectionToast = "Punch adjustment logged. Record queued for geo-audit."
    override val successWfhToast = "Telecommuting schedule application logged for HR analysis."
    override val successMedicalToast = "Medical claim receipt recorded for finance verification."
    override val successLoanToast = "Advance loan request processed to audit queue."

    override val chatHeaderTitle = "Falak Secured Team Channel"
    override val chatDescription = "Instant encrypted work messaging over SignalR hubs."
    override val chatTypingIndicator = "Typing..."
    override val chatOnlineStatus = "Online"
    override val chatOfflineStatus = "Offline"
    override val chatInputPlaceholder = "Type a message..."

    override val chatHeaderDesc = "Instant encrypted work messaging over SignalR hubs."
    override val chatTypingText = "Typing..."
    override val chatOnlineText = "Online"
    override val chatOfflineText = "Offline"

    override val approvalsHeaderTitle = "Unified Approvals Center"
    override val approvalsDescription = "Process workflow approvals, check notifications, and perform status reviews."
    override val approvalsTabNotifications = "Notifications"
    override val approvalsTabPaths = "Pending Approvals"
    override val approvalsEmptyNotifications = "No active notifications."
    override val approvalsEmptyPaths = "No pending approvals found."
    override val approvalsDetailTitle = "Transaction Details:"
    override val approvalsButtonQuickApprove = "Pre-Approve ✅"
    override val approvalsButtonRejectReason = "Reject with Note ❌"
    override val approvalsButtonApproveImmediate = "Approve"
    override val approvalsButtonRejectRevision = "Reject"

    override val approvalsHeaderDesc = "Process workflow approvals, check notifications, and perform status reviews."
    override val approvalsTabNotif = "Notifications"
    override val approvalsTabPending = "Pending Approvals"
    override val approvalsEmptyNotif = "No active notifications."
    override val approvalsDetailsTitle = "Transaction Details:"
    override val approvalsAcceptToast = "Immediate approval successfully granted!"
    override val approvalsRejectToast = "Request rejected and returned to queue."
    override val approvalsApproveButton = "Pre-Approve ✅"
    override val approvalsRejectButton = "Reject with Note ❌"
    override val approvalsEmptyPending = "No pending approvals found."
    override val approvalsStaffApprovedToast = "Request for %s approved successfully!"
    override val approvalsStaffRejectedToast = "Request for %s returned to audit queue."
    override val approvalApproveAction = "Approve"
    override val approvalRejectAction = "Reject"

    override val paySlipHeader = "Certified Payroll Slip"
    override val payBasicLabel = "Basic Salary (Basic)"
    override val payAllowancesLabel = "Allowances (Housing & Transport)"
    override val payDeductionsLabel = "Deductions & Social (GOSI)"
    override val payNetLabel = "Net Credited Wage (Net)"

    override val walletPayrollHeader = "Certified Payroll Slip - May 2026"
    override val walletBasicSalary = "Basic Salary (Basic)"
    override val walletAllowance = "Allowances (Housing & Transport)"
    override val walletDeductions = "Deductions & Social (GOSI)"
    override val walletNetSalary = "Net Credited Wage (Net)"

    override val custodySectionHeader = "Assigned Custody Profile (Custody)"
    override val custodyEmptyText = "No company assets assigned to this profile."
    override val custodySerialLabel = "S/N"
    override val custodyStatusReceived = "Acknowledged & Received"

    override val walletCustodyHeader = "Assigned Custody Profile (Custody)"
    override val walletCustodyEmpty = "No company assets assigned to this profile."
    override val walletSerialNumber = "S/N: %s"
    override val walletHandoverStatus = "Acknowledged & Received"

    override val docUploadHeader = "Document Vault & Verification"
    override val docUploadActionLabel = "Upload ID/National residency card for verification:"
    override val docUploadButton = "Attach Identity Card (PDF/Camera)"
    override val docUploadSuccessToast = "Identity document parsed successfully. Expiration alert logged!"

    override val walletDocsHeader = "Document Vault & Verification"
    override val walletUploadLabel = "Upload ID/National residency card for verification:"
    override val walletUploadBtn = "Attach Identity Card (PDF/Camera)"
    override val walletUploadSuccessToast = "Identity document parsed successfully. Expiration alert logged!"

    override val emptyScreenMessage = "No items found."

    override val tabEmployees = "Employees"
    override val employeesHeaderTitle = "Employees Management Hub"
    override val employeesHeaderDesc = "Manager portal to review staff performance, salaries, and attendance records."
    override val searchEmployeePlaceholder = "Search by employee name or ID..."
    override val employeeStatusActive = "Connected"
    override val employeeStatusOnLeave = "On Leave"
    override val employeeStatusOffline = "Out of reach"
    override val employeeSalaryDetailsTitle = "Salary Breakdown & Financial Details"
    override val employeeCategoryTeam = "Direct Team Members"
    override val employeeSalaryBasic = "Basic Salary"
    override val employeeSalaryHousing = "Housing Allowance"
    override val employeeSalaryTransport = "Transportation Allowance"
    override val employeeSalaryDeductions = "Deductions & GOSI"
    override val employeeLoansHeader = "Assigned Loans & Advances"
    override val employeeLoansRemaining = "Remaining for repayment: %s"
    override val employeeDocumentStatus = "Document status: %s"
}
