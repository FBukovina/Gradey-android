package com.bukovinafilip.gradey.domain

import com.bukovinafilip.gradey.model.AbsenceResponse
import com.bukovinafilip.gradey.model.DashboardData
import com.bukovinafilip.gradey.model.EduPageSessionData
import com.bukovinafilip.gradey.model.GradeyAccount
import com.bukovinafilip.gradey.model.GradeyAuthSession
import com.bukovinafilip.gradey.model.LinkedSchoolAccount
import com.bukovinafilip.gradey.model.LinkedWebDevice
import com.bukovinafilip.gradey.model.MarksResponse
import com.bukovinafilip.gradey.model.NotificationPreferences
import com.bukovinafilip.gradey.model.SchoolProvider
import com.bukovinafilip.gradey.model.SchoolStudentProfile
import com.bukovinafilip.gradey.model.StoredSession
import com.bukovinafilip.gradey.model.StravaCZMeal
import com.bukovinafilip.gradey.model.StravaCZMenu
import com.bukovinafilip.gradey.model.StravaCZStoredSession
import com.bukovinafilip.gradey.model.Subject
import com.bukovinafilip.gradey.model.TimetableWeek
import com.bukovinafilip.gradey.model.WebPairingChallengePreview
import com.bukovinafilip.gradey.model.WebPairingPayload

sealed interface SchoolLoginStep {
    data class SignedIn(val session: StoredSession) : SchoolLoginStep
    data class TwoFactor(val prompt: EduPageTwoFactorPrompt = EduPageTwoFactorPrompt()) : SchoolLoginStep
    data class StudentSelection(val students: List<SchoolStudentProfile>) : SchoolLoginStep
}

data class EduPageTwoFactorPrompt(
    val supportsCode: Boolean = true,
    val supportsDeviceApproval: Boolean = true,
)

interface BakalariClient {
    suspend fun login(baseURL: String, username: String, password: String): com.bukovinafilip.gradey.model.LoginResponse
    suspend fun refreshToken(baseURL: String, refreshToken: String): com.bukovinafilip.gradey.model.LoginResponse
    suspend fun fetchMarks(baseURL: String, accessToken: String): MarksResponse
    suspend fun fetchAbsences(baseURL: String, accessToken: String): AbsenceResponse
    suspend fun fetchUser(baseURL: String, accessToken: String): com.bukovinafilip.gradey.model.UserResponse
    suspend fun fetchTimetable(baseURL: String, accessToken: String, date: String): com.bukovinafilip.gradey.model.TimetableResponse
    suspend fun fetchPermanentTimetable(baseURL: String, accessToken: String): com.bukovinafilip.gradey.model.TimetableResponse =
        throw UnsupportedOperationException("The permanent timetable is not available for this school account.")
    /** Every report card the school has issued (`api/3/marks/final`). */
    suspend fun fetchFinalMarks(baseURL: String, accessToken: String): com.bukovinafilip.gradey.model.FinalMarksResponse =
        throw UnsupportedOperationException("Report cards are not available for this school account.")
    suspend fun predictSubject(baseURL: String, accessToken: String, subject: Subject, markText: String, weight: Int): Subject
    /** Homework due between two days, both `yyyy-MM-dd` (`api/3/homeworks`). */
    suspend fun fetchHomeworks(baseURL: String, accessToken: String, from: String, to: String): com.bukovinafilip.gradey.model.HomeworkResponse =
        throw UnsupportedOperationException("Homework is not available for this school account.")
    /** Sets the student's own done tick, as the official app does. */
    suspend fun setHomeworkDone(baseURL: String, accessToken: String, homeworkID: String, isDone: Boolean): Unit =
        throw UnsupportedOperationException("Homework is not available for this school account.")
    /** One Komens list (`api/3/komens/messages/received` or `…/noticeboard`). */
    suspend fun fetchKomens(baseURL: String, accessToken: String, box: KomensBox): com.bukovinafilip.gradey.model.KomensResponse =
        throw UnsupportedOperationException("Komens is not available for this school account.")
    /** Marks a Komens message read at the school, as opening it in the official app does. */
    suspend fun markKomensRead(baseURL: String, accessToken: String, messageID: String): Unit =
        throw UnsupportedOperationException("Komens is not available for this school account.")
    /** A homework or Komens attachment; both come from the Komens endpoint. */
    suspend fun downloadAttachment(baseURL: String, accessToken: String, attachmentID: String): ByteArray =
        throw UnsupportedOperationException("Attachments are not available for this school account.")
}

interface EduPageClient {
    suspend fun beginLogin(baseURL: String, username: String, password: String): SchoolLoginStep
    suspend fun completeTwoFactor(code: String): SchoolLoginStep
    suspend fun completeApprovedTwoFactor(): SchoolLoginStep
    suspend fun isTwoFactorConfirmed(): Boolean
    suspend fun resendTwoFactorNotification()
    suspend fun selectStudent(studentID: String): EduPageSessionData
    suspend fun switchStudent(studentID: String, session: EduPageSessionData, baseURL: String): EduPageSessionData
    suspend fun restore(stored: EduPageSessionData, baseURL: String): EduPageSessionData
    suspend fun fetchMarks(baseURL: String, session: EduPageSessionData): MarksResponse
    suspend fun fetchAbsences(baseURL: String, session: EduPageSessionData): AbsenceResponse
    suspend fun fetchUser(baseURL: String, session: EduPageSessionData): com.bukovinafilip.gradey.model.UserResponse
    suspend fun fetchTimetable(baseURL: String, session: EduPageSessionData, weekStart: String): com.bukovinafilip.gradey.model.TimetableResponse
}

interface SchoolRepository {
    suspend fun bootstrapSession(): StoredSession?
    suspend fun currentStoredSession(): StoredSession?
    suspend fun beginLogin(provider: SchoolProvider, schoolURL: String, username: String, password: String): SchoolLoginStep
    suspend fun isEduPageTwoFactorConfirmed(): Boolean = false
    suspend fun resendEduPageTwoFactorNotification() {}
    suspend fun completeEduPageTwoFactor(code: String): SchoolLoginStep
    suspend fun completeApprovedEduPageTwoFactor(): SchoolLoginStep
    suspend fun selectEduPageStudent(studentID: String): StoredSession
    suspend fun switchEduPageStudent(studentID: String)
    suspend fun activateLinkedSchoolAccount(session: StoredSession): StoredSession
    suspend fun logout()
    suspend fun loadCachedDashboard(): DashboardData?
    suspend fun loadDashboard(forceRefresh: Boolean = false): DashboardData
    suspend fun loadAbsence(forceRefresh: Boolean = false): AbsenceResponse
    suspend fun loadCachedTimetable(weekContaining: String): TimetableWeek?
    suspend fun loadTimetable(weekContaining: String): TimetableWeek
    suspend fun loadCachedPermanentTimetable(): TimetableWeek? = null
    suspend fun loadPermanentTimetable(): TimetableWeek =
        throw UnsupportedOperationException("The permanent timetable is not available for this school account.")
    suspend fun predictSubjectAverage(subject: Subject, markText: String, weight: Int): Double?
    /** Saved report cards, newest first; empty when none are saved or the school has none. */
    suspend fun loadCachedReportCards(): List<ReportCardTerm> = emptyList()
    /** Report cards from the school, newest first. Bakaláři only; other providers return nothing. */
    suspend fun loadReportCards(): List<ReportCardTerm> = emptyList()
    /** The saved homework list; empty when none is saved or the school has none. */
    suspend fun loadCachedHomework(): List<Homework> = emptyList()
    /** Homework from the school, by due day. Bakaláři only; other providers return nothing. */
    suspend fun loadHomework(): List<Homework> = emptyList()
    /** Ticks homework off at the school, then in the saved list. */
    suspend fun setHomeworkDone(id: String, isDone: Boolean) {}
    /** The saved Komens lists; null when none are saved or the school has no Komens. */
    suspend fun loadCachedKomens(): com.bukovinafilip.gradey.model.KomensSnapshot? = null
    /** Received messages and the noticeboard from the school. Bakaláři only; other providers return empty lists. */
    suspend fun loadKomens(): com.bukovinafilip.gradey.model.KomensSnapshot = com.bukovinafilip.gradey.model.KomensSnapshot()
    /** Marks a message read at the school, then in the saved lists. */
    suspend fun markKomensRead(id: String) {}
    /** The bytes of a homework or Komens attachment. */
    suspend fun downloadAttachment(attachment: SchoolAttachment): ByteArray =
        throw UnsupportedOperationException("Attachments are not available for this school account.")
    /** Every semester of marks and absence this device has seen for the account, for Gradey Recap. */
    suspend fun loadRecapArchive(): com.bukovinafilip.gradey.model.RecapArchive = com.bukovinafilip.gradey.model.RecapArchive()
}

class GradeySessionExpiredException(cause: Throwable? = null) : IllegalStateException(AccountFailureReason.SESSION_EXPIRED.defaultMessage, cause), UserFacingFailure {
    override val failureReason = AccountFailureReason.SESSION_EXPIRED
}

interface GradeyAuthRepository {
    suspend fun bootstrapSession(): GradeyAuthSession?
    suspend fun cachedSession(): GradeyAuthSession? = bootstrapSession()
    suspend fun validSession(): GradeyAuthSession = bootstrapSession() ?: throw GradeySessionExpiredException()
    suspend fun refreshAccount(): GradeyAccount
    suspend fun updateFullName(fullName: String): GradeyAccount
    suspend fun signInWithGoogle(idToken: String, accessToken: String? = null, fullName: String? = null): GradeyAuthSession
    suspend fun appleSignInAvailable(): Boolean = false
    suspend fun beginAppleSignIn(): String = throw AccountFailureException(AccountFailureReason.APPLE_SIGN_IN_UNAVAILABLE)
    suspend fun completeAppleSignIn(callbackURL: String): GradeyAuthSession = throw AccountFailureException(AccountFailureReason.APPLE_SIGN_IN_UNAVAILABLE)
    suspend fun cancelAppleSignIn() {}
    suspend fun signOut()
}

interface LinkedAccountRepository {
    suspend fun storedSession(accountID: String): StoredSession? = null
    suspend fun activateAccount(accountID: String): StoredSession? = storedSession(accountID)
    suspend fun localAccounts(): List<LinkedSchoolAccount>
    suspend fun cachedAccounts(): List<LinkedSchoolAccount> = localAccounts()
    suspend fun linkSchoolAccount(session: StoredSession, displayName: String, user: com.bukovinafilip.gradey.model.UserResponse? = null): LinkedSchoolAccount
    suspend fun reconnectSchoolAccount(accountID: String, session: StoredSession, displayName: String, user: com.bukovinafilip.gradey.model.UserResponse? = null): LinkedSchoolAccount
    suspend fun updateNotificationsEnabled(accountID: String, enabled: Boolean): LinkedSchoolAccount
    suspend fun unlinkAccount(accountID: String)
    suspend fun clearLocalAccounts()
}

interface LinkedWebDeviceRepository {
    suspend fun cachedDevices(): List<LinkedWebDevice> = emptyList()
    suspend fun fetchDevices(): List<LinkedWebDevice>
    suspend fun inspectChallenge(payload: WebPairingPayload): WebPairingChallengePreview
    suspend fun rejectChallenge(payload: WebPairingPayload)
    suspend fun approveChallenge(
        payload: WebPairingPayload,
        schoolSession: StoredSession,
        user: com.bukovinafilip.gradey.model.UserResponse? = null,
    ): LinkedWebDevice
    suspend fun revokeDevice(sessionID: String)
    suspend fun revokeAllDevices(): Int
    suspend fun clearLocalDevices() {}
}

interface GradeyHistoryRepository {
    suspend fun gradeHistory(accountID: String?): List<GradeHistoryTrend>
}

data class GradeHistoryTrend(
    val subjectID: String,
    val subjectName: String,
    val averageDelta: Double,
    val markCountDelta: Int,
    val firstAverage: Double? = null,
    val latestAverage: Double? = null,
    val firstMarkCount: Int? = null,
    val latestMarkCount: Int? = null,
)

interface DevicePushTokenClient {
    suspend fun registerDeviceToken(token: String, platform: String, environment: String, gradeySession: GradeyAuthSession)
    suspend fun updateNotificationPreferences(preferences: NotificationPreferences, gradeySession: GradeyAuthSession)
}

interface StravaCZRepository {
    suspend fun bootstrapSession(): StravaCZStoredSession?
    suspend fun loadCachedMenu(): StravaCZMenu?
    suspend fun login(canteenNumber: String, username: String, password: String): StravaCZStoredSession
    suspend fun loadMenu(forceRefresh: Boolean = false): Pair<StravaCZStoredSession, StravaCZMenu>
    suspend fun setMeal(meal: StravaCZMeal, ordered: Boolean): Pair<StravaCZStoredSession, StravaCZMenu>
    suspend fun logout()
}
