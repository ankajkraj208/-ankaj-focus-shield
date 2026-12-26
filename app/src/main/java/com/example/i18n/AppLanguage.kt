package com.example.i18n

import androidx.compose.runtime.compositionLocalOf

/**
 * Languages widely spoken across India (plus English & Hinglish).
 * Order puts English, Hindi, and Hinglish first, followed by major regional languages
 * ordered roughly by speaker population across the country.
 */
enum class AppLanguage(
    val code: String,
    val label: String,
    val englishName: String,
    val shortLabel: String
) {
    EN("en", "English", "English", "EN"),
    HI("hi", "हिन्दी", "Hindi", "हिं"),
    HINGLISH("hinglish", "Hinglish", "Hindi (Roman)", "HNG"),
    BN("bn", "বাংলা", "Bengali", "বাং"),
    TE("te", "తెలుగు", "Telugu", "తెలు"),
    MR("mr", "मराठी", "Marathi", "मरा"),
    TA("ta", "தமிழ்", "Tamil", "தமி"),
    UR("ur", "اردو", "Urdu", "اردو"),
    GU("gu", "ગુજરાતી", "Gujarati", "ગુજ"),
    KN("kn", "ಕನ್ನಡ", "Kannada", "ಕನ್ನ"),
    ML("ml", "മലയാളം", "Malayalam", "മല"),
    PA("pa", "ਪੰਜਾਬੀ", "Punjabi", "ਪੰਜ"),
    OR("or", "ଓଡ଼ିଆ", "Odia", "ଓଡ଼ି");

    companion object {
        fun fromCode(code: String?): AppLanguage =
            entries.firstOrNull { it.code.equals(code, ignoreCase = true) } ?: EN
    }
}

data class AppStrings(
    // Auth
    val appTagline: String,
    val signInWithGoogle: String,
    val authSubtitle: String,
    val authSyncNote: String,
    // Nav
    val navFocus: String,
    val navInsights: String,
    val navShield: String,
    val navRooms: String,
    val navCoach: String,
    // Focus
    val focusTitle: String,
    val modeFocus: String,
    val modePomodoro: String,
    val modeStrict: String,
    val modeStopwatch: String,
    val start: String,
    val pause: String,
    val resume: String,
    val finish: String,
    val reset: String,
    val todayFocus: String,
    val streakLabel: String,
    val blockedLabel: String,
    val shieldArmed: String,
    val shieldOff: String,
    val soundOff: String,
    val soundRain: String,
    val soundBrown: String,
    val strictActiveBanner: String,
    val sessionSavedToast: String,
    val minutesUnit: String,
    val daysUnit: String,
    val focusGoalProgress: String,
    val subjectLabel: String,
    // Insights
    val insightsTitle: String,
    val grantUsageTitle: String,
    val grantUsageBody: String,
    val grantAccessBtn: String,
    val screenTimeToday: String,
    val focusRatioLabel: String,
    val hourlyActivity: String,
    val topDistractions: String,
    val weeklyHeatmap: String,
    val noUsageYet: String,
    val refresh: String,
    // Shield
    val shieldTitle: String,
    val reelsShortsTitle: String,
    val reelsShortsSubtitle: String,
    val accessibilityOn: String,
    val accessibilityOff: String,
    val enableShieldBtn: String,
    val disclosureTitle: String,
    val disclosureBody: String,
    val disclosureAccept: String,
    val cancel: String,
    val appLimitsTitle: String,
    val addRuleBtn: String,
    val softPause: String,
    val strictLock: String,
    val dailyCapLabel: String,
    val youtubeShorts: String,
    val instagramReels: String,
    val snapchatSpotlight: String,
    val facebookReels: String,
    val mindfulPauseTitle: String,
    val mindfulPauseBody: String,
    val strictBlockTitle: String,
    val strictBlockBody: String,
    val returnToAnkaj: String,
    val continueAnyway: String,
    // Rooms
    val roomsTitle: String,
    val createRoom: String,
    val joinByCode: String,
    val publicRooms: String,
    val myRooms: String,
    val noRoomsYet: String,
    val enterCodeHint: String,
    val joinBtn: String,
    val leaveRoom: String,
    val sendPulse: String,
    val pulseNudge1: String,
    val pulseNudge2: String,
    val roomTitleHint: String,
    val inviteCodeLabel: String,
    val membersLabel: String,
    val focusingStatus: String,
    val breakStatus: String,
    val leaderboardTitle: String,
    // Coach
    val coachTitle: String,
    val coachSubtitle: String,
    val coachInputHint: String,
    val blueprintTitle: String,
    val bpDiagnose: String,
    val bp4HourPlan: String,
    val bpRecover: String,
    val bpWeeklyAudit: String,
    val startThisSession: String,
    val retry: String,
    val clearChat: String,
    // Settings
    val settingsTitle: String,
    val languageLabel: String,
    val dailyGoalLabel: String,
    val strictDefaultLabel: String,
    val cloudSynced: String,
    val signOut: String,
    val close: String
)

fun stringsFor(language: AppLanguage): AppStrings = when (language) {
    AppLanguage.EN -> enStrings()
    AppLanguage.HI -> hiStrings()
    AppLanguage.HINGLISH -> hinglishStrings()
    AppLanguage.BN -> bnStrings()
    AppLanguage.TE -> teStrings()
    AppLanguage.MR -> mrStrings()
    AppLanguage.TA -> taStrings()
    AppLanguage.UR -> urStrings()
    AppLanguage.GU -> guStrings()
    AppLanguage.KN -> knStrings()
    AppLanguage.ML -> mlStrings()
    AppLanguage.PA -> paStrings()
    AppLanguage.OR -> orStrings()
}

val LocalAppStrings = compositionLocalOf { stringsFor(AppLanguage.EN) }
val LocalAppLanguage = compositionLocalOf { AppLanguage.EN }
