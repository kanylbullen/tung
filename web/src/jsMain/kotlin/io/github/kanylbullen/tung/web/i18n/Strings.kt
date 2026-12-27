package io.github.kanylbullen.tung.web.i18n

import io.github.kanylbullen.tung.web.admin.AdminDeleteResult
import io.github.kanylbullen.tung.web.sync.ChangePasswordResult
import io.github.kanylbullen.tung.web.sync.SignOutOthersResult
import io.github.kanylbullen.tung.web.sync.DeleteAccountResult
import io.github.kanylbullen.tung.core.Muscle
import io.github.kanylbullen.tung.core.MuscleGroup
import io.github.kanylbullen.tung.core.importing.SkipReason
import io.github.kanylbullen.tung.core.sync.SyncFailure
import io.github.kanylbullen.tung.web.ai.AiFailure
import io.github.kanylbullen.tung.web.sync.AuthFailure
import io.github.kanylbullen.tung.web.sync.ForgotResult
import io.github.kanylbullen.tung.web.sync.ResendResult

/**
 * The web app's texts. English is the default and Swedish the first
 * translation, as in the apps; the wording follows the phone's strings
 * where the screen is the same. A new language is a new object here and a
 * line in [stringsFor].
 */
interface Strings {
    /** The language's tag, for `<html lang>` and `Intl`. */
    val tag: String

    val appName: String

    /** Between the parts of one line ("Thu 22 Oct · 47 min"), the phone's `row_separator`. */
    val separator: String
    val loading: String
    val storageUnavailable: String

    // Sign in
    val signInIntro: String
    val email: String
    val password: String
    val server: String
    val useAnotherServer: String
    val signIn: String
    val signingIn: String
    val createAccount: String
    val creatingAccount: String
    val forgotPassword: String
    val forgotNeedsEmail: String
    fun forgotResult(result: ForgotResult, email: String): String

    /** Under the Google button, above the email form. */
    val googleHint: String
    /** The same with Apple's button there too. */
    val signInWindowHint: String
    /** Sign in with Apple's button, in Apple's own wording. */
    val continueWithApple: String
    val orWithEmail: String
    val errorFields: String
    val errorUrl: String
    val errorUrlHttps: String
    fun authFailure(failure: AuthFailure): String

    // Home
    val home: String
    val thisWeek: String
    fun weekWorkouts(count: Int): String
    fun weekSets(count: Int): String
    val weekNone: String
    fun weekLast(volume: String, unit: String): String
    val weekBest: String
    fun weekDaysDescription(days: String): String
    val weekDaysNone: String
    fun inProgressFor(duration: String): String
    val inProgressHint: String
    val routines: String
    val routinesEmpty: String
    val recent: String
    val homeEmpty: String
    val showAll: String

    // Workout
    val startWorkout: String
    val start: String
    val resumeWorkout: String
    val noWorkout: String
    val addExercise: String
    val addSet: String
    fun last(sets: String): String
    val finish: String
    val discard: String
    val finishTitle: String
    fun finishDropsOpen(count: Int): String
    val finishAllLogged: String
    val finishNothingLogged: String
    val keepTraining: String
    val discardTitle: String
    val discardBody: String
    val searchExercises: String
    val noMatches: String
    val close: String
    val emptyWorkout: String
    fun setDone(number: Int): String
    fun removeExercise(name: String): String
    val weight: String
    val reps: String
    val done: String
    val applyToOpenSets: String
    val less: String
    val more: String
    fun logSet(name: String, values: String): String
    fun addSetSticky(name: String, values: String): String
    val rest: String
    val skip: String
    val plusThirty: String
    fun makeCurrent(number: Int): String
    val currentSet: String
    fun removeExerciseTitle(name: String, logged: Int): String
    val remove: String

    // Workout detail
    val duration: String
    val setsLabel: String
    fun volumeLabel(unit: String): String
    fun bestSetLine(sets: Int, volume: String, e1rm: String?, unit: String): String
    fun heartRate(avg: Int, max: Int?): String
    fun calories(kcal: Int): String
    val saveAsRoutine: String
    val routineName: String
    val save: String
    val cancel: String
    fun savedAsRoutine(name: String): String
    val saveAsNewRoutine: String
    fun updateRoutine(name: String): String
    fun updateRoutineTitle(name: String): String
    val updateRoutineBody: String
    val update: String
    fun routineUpdated(name: String): String
    fun routineUpdateFailed(name: String): String
    val deleteWorkout: String
    val deleteWorkoutTitle: String
    val deleteWorkoutBody: String
    val delete: String
    val notFound: String

    // A workout logged after the fact
    val logPastWorkout: String
    val logWorkout: String
    val pastBusy: String
    val openWorkout: String
    val changeDateTime: String
    val date: String
    val startTime: String
    val durationShorter: String
    val durationLonger: String
    fun startedAt(when_: String): String
    /** Beside the stopped clock of a workout with no input for an hour (issue #261). */
    val paused: String
    fun pausedAt(clock: String): String
    /** Why `set_workout_time` refused, from its reasons. */
    fun timeChangeRefused(reasons: List<String>): String

    // Routines
    val newRoutine: String
    val newRoutineTitle: String
    val routinesAllEmpty: String
    val rename: String
    val renameRoutine: String
    val deleteRoutine: String
    val deleteRoutineTitle: String
    val deleteRoutineBody: String
    val addRoutineExercise: String
    val routineEmptyHint: String
    val setsShort: String
    fun targetReps(reps: Int?): String
    fun targetRepsTitle(name: String): String
    val clearTargetReps: String
    val moveUp: String
    val moveDown: String
    fun fewerSets(name: String): String
    fun moreSets(name: String): String
    val lastUsedNever: String

    // Progress
    val progress: String
    val last12Weeks: String
    fun streak(weeks: Int): String
    val exercises: String
    val recentRecords: String
    val records: String
    val lastSessions: String
    val progressEmpty: String
    val chartEmpty: String
    fun metricLabel(metric: io.github.kanylbullen.tung.core.progress.ProgressMetric): String
    fun rangeShort(range: io.github.kanylbullen.tung.core.progress.ProgressRange): String
    fun rangeLong(range: io.github.kanylbullen.tung.core.progress.ProgressRange): String
    fun recordLabel(kind: io.github.kanylbullen.tung.core.progress.RecordKind): String
    fun changeIn(change: String, range: String): String
    fun noChangeIn(range: String): String
    fun sessionsIn(count: Int, range: String): String
    fun chartSummary(metric: String, range: String, from: String, to: String, unit: String): String

    // Summary
    val summaryTitle: String
    val newRecord: String
    val musclesWorked: String
    fun routineMuscles(muscles: String): String
    fun musclesWorkedDescription(muscles: String): String
    fun muscleName(muscle: Muscle): String
    fun uncountedSets(count: Int): String

    // Exercises
    val all: String
    fun groupLabel(group: MuscleGroup): String
    val custom: String
    fun equipmentFilter(count: Int?): String
    val addToRoutine: String
    val addToWorkout: String
    val chooseRoutine: String
    val noRoutinesYet: String
    fun addedToRoutine(name: String): String
    val notLogged: String
    fun lastTime(date: String): String
    fun bestSetLabel(unit: String): String
    fun inWorkouts(count: Int): String
    val howTo: String
    val primary: String
    val secondary: String
    fun mapDescription(primary: String, secondary: String?): String
    val exerciseNotFound: String

    // Programs
    val programs: String
    val programsHint: String
    fun programsActive(name: String): String
    val programsEmpty: String
    val newProgram: String
    val create: String
    val modeFixed: String
    val modeFixedHint: String
    val modeRotating: String
    val modeRotatingHint: String
    val mode: String
    val active: String
    val activate: String
    val deactivate: String
    fun dayCount(count: Int): String
    fun dayOf(number: Int, count: Int): String
    val noWeekdays: String
    val programDaysEmpty: String
    val addDay: String
    val chooseRoutineForDay: String
    val removeDay: String
    val renameProgram: String
    val deleteProgram: String
    val deleteProgramTitle: String
    val deleteProgramBody: String
    val programNotFound: String
    fun todayFixed(routine: String): String
    val restDay: String
    val chooseAnother: String
    val chooseDay: String
    val dayGone: String

    // Selecting routines, creating exercises
    val select: String
    val selectAll: String
    val leaveSelection: String
    fun selectedCount(count: Int): String
    val deleteSelected: String
    fun deleteManyTitle(count: Int): String
    val deleteManyBody: String
    fun deleteManyDays(count: Int): String
    val createExercise: String
    val muscleGroup: String
    val equipment: String

    // Import
    val data: String
    val importJefit: String
    val importJefitHint: String
    val importReading: String
    val importNotRecognised: String
    val importUnreadable: String
    val importEmpty: String
    fun importCounts(workouts: Int, sets: Int, routines: Int): String
    val reviewTitle: String
    val reviewHint: String
    val choose: String
    val createChoice: String
    fun decidedCount(decided: Int, total: Int): String
    fun decidedUse(name: String): String
    fun decidedCreate(name: String): String
    val decidedSkip: String
    val change: String
    fun usedInWorkouts(count: Int): String
    val onlyInRoutines: String
    val createRemaining: String
    val skipRemaining: String
    fun setTypeNote(type: String, count: Int): String
    val skippedTitle: String
    fun skipReason(reason: SkipReason, count: Int): String
    val importAction: String
    val decideFirst: String
    val importing: String
    val importDoneTitle: String
    fun importDoneAdded(what: String): String
    fun importDoneAlready(count: Int): String
    val undoImport: String
    fun importUndone(count: Int): String
    fun lastImport(workouts: Int, date: String): String
    val undoLastImport: String
    fun undoImportTitle(count: Int): String
    val undoImportBody: String
    fun deleteImportRoutines(count: Int): String
    val deleteImportRoutinesBody: String

    // Assistant
    val assistant: String
    val aiEntryHint: String
    val aiIntro: String
    val askProgram: String
    val askNext: String
    val askPlateaus: String
    val aiNotConfigured: String
    val openSettings: String
    val aiAsking: String
    val showWhatIsSent: String
    val payloadTitle: String
    val send: String
    val setFromLastTime: String
    val programDefaultName: String
    val saveProgram: String
    val saveProgramHint: String
    val startThisWorkout: String
    val saveFailed: String
    val plateausNone: String
    val aiSettingsIntro: String
    val providerOpenAi: String
    val providerOpenAiHint: String
    val providerAnthropic: String
    val providerAnthropicHint: String
    val baseUrl: String
    val baseUrlHint: String
    val model: String
    val modelHint: String
    val apiKey: String
    val apiKeyHint: String
    val keySaved: String
    val removeKey: String
    val keyRemoved: String
    val keyDropped: String
    val jsonMode: String
    val jsonModeHint: String
    val test: String
    val testing: String
    val saved: String
    val testOk: String
    val errorAiUrl: String
    val errorAiUrlHttps: String
    val errorModel: String
    fun payloadIntro(host: String): String
    fun aiDropped(count: Int): String
    fun targetSets(count: Int): String
    fun plateauSince(date: String): String
    fun aiFailure(failure: AiFailure): String
    fun providerSays(message: String): String

    // Voice
    val voiceMic: String
    val voiceStop: String
    val voiceListening: String
    fun voiceValues(weight: String, reps: Int): String
    fun voiceLogged(weight: String, reps: Int): String
    fun voiceNext(name: String, set: Int): String
    fun voiceSetAdded(name: String): String
    val voiceRest: String
    fun voiceRestOff(name: String): String
    val voiceNoSet: String
    val voiceNoPrevious: String
    val voiceNoNext: String
    fun voiceNotUnderstood(text: String): String
    val voiceHeardNothing: String
    val voicePermission: String
    val voiceNetwork: String
    val voiceFailed: String
    val askAssistant: String
    fun weeksSummary(volumes: String): String

    // Settings
    val settings: String
    val training: String
    val defaultRest: String
    val restOff: String
    val myEquipment: String
    val equipmentHint: String
    val everything: String
    val bodyweightOnly: String
    fun equipmentLabel(kind: io.github.kanylbullen.tung.core.Equipment): String
    val account: String
    val about: String
    val version: String
    val licenceText: String
    val sourceCode: String
    val catalogueText: String
    val privacy: String

    // Server admin (Settings, for the server's admins only)
    val serverAdmin: String
    val serverAdminHint: String
    fun accountCount(count: Int): String
    fun accountsShown(shown: Int, total: Int): String
    fun joined(date: String): String
    val signInGoogle: String
    val signInApple: String
    val signInPassword: String
    val adminBadge: String
    fun lastSeen(date: String): String
    val neverSeen: String
    fun lastWorkout(date: String): String
    val testerSignups: String
    val testerSignupsHint: String
    val testersEmpty: String
    val copyAddresses: String
    val copyPlayAddresses: String
    val playAddressesHint: String
    val copied: String
    fun removeTester(email: String): String
    val removeTesterBody: String
    val deleteUser: String
    fun deleteUserTitle(email: String): String
    val deleteUserBody: String
    val deleteUserEmail: String
    val deleteUserConfirm: String
    fun deleteUserFailure(result: AdminDeleteResult): String
    val adminFailed: String
    val adminNotAdmin: String
    val tryAgain: String

    // Feedback (Settings → Send feedback, and its list on Server admin)
    val sendFeedback: String
    val sendFeedbackHint: String
    val feedbackBug: String
    val feedbackIdea: String
    val feedbackMessageLabel: String
    val feedbackScreenshotsHint: String
    val feedbackScreenshotNotice: String
    val addScreenshot: String
    fun screenshotAlt(number: Int): String
    fun removeScreenshot(number: Int): String
    fun openScreenshot(number: Int): String
    fun showScreenshots(count: Int): String
    val sending: String
    val feedbackSent: String
    val feedbackTooLarge: String
    val feedbackTooManyToday: String
    val feedbackUnreadable: String
    val feedbackFailed: String
    val feedbackSignedOut: String
    fun feedbackHeading(open: Int): String
    val feedbackEmpty: String
    val markResolved: String
    val reopen: String
    val resolved: String
    val deleteFeedbackTitle: String
    val deleteFeedbackBody: String
    fun platformName(platform: String): String

    // Server admin's tabs, filters and bulk actions
    val adminTabs: String
    fun adminTabFeedback(open: Int): String
    fun adminTabUsers(count: Int): String
    val filterOpen: String
    val filterResolved: String
    val filterAll: String
    val filterAllKinds: String
    val filterBugs: String
    val filterIdeas: String
    val searchFeedback: String
    val searchAccounts: String
    val sortBy: String
    val sortNewest: String
    val sortLastSeen: String
    val sortWorkouts: String
    val filterAccounts: String
    val filterNeverSeen: String
    val filterNoWorkouts: String
    val filterUnconfirmed: String
    val emailUnconfirmed: String
    val nothingMatches: String
    fun selectRow(name: String): String
    fun selectAllShown(count: Int): String
    val clearSelection: String
    val deleteSelectedEllipsis: String
    fun deleteFeedbackManyTitle(count: Int): String
    fun deleteUsersTitle(count: Int): String
    val deleteUsersBody: String
    fun deleteUsersType(count: Int): String
    fun deleteUsersConfirm(count: Int): String
    fun bulkProgress(done: Int, total: Int): String
    fun bulkFailed(done: Int, failed: Int): String

    // History
    val history: String
    val historyEmpty: String
    val workoutUntitled: String
    val settingsWeightUnit: String
    val unitKilograms: String
    val unitPounds: String
    fun exerciseCount(count: Int): String
    fun durationMinutes(minutes: Int): String
    fun durationHoursMinutes(hours: Int, minutes: Int): String

    // Account and sync
    fun signedInAs(email: String): String
    val signOut: String
    /** Under Sign out: what stays and what goes. */
    val signOutHint: String
    /** The question when another account signs in to a browser holding someone's log (issue #152). */
    val otherAccountTitle: String
    val otherAccountBody: String
    val otherAccountDelete: String
    fun otherAccountAdd(email: String): String
    /** [count] local changes never synced, which deleting loses. */
    fun otherAccountUnsynced(count: Int): String
    val deleteAccount: String
    val deleteAccountTitle: String
    fun deleteAccountBody(server: String): String
    val deleteAccountEmail: String
    val deleteAccountConfirm: String
    val accountDeleted: String
    fun deleteAccountFailure(result: DeleteAccountResult): String
    /** "Sign out other devices…" and its dialog (issue #147). */
    val signOutOthers: String
    val signOutOthersTitle: String
    val signOutOthersBody: String
    val signOutOthersConfirm: String
    /** What it did: [count] other sign-ins revoked, 0 when there were none. */
    fun signedOutOthers(count: Int): String
    fun signOutOthersFailure(result: SignOutOthersResult): String
    /** "Change password…" and its dialog, offered only to an account with a password. */
    val changePassword: String
    val changePasswordTitle: String
    val changePasswordBody: String
    val currentPassword: String
    val newPassword: String
    val changePasswordConfirm: String
    val passwordChanged: String
    fun changePasswordFailure(result: ChangePasswordResult): String
    val syncNow: String
    val syncing: String
    val lastSyncNever: String
    val lastSyncJustNow: String
    fun lastSyncMinutesAgo(minutes: Int): String
    fun lastSyncHoursAgo(hours: Int): String
    fun lastSyncOn(date: String): String
    fun syncFailure(failure: SyncFailure): String
    /** Above Sync now while the account's email is not confirmed. */
    fun confirmEmail(email: String): String
    val confirmResend: String
    fun confirmResult(result: ResendResult): String
}

object English : Strings {
    override val tag = "en"
    override val appName = "Tung"
    override val separator = " · "
    override val loading = "Loading…"
    override val storageUnavailable = "This browser does not let Tung store anything, so it cannot run here. Try another browser, or leave private browsing."

    override val signInIntro = "Sign in to your Tung server to see your training here. It stays in this browser, so it opens without a connection too."
    override val email = "Email"
    override val password = "Password"
    override val server = "Server address"
    override val useAnotherServer = "Use another server"
    override val signIn = "Sign in"
    override val signingIn = "Signing in…"
    override val createAccount = "Create account"
    override val creatingAccount = "Creating account…"
    override val forgotPassword = "Forgot password?"
    override val forgotNeedsEmail = "Enter your email above, then choose Forgot password? again."
    override fun forgotResult(result: ForgotResult, email: String): String = when (result) {
        ForgotResult.SENT -> "If there is an account with $email, we sent it a link to choose a new password. It works for an hour."
        ForgotResult.NOT_OFFERED -> "This server cannot send email, so it cannot reset a password. Ask its owner."
        ForgotResult.RATE_LIMITED -> "Too many attempts. Wait a minute and try again."
        ForgotResult.INVALID_EMAIL -> "The server did not accept that email address. Check it and try again."
        ForgotResult.NETWORK -> "Could not reach the server. Check the address and your connection."
        ForgotResult.FAILED -> "The server had a problem. Try again in a while."
    }
    override val googleHint = "Choose your Google account in the window that opens."
    override val signInWindowHint = "Choose your account in the window that opens."
    override val continueWithApple = "Continue with Apple"
    override val orWithEmail = "Or with email and password"
    override val errorFields = "Enter your email and password."
    override val errorUrl = "Enter the server address, for example https://tung.example.org."
    override val errorUrlHttps = "Use https://. Plain http only works for localhost and addresses on your own network."
    override fun authFailure(failure: AuthFailure): String = when (failure) {
        AuthFailure.INVALID_CREDENTIALS -> "Wrong email or password."
        AuthFailure.ACCOUNT_EXISTS -> "There is already an account with that email. Sign in instead."
        AuthFailure.WEAK_PASSWORD -> "The password needs at least 8 characters."
        AuthFailure.INVALID_REQUEST -> "The server did not accept that email address. Check it and try again."
        AuthFailure.RATE_LIMITED -> "Too many attempts. Wait a minute and try again."
        AuthFailure.NOT_A_SERVER -> "No Tung server answers at that address. Check it and try again."
        AuthFailure.NETWORK -> "Could not reach the server. Check the address and your connection."
        AuthFailure.SERVER -> "The server had a problem. Try again in a while."
        AuthFailure.GOOGLE_REJECTED -> "The server did not accept the Google sign-in. Try again."
        AuthFailure.GOOGLE_EMAIL_UNVERIFIED -> "Google has not verified this account's email address. Use a password, or another Google account."
        AuthFailure.GOOGLE_ACCOUNT_MISMATCH -> "This email belongs to an account linked to another Google account. Sign in with that one or with your password."
        AuthFailure.GOOGLE_NOT_OFFERED -> "This server does not offer Sign in with Google. Use your email and password."
        AuthFailure.GOOGLE_FAILED -> "Google sign-in did not work. Try again, or use your email and password."
        AuthFailure.APPLE_REJECTED -> "The server did not accept the Apple sign-in. Try again."
        AuthFailure.APPLE_EMAIL_UNVERIFIED -> "Apple did not give an email address Tung can use. Use your email and password."
        AuthFailure.APPLE_ACCOUNT_MISMATCH -> "This email belongs to an account linked to another Apple ID. Sign in with that one or with your password."
        AuthFailure.APPLE_NOT_OFFERED -> "This server does not offer Sign in with Apple. Use your email and password."
        AuthFailure.APPLE_FAILED -> "Apple sign-in did not work. Try again, or use your email and password."
    }

    override val home = "Home"
    override val thisWeek = "Last 7 days"
    override fun weekWorkouts(count: Int): String = if (count == 1) "1 workout" else "$count workouts"
    override fun weekSets(count: Int): String = if (count == 1) "1 set" else "$count sets"
    override val weekNone = "No workout in the last 7 days"
    override fun weekLast(volume: String, unit: String): String = "The 7 days before $volume $unit"
    override val weekBest = "Best of the last 12 weeks"
    override fun weekDaysDescription(days: String): String = "Volume per day, last 7 days: $days"
    override val weekDaysNone = "nothing yet"
    override fun inProgressFor(duration: String): String = "In progress for $duration"
    override val inProgressHint = "Continue here, or on your phone or watch."
    override val routines = "Routines"
    override val routinesEmpty = "Routines you make on your phone show up here."
    override val recent = "Recent workouts"
    override val homeEmpty = "No workouts yet. Finished workouts show up here."
    override val showAll = "Show all"
    override val startWorkout = "Start workout"
    override val start = "Start"
    override val resumeWorkout = "Resume workout"
    override val noWorkout = "No workout in progress."
    override val addExercise = "Add exercise"
    override val addSet = "+ Set"
    override fun last(sets: String): String = "Last: $sets"
    override val finish = "Finish"
    override val discard = "Discard workout"
    override val finishTitle = "Finish the workout?"
    override fun finishDropsOpen(count: Int): String =
        if (count == 1) "1 set that is not ticked will be removed." else "$count sets that are not ticked will be removed."
    override val finishAllLogged = "Every set is logged."
    override val finishNothingLogged = "No set is logged, so the workout is not saved."
    override val keepTraining = "Keep training"
    override val discardTitle = "Discard this workout?"
    override val discardBody = "The sets you logged are deleted."
    override val searchExercises = "Search exercises"
    override val noMatches = "No exercise matches."
    override val close = "Close"
    override val emptyWorkout = "Add an exercise to start."
    override fun setDone(number: Int): String = "Set $number done"
    override fun removeExercise(name: String): String = "Remove $name"
    override val weight = "Weight"
    override val reps = "Reps"
    override val done = "Done"
    override val applyToOpenSets = "Apply to all sets not ticked"
    override val less = "Less"
    override val more = "More"
    override fun logSet(name: String, values: String): String = "Log set · $name · $values"
    override fun addSetSticky(name: String, values: String): String = "Add set · $name · $values"
    override val rest = "Rest"
    override val skip = "Skip"
    override val plusThirty = "+30 s"
    override fun makeCurrent(number: Int): String = "Make set $number the current set"
    override val currentSet = "Current set"
    override fun removeExerciseTitle(name: String, logged: Int): String =
        if (logged == 1) "Remove $name and its logged set?" else "Remove $name and its $logged logged sets?"
    override val remove = "Remove"
    override val duration = "Duration"
    override val setsLabel = "Sets"
    override fun volumeLabel(unit: String) = "Volume, $unit"
    override fun bestSetLine(sets: Int, volume: String, e1rm: String?, unit: String): String =
        (if (sets == 1) "1 set" else "$sets sets") + " · $volume $unit" + (e1rm?.let { " · Est. 1RM $it $unit" } ?: "")
    override fun heartRate(avg: Int, max: Int?): String = if (max != null) "Heart rate $avg avg · $max max" else "Heart rate $avg"
    override fun calories(kcal: Int): String = "$kcal kcal"
    override val saveAsRoutine = "Save as routine"
    override val routineName = "Name"
    override val save = "Save"
    override val cancel = "Cancel"
    override fun savedAsRoutine(name: String): String = "Saved as $name"
    override val saveAsNewRoutine = "Save as new routine"
    override fun updateRoutine(name: String): String = "Update “$name”"
    override fun updateRoutineTitle(name: String): String = "Update “$name”?"
    override val updateRoutineBody = "The routine gets this workout's exercises in this order, with one target set per logged set and the reps you did most often as target reps. Exercises you skipped are removed from it."
    override val update = "Update"
    override fun routineUpdated(name: String): String = "Updated $name"
    override fun routineUpdateFailed(name: String): String = "Could not update $name. It may have been deleted on another device."
    override val deleteWorkout = "Delete workout"
    override val deleteWorkoutTitle = "Delete workout?"
    override val deleteWorkoutBody = "The workout and all its sets will be deleted. This cannot be undone."
    override val delete = "Delete"
    override val notFound = "This workout is not here. It may have been deleted on another device."
    override val logPastWorkout = "Log past workout"
    override val logWorkout = "Log workout"
    override val pastBusy = "Finish the workout in progress first."
    override val openWorkout = "Open workout"
    override val changeDateTime = "Change date and time"
    override val date = "Date"
    override val startTime = "Start"
    override val durationShorter = "15 minutes shorter"
    override val durationLonger = "15 minutes longer"
    override fun startedAt(when_: String): String = "Started $when_"
    override val paused = "Paused"
    override fun pausedAt(clock: String): String = "Paused at $clock: no input for an hour. Log a set to go on."
    override fun timeChangeRefused(reasons: List<String>): String = when {
        reasons.any { it.endsWith("is in the future") } -> "That time is in the future."
        reasons.any { it.startsWith("a workout lasts at most") } -> "A workout can last at most 24 hours."
        else -> "The date and time could not be changed."
    }
    override val newRoutine = "+ New routine"
    override val newRoutineTitle = "New routine"
    override val routinesAllEmpty = "No routines. Create one with + New routine, or save a finished workout as a routine from its page."
    override val rename = "Rename"
    override val renameRoutine = "Rename routine"
    override val deleteRoutine = "Delete routine"
    override val deleteRoutineTitle = "Delete routine?"
    override val deleteRoutineBody = "The routine will be deleted. Workouts you did from it stay in your history."
    override val addRoutineExercise = "+ Exercise"
    override val routineEmptyHint = "Add exercises with + Exercise"
    override val setsShort = "sets"
    override fun targetReps(reps: Int?): String = when (reps) {
        null -> "No target reps"
        1 -> "1 rep per set"
        else -> "$reps reps per set"
    }
    override fun targetRepsTitle(name: String): String = "Target reps · $name"
    override val clearTargetReps = "Clear target reps"
    override val moveUp = "Move up"
    override val moveDown = "Move down"
    override fun fewerSets(name: String): String = "Fewer sets of $name"
    override fun moreSets(name: String): String = "More sets of $name"
    override val lastUsedNever = "Never"
    override val progress = "Progress"
    override val last12Weeks = "Last 12 weeks"
    override fun streak(weeks: Int): String = if (weeks == 1) "1-week streak" else "$weeks-week streak"
    override val exercises = "Exercises"
    override val recentRecords = "Recent records"
    override val records = "Records"
    override val lastSessions = "Last sessions"
    override val progressEmpty = "Finish a workout to see your progress."
    override val chartEmpty = "Log this exercise in two workouts to see a chart."
    override fun metricLabel(metric: io.github.kanylbullen.tung.core.progress.ProgressMetric): String = when (metric) {
        io.github.kanylbullen.tung.core.progress.ProgressMetric.E1RM -> "Est. 1RM"
        io.github.kanylbullen.tung.core.progress.ProgressMetric.TOP_SET -> "Top set"
        io.github.kanylbullen.tung.core.progress.ProgressMetric.VOLUME -> "Session volume"
        io.github.kanylbullen.tung.core.progress.ProgressMetric.WEEKLY_VOLUME -> "Weekly volume"
    }
    override fun rangeShort(range: io.github.kanylbullen.tung.core.progress.ProgressRange): String = when (range) {
        io.github.kanylbullen.tung.core.progress.ProgressRange.THREE_MONTHS -> "3M"
        io.github.kanylbullen.tung.core.progress.ProgressRange.ONE_YEAR -> "1Y"
        io.github.kanylbullen.tung.core.progress.ProgressRange.ALL -> "All"
    }
    override fun rangeLong(range: io.github.kanylbullen.tung.core.progress.ProgressRange): String = when (range) {
        io.github.kanylbullen.tung.core.progress.ProgressRange.THREE_MONTHS -> "3 months"
        io.github.kanylbullen.tung.core.progress.ProgressRange.ONE_YEAR -> "12 months"
        io.github.kanylbullen.tung.core.progress.ProgressRange.ALL -> "all time"
    }
    override fun recordLabel(kind: io.github.kanylbullen.tung.core.progress.RecordKind): String = when (kind) {
        io.github.kanylbullen.tung.core.progress.RecordKind.HEAVIEST_WEIGHT -> "Heaviest weight"
        io.github.kanylbullen.tung.core.progress.RecordKind.BEST_E1RM -> "Best est. 1RM"
        io.github.kanylbullen.tung.core.progress.RecordKind.MOST_REPS -> "Most reps"
        io.github.kanylbullen.tung.core.progress.RecordKind.BEST_SESSION_VOLUME -> "Best session volume"
    }
    override fun changeIn(change: String, range: String): String = "$change in $range"
    override fun noChangeIn(range: String): String = "No change in $range"
    override fun sessionsIn(count: Int, range: String): String = if (count == 1) "1 session in $range" else "$count sessions in $range"
    override fun chartSummary(metric: String, range: String, from: String, to: String, unit: String): String = "$metric, $range: from $from to $to $unit"

    override val summaryTitle = "Workout done"
    override val newRecord = "New record"
    override val musclesWorked = "Muscles worked"
    override fun routineMuscles(muscles: String) = "Muscles: $muscles"
    override fun musclesWorkedDescription(muscles: String) = "Muscles worked: $muscles"
    override fun muscleName(muscle: Muscle): String = when (muscle) {
        Muscle.CHEST -> "chest"
        Muscle.LATS -> "lats"
        Muscle.UPPER_BACK -> "upper back"
        Muscle.LOWER_BACK -> "lower back"
        Muscle.TRAPS -> "traps"
        Muscle.FRONT_DELTS -> "front delts"
        Muscle.SIDE_DELTS -> "side delts"
        Muscle.REAR_DELTS -> "rear delts"
        Muscle.BICEPS -> "biceps"
        Muscle.TRICEPS -> "triceps"
        Muscle.FOREARMS -> "forearms"
        Muscle.QUADS -> "quads"
        Muscle.HAMSTRINGS -> "hamstrings"
        Muscle.GLUTES -> "glutes"
        Muscle.CALVES -> "calves"
        Muscle.ADDUCTORS -> "adductors"
        Muscle.ABDUCTORS -> "abductors"
        Muscle.ABS -> "abs"
        Muscle.OBLIQUES -> "obliques"
        Muscle.HIP_FLEXORS -> "hip flexors"
        Muscle.NECK -> "neck"
    }
    override fun uncountedSets(count: Int) =
        if (count == 1) "1 set of a custom exercise is not counted: custom exercises have no muscles"
        else "$count sets of custom exercises are not counted: custom exercises have no muscles"

    override val all = "All"
    override fun groupLabel(group: MuscleGroup): String = when (group) {
        MuscleGroup.CHEST -> "Chest"
        MuscleGroup.BACK -> "Back"
        MuscleGroup.SHOULDERS -> "Shoulders"
        MuscleGroup.BICEPS -> "Biceps"
        MuscleGroup.TRICEPS -> "Triceps"
        MuscleGroup.LEGS -> "Legs"
        MuscleGroup.GLUTES -> "Glutes"
        MuscleGroup.CORE -> "Core"
        MuscleGroup.FULLBODY -> "Full body"
    }
    override val custom = "Custom"
    override fun equipmentFilter(count: Int?) = "Equipment: " + (count?.toString() ?: "All")
    override val addToRoutine = "Add to routine"
    override val addToWorkout = "Add to workout"
    override val chooseRoutine = "Add to which routine?"
    override val noRoutinesYet = "No routines yet. Create one in the Routines tab with “+ New routine”, or save a finished workout as one."
    override fun addedToRoutine(name: String) = "Added to $name"
    override val notLogged = "Not logged yet."
    override fun lastTime(date: String) = "Last time, $date"
    override fun bestSetLabel(unit: String) = "Best set, $unit"
    override fun inWorkouts(count: Int) = if (count == 1) "In 1 workout" else "In $count workouts"
    override val howTo = "How to do it"
    override val primary = "Primary"
    override val secondary = "Secondary"
    override fun mapDescription(primary: String, secondary: String?) =
        if (secondary == null) "Muscles worked. Primary: $primary." else "Muscles worked. Primary: $primary. Secondary: $secondary."
    override val exerciseNotFound = "This exercise no longer exists."

    override val programs = "Programs"
    override val programsHint = "Routines on fixed weekdays or in rotation"
    override fun programsActive(name: String) = "Active: $name"
    override val programsEmpty = "No programs. A program puts your routines on fixed weekdays or in a rotation, and Home shows the one for today."
    override val newProgram = "New program"
    override val create = "Create"
    override val modeFixed = "Fixed days"
    override val modeFixedHint = "Each routine on the weekdays you pick"
    override val modeRotating = "Rotating"
    override val modeRotatingHint = "Day 1, 2, 3 in order, whatever the date"
    override val mode = "Mode"
    override val active = "Active"
    override val activate = "Activate"
    override val deactivate = "Deactivate"
    override fun dayCount(count: Int) = if (count == 1) "1 day" else "$count days"
    override fun dayOf(number: Int, count: Int) = "Day $number of $count"
    override val noWeekdays = "No weekdays"
    override val programDaysEmpty = "No days yet. Add your routines in the order you train them."
    override val addDay = "Add day"
    override val chooseRoutineForDay = "Choose a routine"
    override val removeDay = "Remove day"
    override val renameProgram = "Rename program"
    override val deleteProgram = "Delete program"
    override val deleteProgramTitle = "Delete program?"
    override val deleteProgramBody = "The program will be deleted. Its routines, and the workouts you did from it, are kept."
    override val programNotFound = "This program no longer exists."
    override fun todayFixed(routine: String) = "Today: $routine"
    override val restDay = "Rest day"
    override val chooseAnother = "Choose another"
    override val chooseDay = "Choose a day"
    override val dayGone = "That day is no longer in the program."

    override val select = "Select"
    override val selectAll = "Select all"
    override val leaveSelection = "Leave selection"
    override fun selectedCount(count: Int) = "$count selected"
    override val deleteSelected = "Delete selected routines"
    override fun deleteManyTitle(count: Int) = if (count == 1) "Delete 1 routine?" else "Delete $count routines?"
    override val deleteManyBody = "Your workout history is kept."
    override fun deleteManyDays(count: Int) =
        if (count == 1) "1 program day that uses them goes too." else "$count program days that use them go too."
    override val createExercise = "Create exercise"
    override val muscleGroup = "Muscle group"
    override val equipment = "Equipment"

    override val data = "Data"
    override val importJefit = "Import from Jefit"
    override val importJefitHint = "Export your data on jefit.com (My Jefit → Settings → Data Controls → Export Data), then choose the CSV file here."
    override val importReading = "Reading the file…"
    override val importNotRecognised = "This is not a Jefit export. Choose the CSV file from Jefit's Export Data."
    override val importUnreadable = "The file could not be read. Choose it again."
    override val importEmpty = "The file has no workouts or routines to import."
    override fun importCounts(workouts: Int, sets: Int, routines: Int) = listOf(
        if (workouts == 1) "1 workout" else "$workouts workouts",
        if (sets == 1) "1 set" else "$sets sets",
        if (routines == 1) "1 routine" else "$routines routines",
    ).joinToString(" · ")
    override val reviewTitle = "Exercises to check"
    override val reviewHint = "These names have no exact match in Tung. Choose an exercise, create one with the Jefit name, or skip it."
    override val choose = "Choose"
    override val createChoice = "Create"
    override fun decidedCount(decided: Int, total: Int) = "$decided of $total decided"
    override fun decidedUse(name: String) = "✓ $name"
    override fun decidedCreate(name: String) = "✓ Create “$name”"
    override val decidedSkip = "✓ Skipped"
    override val change = "Change"
    override fun usedInWorkouts(count: Int) = if (count == 1) "In 1 workout" else "In $count workouts"
    override val onlyInRoutines = "Only in routines"
    override val createRemaining = "Create all remaining"
    override val skipRemaining = "Skip all remaining"
    override fun setTypeNote(type: String, count: Int) = when (type) {
        "warm-up" -> if (count == 1) "1 warm-up set imported as a normal set" else "$count warm-up sets imported as normal sets"
        "drop" -> if (count == 1) "1 drop set imported as a normal set" else "$count drop sets imported as normal sets"
        "failure" -> if (count == 1) "1 failure set imported as a normal set" else "$count failure sets imported as normal sets"
        else -> if (count == 1) "1 $type set imported as a normal set" else "$count $type sets imported as normal sets"
    }
    override val skippedTitle = "Not imported"
    override fun skipReason(reason: SkipReason, count: Int): String {
        val (one, many) = when (reason) {
            SkipReason.SESSION_WITHOUT_EXERCISES -> "session without exercises" to "sessions without exercises"
            SkipReason.SESSION_WITHOUT_TIME -> "session without a time" to "sessions without a time"
            SkipReason.CARDIO -> "cardio exercise" to "cardio exercises"
            SkipReason.CARDIO_LOG -> "cardio log entry" to "cardio log entries"
            SkipReason.LOG_WITHOUT_SETS -> "exercise without logged sets" to "exercises without logged sets"
            SkipReason.SET_WITHOUT_REPS -> "set without reps" to "sets without reps"
            SkipReason.SET_UNREADABLE -> "set that could not be read" to "sets that could not be read"
            SkipReason.SET_WITHOUT_LOG -> "set without its exercise" to "sets without their exercise"
            SkipReason.STRAY_HEADER -> "repeated header row" to "repeated header rows"
            SkipReason.ROUTINE_WITHOUT_EXERCISES -> "routine day without exercises" to "routine days without exercises"
            SkipReason.DUPLICATE_ROUTINE -> "duplicate routine day" to "duplicate routine days"
        }
        return "$count " + if (count == 1) one else many
    }
    override val importAction = "Import"
    override val decideFirst = "Decide on each exercise above to import."
    override val importing = "Importing…"
    override val importDoneTitle = "Import finished"
    override fun importDoneAdded(what: String) = "Added $what"
    override fun importDoneAlready(count: Int) =
        if (count == 1) "1 workout was already here and was left as it is" else "$count workouts were already here and were left as they are"
    override val undoImport = "Undo import"
    override fun importUndone(count: Int) = if (count == 1) "Import undone: 1 workout removed" else "Import undone: $count workouts removed"
    override fun lastImport(workouts: Int, date: String) = if (workouts == 1) "Last import: 1 workout, $date" else "Last import: $workouts workouts, $date"
    override val undoLastImport = "Undo last import"
    override fun undoImportTitle(count: Int) = if (count == 1) "Remove 1 imported workout?" else "Remove $count imported workouts?"
    override val undoImportBody = "Workouts you logged in Tung are kept."
    override fun deleteImportRoutines(count: Int) = "Delete routines from the last import ($count)"
    override val deleteImportRoutinesBody = "The import's workouts are kept."

    override val assistant = "Assistant"
    override val aiEntryHint = "A program, today's workout or where you are stuck, from a model with your own key"
    override val aiIntro = "Each button sends your training history, routines and programs to the provider set up in Settings, with your own key, and only when you tap it. Never your email, name or device."
    override val askProgram = "Suggest a program"
    override val askNext = "Next workout"
    override val askPlateaus = "Where have I got stuck"
    override val aiNotConfigured = "Set up the assistant first: a provider, a model and your key, in Settings."
    override val openSettings = "Open settings"
    override val aiAsking = "Waiting for the answer…"
    override val showWhatIsSent = "Show what is sent"
    override val payloadTitle = "What is sent"
    override val send = "Send"
    override val setFromLastTime = "as last time"
    override val programDefaultName = "Suggested program"
    override val saveProgram = "Save program"
    override val saveProgramHint = "Saves the routines, and a rotating program with them in this order. Activate it under Programs."
    override val startThisWorkout = "Start this workout"
    override val saveFailed = "Could not save the suggestion. Try again."
    override val plateausNone = "No plateaus found: what you train regularly is still moving."
    override val aiSettingsIntro = "Use your own key with an OpenAI-compatible API (OpenAI, Ollama, LM Studio and others) or with Anthropic. Calls go straight from this browser to the provider, only when you tap; Tung's server never sees the key."
    override val providerOpenAi = "OpenAI-compatible"
    override val providerOpenAiHint = "OpenAI, or a local server such as Ollama"
    override val providerAnthropic = "Anthropic"
    override val providerAnthropicHint = "The Claude models"
    override val baseUrl = "Base URL"
    override val baseUrlHint = "Empty for the provider's own. http only on your own network."
    override val model = "Model"
    override val modelHint = "The model's name at your provider"
    override val apiKey = "API key"
    override val apiKeyHint = "Kept in this browser only. Anyone who can use this browser profile can read it, so do not save it on a shared computer. A local server may need none."
    override val keySaved = "A key is saved. Type a new one to replace it."
    override val removeKey = "Remove key"
    override val keyRemoved = "The key is removed."
    override val keyDropped = "Saved. The key was removed because the provider or address changed: type the key for the new one."
    override val jsonMode = "Ask for JSON mode"
    override val jsonModeHint = "Turn off if your server refuses response_format."
    override val test = "Test"
    override val testing = "Testing…"
    override val saved = "Saved."
    override val testOk = "The provider answered. The assistant is ready."
    override val errorAiUrl = "Enter a base URL such as https://api.openai.com/v1, or leave it empty."
    override val errorAiUrlHttps = "Use https://. Plain http only works for localhost and addresses on your own network."
    override val errorModel = "Enter the model's name."
    override fun payloadIntro(host: String) = "This is the request exactly as it goes to $host. Your key goes in a header and is not shown."
    override fun aiDropped(count: Int) = if (count == 1) "1 suggestion could not be used and was left out." else "$count suggestions could not be used and were left out."
    override fun targetSets(count: Int) = if (count == 1) "1 set" else "$count sets"
    override fun plateauSince(date: String) = "Since $date"
    override fun providerSays(message: String) = "The provider says: $message"

    override val voiceMic = "Say weight and reps"
    override val voiceStop = "Stop listening"
    override val voiceListening = "Listening…"
    override fun voiceValues(weight: String, reps: Int) = "$weight × $reps"
    override fun voiceLogged(weight: String, reps: Int) = "$weight × $reps logged"
    override fun voiceNext(name: String, set: Int) = "Next: $name, set $set"
    override fun voiceSetAdded(name: String) = "Set added to $name"
    override val voiceRest = "Rest started"
    override fun voiceRestOff(name: String) = "The rest timer is off for $name"
    override val voiceNoSet = "There is no set to log"
    override val voiceNoPrevious = "There is no earlier set to copy"
    override val voiceNoNext = "There is no other set to move to"
    override fun voiceNotUnderstood(text: String) = "Didn't catch that: '$text'"
    override val voiceHeardNothing = "Didn't hear anything"
    override val voicePermission = "Tung needs the microphone to hear you. Allow it for this site in the browser."
    override val voiceNetwork = "Speech recognition in this browser needs a network"
    override val voiceFailed = "Speech recognition failed. Try again."
    override val askAssistant = "Ask the assistant"
    override fun aiFailure(failure: AiFailure): String = when (failure) {
        AiFailure.NOT_CONFIGURED -> aiNotConfigured
        AiFailure.NETWORK -> "Could not reach the provider. Check the address and your connection; a local server must allow this page's origin."
        AiFailure.UNAUTHORIZED -> "The provider refused the key. Check it in Settings."
        AiFailure.NOT_FOUND -> "Nothing answers at that address, or the model does not exist. Check both in Settings."
        AiFailure.RATE_LIMITED -> "The provider's limit is reached. Wait a while, or check your quota."
        AiFailure.REJECTED -> "The provider refused the request."
        AiFailure.SERVER -> "The provider had a problem. Try again in a while."
        AiFailure.NO_ANSWER -> "The provider answered with nothing. Try again."
        AiFailure.OUT_OF_ROOM -> "The model ran out of room before answering. Try again, or use a model that thinks less."
        AiFailure.DECLINED -> "The model declined this request."
        AiFailure.UNREADABLE -> "The answer was not in the form Tung asked for. Try again, or use a stronger model."
        AiFailure.NOTHING_USABLE -> "The answer named no exercise Tung knows, so there is nothing to show. Try again."
    }
    override fun weeksSummary(volumes: String): String = "Volume per week, oldest first: $volumes"
    override val settings = "Settings"
    override val training = "Training"
    override val defaultRest = "Default rest"
    override val restOff = "Off"
    override val myEquipment = "My equipment"
    override val equipmentHint = "The exercise picker shows what you can do with these."
    override val everything = "Everything"
    override val bodyweightOnly = "Bodyweight only"
    override fun equipmentLabel(kind: io.github.kanylbullen.tung.core.Equipment): String = when (kind) {
        io.github.kanylbullen.tung.core.Equipment.BARBELL -> "Barbell"
        io.github.kanylbullen.tung.core.Equipment.EZ_BAR -> "EZ bar"
        io.github.kanylbullen.tung.core.Equipment.DUMBBELL -> "Dumbbells"
        io.github.kanylbullen.tung.core.Equipment.KETTLEBELL -> "Kettlebell"
        io.github.kanylbullen.tung.core.Equipment.MACHINE -> "Machine"
        io.github.kanylbullen.tung.core.Equipment.CABLE -> "Cable"
        io.github.kanylbullen.tung.core.Equipment.BAND -> "Band"
        io.github.kanylbullen.tung.core.Equipment.BODYWEIGHT -> "Bodyweight"
        io.github.kanylbullen.tung.core.Equipment.MEDICINE_BALL -> "Medicine ball"
        io.github.kanylbullen.tung.core.Equipment.EXERCISE_BALL -> "Exercise ball"
        io.github.kanylbullen.tung.core.Equipment.OTHER -> "Other"
    }
    override val account = "Account"
    override val about = "About"
    override val version = "Version"
    override val licenceText = "Free software under the GNU AGPL-3.0."
    override val sourceCode = "Source code"
    override val catalogueText = "Open data: Tung's own exercise catalogue is CC0 1.0."
    override val privacy = "Privacy"

    override val serverAdmin = "Server admin"
    override val serverAdminHint = "Every account on this server"
    override fun accountCount(count: Int): String = if (count == 1) "1 account" else "$count accounts"
    override fun accountsShown(shown: Int, total: Int): String = "The newest $shown of $total."
    override fun joined(date: String): String = "Joined $date"
    override val signInGoogle = "Google"
    override val signInApple = "Apple"
    override val signInPassword = "Password"
    override val adminBadge = "Admin"
    override fun lastSeen(date: String): String = "Last seen $date"
    override val neverSeen = "Never seen since signing up"
    override fun lastWorkout(date: String): String = "latest $date"
    override val testerSignups = "Test sign-ups"
    override val testerSignupsHint = "Addresses signed up for an Android test on Google Play. Add them to the testers' list in the Play Console, then remove them here."
    override val testersEmpty = "No one is waiting for an invitation."
    override val copyAddresses = "Copy addresses"
    override val copyPlayAddresses = "Copy every address for Play"
    override val playAddressesHint = "The sign-ups and every account, each once, for the Play Console's tester list. An account made with a password may not be a Google address."
    override val copied = "Copied"
    override fun removeTester(email: String): String = "Remove $email"
    override val removeTesterBody = "Do it once the address is invited in the Play Console."
    override val deleteUser = "Delete…"
    override fun deleteUserTitle(email: String): String = "Delete $email?"
    override val deleteUserBody = "The account and everything in it go: workouts, routines, programs, devices, tokens and feedback. This cannot be undone."
    override val deleteUserEmail = "Type the account's email to confirm"
    override val deleteUserConfirm = "Delete account"
    override fun deleteUserFailure(result: AdminDeleteResult): String = when (result) {
        AdminDeleteResult.EMAIL_MISMATCH -> "That is not the account's email."
        AdminDeleteResult.ADMIN_ACCOUNT -> "An admin's account cannot be deleted here."
        AdminDeleteResult.SESSION_REQUIRED -> "Sign in again to delete accounts."
        AdminDeleteResult.NOT_ADMIN -> adminNotAdmin
        AdminDeleteResult.GONE -> "The account is already gone."
        else -> adminFailed
    }
    override val adminFailed = "Could not reach the server. Check your connection and try again."
    override val adminNotAdmin = "This account is not an admin of the server."
    override val tryAgain = "Try again"

    override val sendFeedback = "Send feedback"
    override val sendFeedbackHint = "Report a bug or suggest a feature"
    override val feedbackBug = "Bug"
    override val feedbackIdea = "Idea"
    override val feedbackMessageLabel = "What happened, or what would you like?"
    override val feedbackScreenshotsHint = "Paste screenshots with Ctrl+V, or add them. At most 3."
    override val feedbackScreenshotNotice = "A screenshot shows whatever was on your screen. Look it over before you send it."
    override val addScreenshot = "Add screenshot"
    override fun screenshotAlt(number: Int): String = "Screenshot $number"
    override fun removeScreenshot(number: Int): String = "Remove screenshot $number"
    override fun openScreenshot(number: Int): String = "Open screenshot $number"
    override fun showScreenshots(count: Int): String = if (count == 1) "Show screenshot" else "Show $count screenshots"
    override val sending = "Sending…"
    override val feedbackSent = "Thanks. Your feedback has reached us."
    override val feedbackTooLarge = "The screenshots are too large. Remove one and try again."
    override val feedbackTooManyToday = "That is a lot of feedback for one day. Try again tomorrow."
    override val feedbackUnreadable = "That file could not be read as an image."
    override val feedbackFailed = "Could not send it. Check your connection and try again."
    override val feedbackSignedOut = "Your session has ended. Sign in again to send feedback."
    override fun feedbackHeading(open: Int): String = if (open == 0) "Feedback" else "Feedback ($open open)"
    override val feedbackEmpty = "No feedback yet."
    override val markResolved = "Mark resolved"
    override val reopen = "Reopen"
    override val resolved = "Resolved"
    override val deleteFeedbackTitle = "Delete this feedback?"
    override val deleteFeedbackBody = "Its screenshots are deleted too."
    override fun platformName(platform: String): String = when (platform) {
        "android" -> "Android"
        "wear" -> "Wear OS"
        "web" -> "Web"
        "ios" -> "iPhone"
        else -> platform
    }
    // Server admin's tabs, filters and bulk actions
    override val adminTabs = "Server admin sections"
    override fun adminTabFeedback(open: Int): String = if (open == 0) "Feedback" else "Feedback ($open)"
    override fun adminTabUsers(count: Int): String = "Accounts ($count)"
    override val filterOpen = "Open"
    override val filterResolved = "Resolved"
    override val filterAll = "All"
    override val filterAllKinds = "Bugs and ideas"
    override val filterBugs = "Bugs"
    override val filterIdeas = "Ideas"
    override val searchFeedback = "Search text or email"
    override val searchAccounts = "Search by email"
    override val sortBy = "Sort"
    override val sortNewest = "Newest"
    override val sortLastSeen = "Last seen"
    override val sortWorkouts = "Most workouts"
    override val filterAccounts = "Show"
    override val filterNeverSeen = "Never seen"
    override val filterNoWorkouts = "No workouts"
    override val filterUnconfirmed = "Email not confirmed"
    override val emailUnconfirmed = "Email not confirmed"
    override val nothingMatches = "Nothing matches."
    override fun selectRow(name: String): String = "Select $name"
    override fun selectAllShown(count: Int): String = "Select all ($count)"
    override val clearSelection = "Clear"
    override val deleteSelectedEllipsis = "Delete…"
    override fun deleteFeedbackManyTitle(count: Int): String = if (count == 1) "Delete 1 feedback?" else "Delete $count feedback?"
    override fun deleteUsersTitle(count: Int): String = if (count == 1) "Delete 1 account?" else "Delete $count accounts?"
    override val deleteUsersBody = "Each account goes with everything in it: workouts, routines, sessions and feedback. This cannot be undone. Admin accounts are never deleted."
    override fun deleteUsersType(count: Int): String = "Type $count to confirm"
    override fun deleteUsersConfirm(count: Int): String = if (count == 1) "Delete 1 account" else "Delete $count accounts"
    override fun bulkProgress(done: Int, total: Int): String = "Working… $done of $total"
    override fun bulkFailed(done: Int, failed: Int): String = "$done done, $failed could not be. Try those again."
    override val history = "History"
    override val historyEmpty = "Finished workouts show up here."
    override val workoutUntitled = "Workout"
    override val settingsWeightUnit = "Weight unit"
    override val unitKilograms = "Kilograms"
    override val unitPounds = "Pounds"
    override fun exerciseCount(count: Int): String = if (count == 1) "1 exercise" else "$count exercises"
    override fun durationMinutes(minutes: Int): String = "$minutes min"
    override fun durationHoursMinutes(hours: Int, minutes: Int): String = "$hours h $minutes min"

    override fun signedInAs(email: String): String = "Signed in as $email"
    override val signOut = "Sign out"
    override val signOutHint = "Signing out keeps your training in this browser and forgets the assistant's API key."
    override val otherAccountTitle = "This device has workouts from another account"
    override val otherAccountBody =
        "The workouts, routines and programs in this browser were logged with another account. Nothing syncs until you choose. " +
            "Deleting them removes them from this browser; what was synced stays in the account it was synced to."
    override val otherAccountDelete = "Delete them"
    override fun otherAccountAdd(email: String): String = "Add them to $email"
    override fun otherAccountUnsynced(count: Int): String =
        if (count == 1) "1 change in this browser was never synced. Deleting them loses it."
        else "$count changes in this browser were never synced. Deleting them loses them."
    override val deleteAccount = "Delete account…"
    override val deleteAccountTitle = "Delete your account?"
    override fun deleteAccountBody(server: String): String =
        "This deletes your account on $server and everything stored there: workouts, routines, programs and feedback. " +
            "The workouts in this browser are kept. It cannot be undone."
    override val deleteAccountEmail = "Type your email to confirm"
    override val deleteAccountConfirm = "Delete account"
    override val accountDeleted = "Your account is deleted. The workouts in this browser are kept."
    override fun deleteAccountFailure(result: DeleteAccountResult): String = when (result) {
        DeleteAccountResult.EMAIL_MISMATCH -> "That is not this account's email."
        DeleteAccountResult.NOT_ALLOWED -> "This sign-in cannot delete the account. Sign out, sign in again and try once more."
        DeleteAccountResult.NOT_A_SERVER -> "This server cannot delete accounts yet. Ask whoever runs it."
        DeleteAccountResult.NETWORK -> "Could not reach the server. Check your connection."
        DeleteAccountResult.DELETED, DeleteAccountResult.SIGNED_OUT, DeleteAccountResult.SERVER -> "The server had a problem. Try again in a while."
    }
    override val signOutOthers = "Sign out other devices…"
    override val signOutOthersTitle = "Sign out every other device?"
    override val signOutOthersBody =
        "Other phones, watches, the web and connected assistants will have to sign in again. This browser stays signed in."
    override val signOutOthersConfirm = "Sign out other devices"
    override fun signedOutOthers(count: Int): String = when (count) {
        0 -> "No other devices were signed in."
        1 -> "Signed out 1 other device."
        else -> "Signed out $count other devices."
    }
    override fun signOutOthersFailure(result: SignOutOthersResult): String = when (result) {
        SignOutOthersResult.NotAServer -> "This server cannot do that yet. Ask whoever runs it."
        SignOutOthersResult.RateLimited -> "Too many attempts. Wait a minute and try again."
        SignOutOthersResult.Network -> "Could not reach the server. Check your connection."
        is SignOutOthersResult.Done, SignOutOthersResult.SignedOut, SignOutOthersResult.Server -> "The server had a problem. Try again in a while."
    }
    override val changePassword = "Change password…"
    override val changePasswordTitle = "Change your password"
    override val changePasswordBody = "Every other device is signed out. This browser stays signed in."
    override val currentPassword = "Current password"
    override val newPassword = "New password"
    override val changePasswordConfirm = "Change password"
    override val passwordChanged = "Password changed. Other devices are signed out."
    override fun changePasswordFailure(result: ChangePasswordResult): String = when (result) {
        ChangePasswordResult.WRONG_PASSWORD -> "That is not your current password."
        ChangePasswordResult.WEAK_PASSWORD -> "The password needs at least 8 characters."
        ChangePasswordResult.NO_PASSWORD -> "This account signs in with Google or Apple and has no password."
        ChangePasswordResult.RATE_LIMITED -> "Too many attempts. Wait a minute and try again."
        ChangePasswordResult.NOT_A_SERVER -> "This server cannot do that yet. Ask whoever runs it."
        ChangePasswordResult.NETWORK -> "Could not reach the server. Check your connection."
        ChangePasswordResult.CHANGED, ChangePasswordResult.SIGNED_OUT, ChangePasswordResult.SERVER -> "The server had a problem. Try again in a while."
    }
    override val syncNow = "Sync now"
    override val syncing = "Syncing…"
    override val lastSyncNever = "Last sync: never"
    override val lastSyncJustNow = "Last sync just now"
    override fun lastSyncMinutesAgo(minutes: Int): String = "Last sync $minutes min ago"
    override fun lastSyncHoursAgo(hours: Int): String = "Last sync $hours h ago"
    override fun lastSyncOn(date: String): String = "Last sync $date"
    override fun syncFailure(failure: SyncFailure): String = when (failure) {
        SyncFailure.NETWORK -> "The last sync could not reach the server. It tries again when you are online."
        SyncFailure.SERVER -> "The server had a problem with the last sync. Sync tries again later."
        SyncFailure.SIGNED_OUT -> "The server signed you out. Sign in again to keep syncing."
        SyncFailure.REJECTED -> "The server refused the last sync. Check that the app and the server are up to date."
        SyncFailure.EMAIL_NOT_VERIFIED -> "Not synced yet: your email is not confirmed."
        SyncFailure.E2EE_REQUIRED -> "This account is encrypted. Enter the recovery key to sync."
        SyncFailure.E2EE_WRONG_KEY -> "The encryption key changed. Enter the new recovery key to sync."
        SyncFailure.E2EE_MIGRATING -> "Encryption is being changed. Sync tries again later."
        SyncFailure.E2EE_INVALID -> "The encrypted sync data could not be read. Check that the app and the server are up to date."
    }
    override fun confirmEmail(email: String): String = "Confirm your email to start syncing: open the link we sent to $email, then choose Sync now."
    override val confirmResend = "Send the link again"
    override fun confirmResult(result: ResendResult): String = when (result) {
        ResendResult.SENT -> "We sent a new link. Check your inbox."
        ResendResult.RATE_LIMITED -> "You have asked for several links already. Wait a while and try again."
        ResendResult.NETWORK, ResendResult.FAILED -> "Could not send a new link. Check your connection and try again."
    }
}

object Swedish : Strings {
    override val tag = "sv"
    override val appName = "Tung"
    override val separator = " · "
    override val loading = "Laddar…"
    override val storageUnavailable = "Den här webbläsaren låter inte Tung spara något, så appen kan inte köra här. Prova en annan webbläsare, eller lämna privat läge."

    override val signInIntro = "Logga in på din Tung-server för att se din träning här. Den sparas i den här webbläsaren, så den öppnas även utan uppkoppling."
    override val email = "E-post"
    override val password = "Lösenord"
    override val server = "Serveradress"
    override val useAnotherServer = "Använd en annan server"
    override val signIn = "Logga in"
    override val signingIn = "Loggar in…"
    override val createAccount = "Skapa konto"
    override val creatingAccount = "Skapar konto…"
    override val forgotPassword = "Glömt lösenordet?"
    override val forgotNeedsEmail = "Skriv din e-post ovan och välj sedan Glömt lösenordet? igen."
    override fun forgotResult(result: ForgotResult, email: String): String = when (result) {
        ForgotResult.SENT -> "Om det finns ett konto med $email har vi skickat en länk dit för att välja ett nytt lösenord. Den fungerar i en timme."
        ForgotResult.NOT_OFFERED -> "Den här servern kan inte skicka e-post och kan därför inte återställa lösenord. Fråga dess ägare."
        ForgotResult.RATE_LIMITED -> "För många försök. Vänta en minut och försök igen."
        ForgotResult.INVALID_EMAIL -> "Servern godtog inte den e-postadressen. Kontrollera den och försök igen."
        ForgotResult.NETWORK -> "Kunde inte nå servern. Kontrollera adressen och din uppkoppling."
        ForgotResult.FAILED -> "Servern fick ett fel. Försök igen om en stund."
    }
    override val googleHint = "Välj ditt Google-konto i fönstret som öppnas."
    override val signInWindowHint = "Välj ditt konto i fönstret som öppnas."
    override val continueWithApple = "Fortsätt med Apple"
    override val orWithEmail = "Eller med e-post och lösenord"
    override val errorFields = "Ange e-post och lösenord."
    override val errorUrl = "Ange serverns adress, till exempel https://tung.example.org."
    override val errorUrlHttps = "Använd https://. Okrypterad http fungerar bara mot localhost och adresser i ditt eget nätverk."
    override fun authFailure(failure: AuthFailure): String = when (failure) {
        AuthFailure.INVALID_CREDENTIALS -> "Fel e-post eller lösenord."
        AuthFailure.ACCOUNT_EXISTS -> "Det finns redan ett konto med den e-posten. Logga in i stället."
        AuthFailure.WEAK_PASSWORD -> "Lösenordet behöver minst 8 tecken."
        AuthFailure.INVALID_REQUEST -> "Servern godtog inte den e-postadressen. Kontrollera den och försök igen."
        AuthFailure.RATE_LIMITED -> "För många försök. Vänta en minut och försök igen."
        AuthFailure.NOT_A_SERVER -> "Ingen Tung-server svarar på den adressen. Kontrollera den och försök igen."
        AuthFailure.NETWORK -> "Kunde inte nå servern. Kontrollera adressen och din uppkoppling."
        AuthFailure.SERVER -> "Servern fick ett fel. Försök igen om en stund."
        AuthFailure.GOOGLE_REJECTED -> "Servern godtog inte Google-inloggningen. Försök igen."
        AuthFailure.GOOGLE_EMAIL_UNVERIFIED -> "Google har inte verifierat kontots e-postadress. Använd ett lösenord eller ett annat Google-konto."
        AuthFailure.GOOGLE_ACCOUNT_MISMATCH -> "E-postadressen hör till ett konto som är kopplat till ett annat Google-konto. Logga in med det eller med ditt lösenord."
        AuthFailure.GOOGLE_NOT_OFFERED -> "Den här servern erbjuder inte inloggning med Google. Använd e-post och lösenord."
        AuthFailure.GOOGLE_FAILED -> "Google-inloggningen fungerade inte. Försök igen, eller använd e-post och lösenord."
        AuthFailure.APPLE_REJECTED -> "Servern godtog inte Apple-inloggningen. Försök igen."
        AuthFailure.APPLE_EMAIL_UNVERIFIED -> "Apple gav ingen e-postadress som Tung kan använda. Använd e-post och lösenord."
        AuthFailure.APPLE_ACCOUNT_MISMATCH -> "E-postadressen hör till ett konto som är kopplat till ett annat Apple-ID. Logga in med det eller med ditt lösenord."
        AuthFailure.APPLE_NOT_OFFERED -> "Den här servern erbjuder inte inloggning med Apple. Använd e-post och lösenord."
        AuthFailure.APPLE_FAILED -> "Apple-inloggningen fungerade inte. Försök igen, eller använd e-post och lösenord."
    }

    override val home = "Hem"
    override val thisWeek = "Senaste 7 dagarna"
    override fun weekWorkouts(count: Int): String = "$count pass"
    override fun weekSets(count: Int): String = "$count set"
    override val weekNone = "Inget pass de senaste 7 dagarna"
    override fun weekLast(volume: String, unit: String): String = "De 7 dagarna innan $volume $unit"
    override val weekBest = "Bäst på 12 veckor"
    override fun weekDaysDescription(days: String): String = "Volym per dag, senaste 7 dagarna: $days"
    override val weekDaysNone = "inget än"
    override fun inProgressFor(duration: String): String = "Pågår sedan $duration"
    override val inProgressHint = "Fortsätt här, eller på telefonen eller klockan."
    override val routines = "Rutiner"
    override val routinesEmpty = "Rutiner du gör på telefonen hamnar här."
    override val recent = "Senaste passen"
    override val homeEmpty = "Inga pass än. Avslutade pass hamnar här."
    override val showAll = "Visa alla"
    override val startWorkout = "Starta pass"
    override val start = "Starta"
    override val resumeWorkout = "Fortsätt passet"
    override val noWorkout = "Inget pass pågår."
    override val addExercise = "Lägg till övning"
    override val addSet = "+ Set"
    override fun last(sets: String): String = "Förra: $sets"
    override val finish = "Avsluta"
    override val discard = "Släng passet"
    override val finishTitle = "Avsluta passet?"
    override fun finishDropsOpen(count: Int): String =
        if (count == 1) "1 set som inte är bockat tas bort." else "$count set som inte är bockade tas bort."
    override val finishAllLogged = "Alla set är loggade."
    override val finishNothingLogged = "Inget set är loggat, så passet sparas inte."
    override val keepTraining = "Fortsätt träna"
    override val discardTitle = "Släng passet?"
    override val discardBody = "Setten du loggat tas bort."
    override val searchExercises = "Sök övning"
    override val noMatches = "Ingen övning matchar."
    override val close = "Stäng"
    override val emptyWorkout = "Lägg till en övning för att börja."
    override fun setDone(number: Int): String = "Set $number klart"
    override fun removeExercise(name: String): String = "Ta bort $name"
    override val weight = "Vikt"
    override val reps = "Reps"
    override val done = "Klar"
    override val applyToOpenSets = "Använd på alla set som inte är bockade"
    override val less = "Mindre"
    override val more = "Mer"
    override fun logSet(name: String, values: String): String = "Logga set · $name · $values"
    override fun addSetSticky(name: String, values: String): String = "Lägg till set · $name · $values"
    override val rest = "Vila"
    override val skip = "Hoppa över"
    override val plusThirty = "+30 s"
    override fun makeCurrent(number: Int): String = "Gör set $number till aktuellt set"
    override val currentSet = "Aktuellt set"
    override fun removeExerciseTitle(name: String, logged: Int): String =
        if (logged == 1) "Ta bort $name och dess loggade set?" else "Ta bort $name och dess $logged loggade set?"
    override val remove = "Ta bort"
    override val duration = "Varaktighet"
    override val setsLabel = "Set"
    override fun volumeLabel(unit: String) = "Volym, $unit"
    override fun bestSetLine(sets: Int, volume: String, e1rm: String?, unit: String): String =
        "$sets set · $volume $unit" + (e1rm?.let { " · Uppsk. 1RM $it $unit" } ?: "")
    override fun heartRate(avg: Int, max: Int?): String = if (max != null) "Puls $avg snitt · $max max" else "Puls $avg"
    override fun calories(kcal: Int): String = "$kcal kcal"
    override val saveAsRoutine = "Spara som rutin"
    override val routineName = "Namn"
    override val save = "Spara"
    override val cancel = "Avbryt"
    override fun savedAsRoutine(name: String): String = "Sparad som $name"
    override val saveAsNewRoutine = "Spara som ny rutin"
    override fun updateRoutine(name: String): String = "Uppdatera ”$name”"
    override fun updateRoutineTitle(name: String): String = "Uppdatera ”$name”?"
    override val updateRoutineBody = "Rutinen får passets övningar i den här ordningen, med ett målset per loggat set och det antal reps du gjorde oftast som målreps. Övningar du hoppade över tas bort ur den."
    override val update = "Uppdatera"
    override fun routineUpdated(name: String): String = "Uppdaterade $name"
    override fun routineUpdateFailed(name: String): String = "Kunde inte uppdatera $name. Den kan ha raderats på en annan enhet."
    override val deleteWorkout = "Radera pass"
    override val deleteWorkoutTitle = "Radera pass?"
    override val deleteWorkoutBody = "Passet och alla dess set raderas. Det går inte att ångra."
    override val delete = "Radera"
    override val notFound = "Passet finns inte här. Det kan ha raderats på en annan enhet."
    override val logPastWorkout = "Lägg in ett tidigare pass"
    override val logWorkout = "Lägg in pass"
    override val pastBusy = "Avsluta passet som pågår först."
    override val openWorkout = "Öppna passet"
    override val changeDateTime = "Ändra datum och tid"
    override val date = "Datum"
    override val startTime = "Start"
    override val durationShorter = "15 minuter kortare"
    override val durationLonger = "15 minuter längre"
    override fun startedAt(when_: String): String = "Startade $when_"
    override val paused = "Pausat"
    override fun pausedAt(clock: String): String = "Pausat vid $clock: ingen inmatning på en timme. Logga ett set för att fortsätta."
    override fun timeChangeRefused(reasons: List<String>): String = when {
        reasons.any { it.endsWith("is in the future") } -> "Den tiden ligger i framtiden."
        reasons.any { it.startsWith("a workout lasts at most") } -> "Ett pass kan vara högst 24 timmar."
        else -> "Datum och tid kunde inte ändras."
    }
    override val newRoutine = "+ Ny rutin"
    override val newRoutineTitle = "Ny rutin"
    override val routinesAllEmpty = "Inga rutiner. Skapa en med + Ny rutin, eller spara ett avslutat pass som rutin från dess sida."
    override val rename = "Byt namn"
    override val renameRoutine = "Byt namn på rutin"
    override val deleteRoutine = "Radera rutin"
    override val deleteRoutineTitle = "Radera rutin?"
    override val deleteRoutineBody = "Rutinen raderas. Pass du har gjort från den finns kvar i historiken."
    override val addRoutineExercise = "+ Övning"
    override val routineEmptyHint = "Lägg till övningar med + Övning"
    override val setsShort = "set"
    override fun targetReps(reps: Int?): String = when (reps) {
        null -> "Inget mål för reps"
        1 -> "1 rep per set"
        else -> "$reps reps per set"
    }
    override fun targetRepsTitle(name: String): String = "Mål för reps · $name"
    override val clearTargetReps = "Ta bort målet för reps"
    override val moveUp = "Flytta upp"
    override val moveDown = "Flytta ner"
    override fun fewerSets(name: String): String = "Färre set av $name"
    override fun moreSets(name: String): String = "Fler set av $name"
    override val lastUsedNever = "Aldrig"
    override val progress = "Framsteg"
    override val last12Weeks = "Senaste 12 veckorna"
    override fun streak(weeks: Int): String = if (weeks == 1) "1 vecka i rad" else "$weeks veckor i rad"
    override val exercises = "Övningar"
    override val recentRecords = "Senaste rekorden"
    override val records = "Rekord"
    override val lastSessions = "Senaste passen"
    override val progressEmpty = "Avsluta ett pass för att se dina framsteg."
    override val chartEmpty = "Logga övningen i två pass för att se ett diagram."
    override fun metricLabel(metric: io.github.kanylbullen.tung.core.progress.ProgressMetric): String = when (metric) {
        io.github.kanylbullen.tung.core.progress.ProgressMetric.E1RM -> "Uppsk. 1RM"
        io.github.kanylbullen.tung.core.progress.ProgressMetric.TOP_SET -> "Toppset"
        io.github.kanylbullen.tung.core.progress.ProgressMetric.VOLUME -> "Passvolym"
        io.github.kanylbullen.tung.core.progress.ProgressMetric.WEEKLY_VOLUME -> "Veckovolym"
    }
    override fun rangeShort(range: io.github.kanylbullen.tung.core.progress.ProgressRange): String = when (range) {
        io.github.kanylbullen.tung.core.progress.ProgressRange.THREE_MONTHS -> "3 mån"
        io.github.kanylbullen.tung.core.progress.ProgressRange.ONE_YEAR -> "1 år"
        io.github.kanylbullen.tung.core.progress.ProgressRange.ALL -> "Allt"
    }
    override fun rangeLong(range: io.github.kanylbullen.tung.core.progress.ProgressRange): String = when (range) {
        io.github.kanylbullen.tung.core.progress.ProgressRange.THREE_MONTHS -> "3 månader"
        io.github.kanylbullen.tung.core.progress.ProgressRange.ONE_YEAR -> "12 månader"
        io.github.kanylbullen.tung.core.progress.ProgressRange.ALL -> "hela tiden"
    }
    override fun recordLabel(kind: io.github.kanylbullen.tung.core.progress.RecordKind): String = when (kind) {
        io.github.kanylbullen.tung.core.progress.RecordKind.HEAVIEST_WEIGHT -> "Tyngsta vikt"
        io.github.kanylbullen.tung.core.progress.RecordKind.BEST_E1RM -> "Bästa uppsk. 1RM"
        io.github.kanylbullen.tung.core.progress.RecordKind.MOST_REPS -> "Flest reps"
        io.github.kanylbullen.tung.core.progress.RecordKind.BEST_SESSION_VOLUME -> "Största passvolym"
    }
    override fun changeIn(change: String, range: String): String = "$change på $range"
    override fun noChangeIn(range: String): String = "Ingen ändring på $range"
    override fun sessionsIn(count: Int, range: String): String = if (count == 1) "1 pass på $range" else "$count pass på $range"
    override fun chartSummary(metric: String, range: String, from: String, to: String, unit: String): String = "$metric, $range: från $from till $to $unit"

    override val summaryTitle = "Pass klart"
    override val newRecord = "Nytt rekord"
    override val musclesWorked = "Tränade muskler"
    override fun routineMuscles(muscles: String) = "Muskler: $muscles"
    override fun musclesWorkedDescription(muscles: String) = "Tränade muskler: $muscles"
    override fun muscleName(muscle: Muscle): String = when (muscle) {
        Muscle.CHEST -> "bröst"
        Muscle.LATS -> "lats"
        Muscle.UPPER_BACK -> "övre rygg"
        Muscle.LOWER_BACK -> "ländrygg"
        Muscle.TRAPS -> "trapezius"
        Muscle.FRONT_DELTS -> "främre axlar"
        Muscle.SIDE_DELTS -> "sidoaxlar"
        Muscle.REAR_DELTS -> "bakre axlar"
        Muscle.BICEPS -> "biceps"
        Muscle.TRICEPS -> "triceps"
        Muscle.FOREARMS -> "underarmar"
        Muscle.QUADS -> "framsida lår"
        Muscle.HAMSTRINGS -> "baksida lår"
        Muscle.GLUTES -> "säte"
        Muscle.CALVES -> "vader"
        Muscle.ADDUCTORS -> "insida lår"
        Muscle.ABDUCTORS -> "utsida höft"
        Muscle.ABS -> "mage"
        Muscle.OBLIQUES -> "sneda magmuskler"
        Muscle.HIP_FLEXORS -> "höftböjare"
        Muscle.NECK -> "nacke"
    }
    override fun uncountedSets(count: Int) =
        if (count == 1) "1 set av en egen övning räknas inte: egna övningar har inga muskler"
        else "$count set av egna övningar räknas inte: egna övningar har inga muskler"

    override val all = "Alla"
    override fun groupLabel(group: MuscleGroup): String = when (group) {
        MuscleGroup.CHEST -> "Bröst"
        MuscleGroup.BACK -> "Rygg"
        MuscleGroup.SHOULDERS -> "Axlar"
        MuscleGroup.BICEPS -> "Biceps"
        MuscleGroup.TRICEPS -> "Triceps"
        MuscleGroup.LEGS -> "Ben"
        MuscleGroup.GLUTES -> "Säte"
        MuscleGroup.CORE -> "Bål"
        MuscleGroup.FULLBODY -> "Helkropp"
    }
    override val custom = "Egen"
    override fun equipmentFilter(count: Int?) = "Utrustning: " + (count?.toString() ?: "Alla")
    override val addToRoutine = "Lägg till i rutin"
    override val addToWorkout = "Lägg till i passet"
    override val chooseRoutine = "Till vilken rutin?"
    override val noRoutinesYet = "Inga rutiner än. Skapa en i fliken Rutiner med ”+ Ny rutin”, eller spara ett avslutat pass som en."
    override fun addedToRoutine(name: String) = "Tillagd i $name"
    override val notLogged = "Inte loggad än."
    override fun lastTime(date: String) = "Senast, $date"
    override fun bestSetLabel(unit: String) = "Bästa set, $unit"
    override fun inWorkouts(count: Int) = "I $count pass"
    override val howTo = "Så gör du"
    override val primary = "Primär"
    override val secondary = "Sekundär"
    override fun mapDescription(primary: String, secondary: String?) =
        if (secondary == null) "Muskler som arbetar. Primär: $primary." else "Muskler som arbetar. Primär: $primary. Sekundär: $secondary."
    override val exerciseNotFound = "Övningen finns inte längre."

    override val programs = "Program"
    override val programsHint = "Rutiner på fasta veckodagar eller rullande"
    override fun programsActive(name: String) = "Aktivt: $name"
    override val programsEmpty = "Inga program. Ett program lägger dina rutiner på fasta veckodagar eller i rullande ordning, och Hem visar dagens."
    override val newProgram = "Nytt program"
    override val create = "Skapa"
    override val modeFixed = "Fasta dagar"
    override val modeFixedHint = "Varje rutin på de veckodagar du väljer"
    override val modeRotating = "Rullande"
    override val modeRotatingHint = "Dag 1, 2, 3 i tur och ordning, oavsett datum"
    override val mode = "Läge"
    override val active = "Aktivt"
    override val activate = "Aktivera"
    override val deactivate = "Avaktivera"
    override fun dayCount(count: Int) = if (count == 1) "1 dag" else "$count dagar"
    override fun dayOf(number: Int, count: Int) = "Dag $number av $count"
    override val noWeekdays = "Inga veckodagar"
    override val programDaysEmpty = "Inga dagar än. Lägg till dina rutiner i den ordning du tränar dem."
    override val addDay = "Lägg till dag"
    override val chooseRoutineForDay = "Välj en rutin"
    override val removeDay = "Ta bort dagen"
    override val renameProgram = "Byt namn på program"
    override val deleteProgram = "Radera program"
    override val deleteProgramTitle = "Radera program?"
    override val deleteProgramBody = "Programmet raderas. Dess rutiner, och passen du har gjort från det, finns kvar."
    override val programNotFound = "Programmet finns inte längre."
    override fun todayFixed(routine: String) = "Idag: $routine"
    override val restDay = "Vilodag"
    override val chooseAnother = "Välj en annan"
    override val chooseDay = "Välj en dag"
    override val dayGone = "Den dagen finns inte längre i programmet."

    override val select = "Välj"
    override val selectAll = "Välj alla"
    override val leaveSelection = "Avsluta urval"
    override fun selectedCount(count: Int) = if (count == 1) "1 vald" else "$count valda"
    override val deleteSelected = "Radera valda rutiner"
    override fun deleteManyTitle(count: Int) = if (count == 1) "Radera 1 rutin?" else "Radera $count rutiner?"
    override val deleteManyBody = "Din träningshistorik finns kvar."
    override fun deleteManyDays(count: Int) =
        if (count == 1) "1 programdag som använder dem försvinner också." else "$count programdagar som använder dem försvinner också."
    override val createExercise = "Skapa övning"
    override val muscleGroup = "Muskelgrupp"
    override val equipment = "Utrustning"

    override val data = "Data"
    override val importJefit = "Importera från Jefit"
    override val importJefitHint = "Exportera dina data på jefit.com (My Jefit → Settings → Data Controls → Export Data) och välj sedan CSV-filen här."
    override val importReading = "Läser filen …"
    override val importNotRecognised = "Det här är ingen Jefit-export. Välj CSV-filen från Jefits Export Data."
    override val importUnreadable = "Filen gick inte att läsa. Välj den igen."
    override val importEmpty = "Filen har inga pass eller rutiner att importera."
    override fun importCounts(workouts: Int, sets: Int, routines: Int) = listOf(
        "$workouts pass",
        "$sets set",
        if (routines == 1) "1 rutin" else "$routines rutiner",
    ).joinToString(" · ")
    override val reviewTitle = "Övningar att kontrollera"
    override val reviewHint = "De här namnen har ingen exakt motsvarighet i Tung. Välj en övning, skapa en med namnet från Jefit eller hoppa över den."
    override val choose = "Välj"
    override val createChoice = "Skapa"
    override fun decidedCount(decided: Int, total: Int) = "$decided av $total bestämda"
    override fun decidedUse(name: String) = "✓ $name"
    override fun decidedCreate(name: String) = "✓ Skapa ”$name”"
    override val decidedSkip = "✓ Hoppas över"
    override val change = "Ändra"
    override fun usedInWorkouts(count: Int) = "I $count pass"
    override val onlyInRoutines = "Bara i rutiner"
    override val createRemaining = "Skapa alla återstående"
    override val skipRemaining = "Hoppa över alla återstående"
    override fun setTypeNote(type: String, count: Int) = when (type) {
        "warm-up" -> if (count == 1) "1 uppvärmningsset importerat som vanligt set" else "$count uppvärmningsset importerade som vanliga set"
        "drop" -> if (count == 1) "1 dropset importerat som vanligt set" else "$count dropset importerade som vanliga set"
        "failure" -> if (count == 1) "1 set till utmattning importerat som vanligt set" else "$count set till utmattning importerade som vanliga set"
        else -> if (count == 1) "1 $type-set importerat som vanligt set" else "$count $type-set importerade som vanliga set"
    }
    override val skippedTitle = "Importeras inte"
    override fun skipReason(reason: SkipReason, count: Int): String {
        val (one, many) = when (reason) {
            SkipReason.SESSION_WITHOUT_EXERCISES -> "pass utan övningar" to "pass utan övningar"
            SkipReason.SESSION_WITHOUT_TIME -> "pass utan tid" to "pass utan tid"
            SkipReason.CARDIO -> "konditionsövning" to "konditionsövningar"
            SkipReason.CARDIO_LOG -> "rad i konditionsloggen" to "rader i konditionsloggen"
            SkipReason.LOG_WITHOUT_SETS -> "övning utan loggade set" to "övningar utan loggade set"
            SkipReason.SET_WITHOUT_REPS -> "set utan repetitioner" to "set utan repetitioner"
            SkipReason.SET_UNREADABLE -> "set som inte gick att läsa" to "set som inte gick att läsa"
            SkipReason.SET_WITHOUT_LOG -> "set utan sin övning" to "set utan sin övning"
            SkipReason.STRAY_HEADER -> "upprepad rubrikrad" to "upprepade rubrikrader"
            SkipReason.ROUTINE_WITHOUT_EXERCISES -> "rutindag utan övningar" to "rutindagar utan övningar"
            SkipReason.DUPLICATE_ROUTINE -> "dubblerad rutindag" to "dubblerade rutindagar"
        }
        return "$count " + if (count == 1) one else many
    }
    override val importAction = "Importera"
    override val decideFirst = "Bestäm dig för varje övning ovan för att importera."
    override val importing = "Importerar …"
    override val importDoneTitle = "Importen är klar"
    override fun importDoneAdded(what: String) = "Tillagt: $what"
    override fun importDoneAlready(count: Int) =
        if (count == 1) "1 pass fanns redan och lämnades som det var" else "$count pass fanns redan och lämnades som de var"
    override val undoImport = "Ångra importen"
    override fun importUndone(count: Int) = if (count == 1) "Importen ångrad: 1 pass borttaget" else "Importen ångrad: $count pass borttagna"
    override fun lastImport(workouts: Int, date: String) = "Senaste importen: $workouts pass, $date"
    override val undoLastImport = "Ångra senaste importen"
    override fun undoImportTitle(count: Int) = if (count == 1) "Ta bort 1 importerat pass?" else "Ta bort $count importerade pass?"
    override val undoImportBody = "Pass du loggat i Tung behålls."
    override fun deleteImportRoutines(count: Int) = "Radera rutiner från senaste importen ($count)"
    override val deleteImportRoutinesBody = "Importens pass finns kvar."

    override val assistant = "Assistent"
    override val aiEntryHint = "Ett program, dagens pass eller var du har kört fast, från en modell med din egen nyckel"
    override val aiIntro = "Varje knapp skickar din träningshistorik, dina rutiner och program till leverantören du ställt in under Inställningar, med din egen nyckel, och bara när du trycker. Aldrig din e-post, ditt namn eller din enhet."
    override val askProgram = "Föreslå ett program"
    override val askNext = "Nästa pass"
    override val askPlateaus = "Var har jag kört fast"
    override val aiNotConfigured = "Ställ in assistenten först: en leverantör, en modell och din nyckel, under Inställningar."
    override val openSettings = "Öppna inställningar"
    override val aiAsking = "Väntar på svaret…"
    override val showWhatIsSent = "Visa vad som skickas"
    override val payloadTitle = "Det här skickas"
    override val send = "Skicka"
    override val setFromLastTime = "som förra gången"
    override val programDefaultName = "Föreslaget program"
    override val saveProgram = "Spara programmet"
    override val saveProgramHint = "Sparar rutinerna, och ett roterande program med dem i den här ordningen. Aktivera det under Program."
    override val startThisWorkout = "Starta det här passet"
    override val saveFailed = "Förslaget gick inte att spara. Försök igen."
    override val plateausNone = "Inga platåer: det du tränar regelbundet går fortfarande framåt."
    override val aiSettingsIntro = "Använd din egen nyckel med ett OpenAI-kompatibelt API (OpenAI, Ollama, LM Studio med flera) eller med Anthropic. Anropen går direkt från webbläsaren till leverantören, bara när du trycker; Tungs server ser aldrig nyckeln."
    override val providerOpenAi = "OpenAI-kompatibel"
    override val providerOpenAiHint = "OpenAI, eller en lokal server som Ollama"
    override val providerAnthropic = "Anthropic"
    override val providerAnthropicHint = "Claude-modellerna"
    override val baseUrl = "Bas-URL"
    override val baseUrlHint = "Tom för leverantörens egen. http bara på ditt eget nätverk."
    override val model = "Modell"
    override val modelHint = "Modellens namn hos din leverantör"
    override val apiKey = "API-nyckel"
    override val apiKeyHint = "Sparas bara i den här webbläsaren. Den som kan använda webbläsarprofilen kan läsa den, så spara den inte på en delad dator. En lokal server behöver kanske ingen."
    override val keySaved = "En nyckel är sparad. Skriv en ny för att byta."
    override val removeKey = "Ta bort nyckeln"
    override val keyRemoved = "Nyckeln är borttagen."
    override val keyDropped = "Sparat. Nyckeln togs bort eftersom leverantören eller adressen ändrades: skriv in nyckeln för den nya."
    override val jsonMode = "Be om JSON-läge"
    override val jsonModeHint = "Stäng av om din server inte godtar response_format."
    override val test = "Testa"
    override val testing = "Testar…"
    override val saved = "Sparat."
    override val testOk = "Leverantören svarade. Assistenten är redo."
    override val errorAiUrl = "Ange en bas-URL som https://api.openai.com/v1, eller lämna fältet tomt."
    override val errorAiUrlHttps = "Använd https://. Vanlig http fungerar bara för localhost och adresser på ditt eget nätverk."
    override val errorModel = "Ange modellens namn."
    override fun payloadIntro(host: String) = "Så här ser förfrågan ut, exakt som den går till $host. Din nyckel skickas i en rubrik och visas inte."
    override fun aiDropped(count: Int) = "$count förslag gick inte att använda och togs bort."
    override fun targetSets(count: Int) = "$count set"
    override fun plateauSince(date: String) = "Sedan $date"
    override fun providerSays(message: String) = "Leverantören säger: $message"

    override val voiceMic = "Säg vikt och reps"
    override val voiceStop = "Sluta lyssna"
    override val voiceListening = "Lyssnar…"
    override fun voiceValues(weight: String, reps: Int) = "$weight × $reps"
    override fun voiceLogged(weight: String, reps: Int) = "$weight × $reps loggat"
    override fun voiceNext(name: String, set: Int) = "Nästa: $name, set $set"
    override fun voiceSetAdded(name: String) = "Set tillagt i $name"
    override val voiceRest = "Vilan har startat"
    override fun voiceRestOff(name: String) = "Vilotimern är av för $name"
    override val voiceNoSet = "Det finns inget set att logga"
    override val voiceNoPrevious = "Det finns inget tidigare set att kopiera"
    override val voiceNoNext = "Det finns inget annat set att gå till"
    override fun voiceNotUnderstood(text: String) = "Uppfattade inte: ”$text”"
    override val voiceHeardNothing = "Hörde ingenting"
    override val voicePermission = "Tung behöver mikrofonen för att höra dig. Tillåt den för den här sidan i webbläsaren."
    override val voiceNetwork = "Taligenkänningen i den här webbläsaren behöver nätverk"
    override val voiceFailed = "Taligenkänningen misslyckades. Försök igen."
    override val askAssistant = "Fråga assistenten"
    override fun aiFailure(failure: AiFailure): String = when (failure) {
        AiFailure.NOT_CONFIGURED -> aiNotConfigured
        AiFailure.NETWORK -> "Kunde inte nå leverantören. Kontrollera adressen och din anslutning; en lokal server måste tillåta den här sidans ursprung."
        AiFailure.UNAUTHORIZED -> "Leverantören godtog inte nyckeln. Kontrollera den under Inställningar."
        AiFailure.NOT_FOUND -> "Inget svarar på den adressen, eller så finns inte modellen. Kontrollera båda under Inställningar."
        AiFailure.RATE_LIMITED -> "Leverantörens gräns är nådd. Vänta en stund, eller kontrollera din kvot."
        AiFailure.REJECTED -> "Leverantören avvisade förfrågan."
        AiFailure.SERVER -> "Leverantören fick problem. Försök igen om en stund."
        AiFailure.NO_ANSWER -> "Leverantören svarade utan innehåll. Försök igen."
        AiFailure.OUT_OF_ROOM -> "Modellen fick slut på utrymme innan den hann svara. Försök igen, eller använd en modell som tänker mindre."
        AiFailure.DECLINED -> "Modellen avböjde den här förfrågan."
        AiFailure.UNREADABLE -> "Svaret var inte i den form Tung bad om. Försök igen, eller använd en starkare modell."
        AiFailure.NOTHING_USABLE -> "Svaret nämnde ingen övning som Tung känner till, så det finns inget att visa. Försök igen."
    }
    override fun weeksSummary(volumes: String): String = "Volym per vecka, äldst först: $volumes"
    override val settings = "Inställningar"
    override val training = "Träning"
    override val defaultRest = "Standardvila"
    override val restOff = "Av"
    override val myEquipment = "Min utrustning"
    override val equipmentHint = "Övningsväljaren visar det du kan göra med dessa."
    override val everything = "Allt"
    override val bodyweightOnly = "Bara kroppsvikt"
    override fun equipmentLabel(kind: io.github.kanylbullen.tung.core.Equipment): String = when (kind) {
        io.github.kanylbullen.tung.core.Equipment.BARBELL -> "Skivstång"
        io.github.kanylbullen.tung.core.Equipment.EZ_BAR -> "EZ-stång"
        io.github.kanylbullen.tung.core.Equipment.DUMBBELL -> "Hantlar"
        io.github.kanylbullen.tung.core.Equipment.KETTLEBELL -> "Kettlebell"
        io.github.kanylbullen.tung.core.Equipment.MACHINE -> "Maskin"
        io.github.kanylbullen.tung.core.Equipment.CABLE -> "Kabel"
        io.github.kanylbullen.tung.core.Equipment.BAND -> "Gummiband"
        io.github.kanylbullen.tung.core.Equipment.BODYWEIGHT -> "Kroppsvikt"
        io.github.kanylbullen.tung.core.Equipment.MEDICINE_BALL -> "Medicinboll"
        io.github.kanylbullen.tung.core.Equipment.EXERCISE_BALL -> "Pilatesboll"
        io.github.kanylbullen.tung.core.Equipment.OTHER -> "Övrigt"
    }
    override val account = "Konto"
    override val about = "Om"
    override val version = "Version"
    override val licenceText = "Fri programvara under GNU AGPL-3.0."
    override val sourceCode = "Källkod"
    override val catalogueText = "Öppna data: Tungs egen övningskatalog är CC0 1.0."
    override val privacy = "Integritet"

    override val serverAdmin = "Serveradmin"
    override val serverAdminHint = "Alla konton på den här servern"
    override fun accountCount(count: Int): String = if (count == 1) "1 konto" else "$count konton"
    override fun accountsShown(shown: Int, total: Int): String = "De $shown senaste av $total."
    override fun joined(date: String): String = "Skapat $date"
    override val signInGoogle = "Google"
    override val signInApple = "Apple"
    override val signInPassword = "Lösenord"
    override val adminBadge = "Admin"
    override fun lastSeen(date: String): String = "Senast sedd $date"
    override val neverSeen = "Inte sedd sedan kontot skapades"
    override fun lastWorkout(date: String): String = "senaste $date"
    override val testerSignups = "Testanmälningar"
    override val testerSignupsHint = "Adresser som anmälts till ett Android-test på Google Play. Lägg in dem i testarlistan i Play Console och ta sedan bort dem här."
    override val testersEmpty = "Ingen väntar på en inbjudan."
    override val copyAddresses = "Kopiera adresser"
    override val copyPlayAddresses = "Kopiera alla adresser för Play"
    override val playAddressesHint = "Anmälningarna och alla konton, en gång var, för testarlistan i Play Console. Ett konto skapat med lösenord har inte alltid en Google-adress."
    override val copied = "Kopierat"
    override fun removeTester(email: String): String = "Ta bort $email"
    override val removeTesterBody = "Gör det när adressen är inbjuden i Play Console."
    override val deleteUser = "Radera…"
    override fun deleteUserTitle(email: String): String = "Radera $email?"
    override val deleteUserBody = "Kontot och allt i det försvinner: pass, rutiner, program, enheter, nycklar och feedback. Det går inte att ångra."
    override val deleteUserEmail = "Skriv kontots e-post för att bekräfta"
    override val deleteUserConfirm = "Radera kontot"
    override fun deleteUserFailure(result: AdminDeleteResult): String = when (result) {
        AdminDeleteResult.EMAIL_MISMATCH -> "Det är inte kontots e-post."
        AdminDeleteResult.ADMIN_ACCOUNT -> "En admins konto kan inte raderas här."
        AdminDeleteResult.SESSION_REQUIRED -> "Logga in igen för att radera konton."
        AdminDeleteResult.NOT_ADMIN -> adminNotAdmin
        AdminDeleteResult.GONE -> "Kontot är redan borta."
        else -> adminFailed
    }
    override val adminFailed = "Det gick inte att nå servern. Kontrollera uppkopplingen och försök igen."
    override val adminNotAdmin = "Det här kontot är inte admin på servern."
    override val tryAgain = "Försök igen"

    override val sendFeedback = "Skicka feedback"
    override val sendFeedbackHint = "Rapportera en bugg eller föreslå en funktion"
    override val feedbackBug = "Bugg"
    override val feedbackIdea = "Idé"
    override val feedbackMessageLabel = "Vad hände, eller vad vill du ha?"
    override val feedbackScreenshotsHint = "Klistra in skärmdumpar med Ctrl+V, eller lägg till dem. Högst 3."
    override val feedbackScreenshotNotice = "En skärmdump visar allt som var på skärmen. Titta igenom den innan du skickar."
    override val addScreenshot = "Lägg till skärmdump"
    override fun screenshotAlt(number: Int): String = "Skärmdump $number"
    override fun removeScreenshot(number: Int): String = "Ta bort skärmdump $number"
    override fun openScreenshot(number: Int): String = "Öppna skärmdump $number"
    override fun showScreenshots(count: Int): String = if (count == 1) "Visa skärmdump" else "Visa $count skärmdumpar"
    override val sending = "Skickar…"
    override val feedbackSent = "Tack. Din feedback har kommit fram."
    override val feedbackTooLarge = "Skärmdumparna är för stora. Ta bort en och försök igen."
    override val feedbackTooManyToday = "Det är mycket feedback för en dag. Försök igen i morgon."
    override val feedbackUnreadable = "Filen gick inte att läsa som en bild."
    override val feedbackFailed = "Det gick inte att skicka. Kontrollera uppkopplingen och försök igen."
    override val feedbackSignedOut = "Sessionen har tagit slut. Logga in igen för att skicka feedback."
    override fun feedbackHeading(open: Int): String = if (open == 0) "Feedback" else "Feedback ($open öppna)"
    override val feedbackEmpty = "Ingen feedback än."
    override val markResolved = "Markera som klar"
    override val reopen = "Öppna igen"
    override val resolved = "Klar"
    override val deleteFeedbackTitle = "Ta bort den här feedbacken?"
    override val deleteFeedbackBody = "Skärmdumparna tas också bort."
    override fun platformName(platform: String): String = when (platform) {
        "android" -> "Android"
        "wear" -> "Wear OS"
        "web" -> "Webb"
        "ios" -> "iPhone"
        else -> platform
    }
    // Server admin's tabs, filters and bulk actions
    override val adminTabs = "Serveradminens delar"
    override fun adminTabFeedback(open: Int): String = if (open == 0) "Feedback" else "Feedback ($open)"
    override fun adminTabUsers(count: Int): String = "Konton ($count)"
    override val filterOpen = "Öppna"
    override val filterResolved = "Klara"
    override val filterAll = "Alla"
    override val filterAllKinds = "Buggar och idéer"
    override val filterBugs = "Buggar"
    override val filterIdeas = "Idéer"
    override val searchFeedback = "Sök i text eller e-post"
    override val searchAccounts = "Sök på e-post"
    override val sortBy = "Sortera"
    override val sortNewest = "Nyast"
    override val sortLastSeen = "Senast sedd"
    override val sortWorkouts = "Flest pass"
    override val filterAccounts = "Visa"
    override val filterNeverSeen = "Aldrig sedda"
    override val filterNoWorkouts = "Inga pass"
    override val filterUnconfirmed = "Obekräftad e-post"
    override val emailUnconfirmed = "E-post ej bekräftad"
    override val nothingMatches = "Inget matchar."
    override fun selectRow(name: String): String = "Välj $name"
    override fun selectAllShown(count: Int): String = "Välj alla ($count)"
    override val clearSelection = "Avmarkera"
    override val deleteSelectedEllipsis = "Radera…"
    override fun deleteFeedbackManyTitle(count: Int): String = "Radera $count feedback?"
    override fun deleteUsersTitle(count: Int): String = if (count == 1) "Radera 1 konto?" else "Radera $count konton?"
    override val deleteUsersBody = "Varje konto försvinner med allt i det: pass, rutiner, sessioner och feedback. Det går inte att ångra. Admin-konton raderas aldrig."
    override fun deleteUsersType(count: Int): String = "Skriv $count för att bekräfta"
    override fun deleteUsersConfirm(count: Int): String = if (count == 1) "Radera 1 konto" else "Radera $count konton"
    override fun bulkProgress(done: Int, total: Int): String = "Arbetar… $done av $total"
    override fun bulkFailed(done: Int, failed: Int): String = "$done klara, $failed gick inte. Försök med dem igen."
    override val history = "Historik"
    override val historyEmpty = "Avslutade pass hamnar här."
    override val workoutUntitled = "Pass"
    override val settingsWeightUnit = "Viktenhet"
    override val unitKilograms = "Kilo"
    override val unitPounds = "Pund"
    override fun exerciseCount(count: Int): String = if (count == 1) "1 övning" else "$count övningar"
    override fun durationMinutes(minutes: Int): String = "$minutes min"
    override fun durationHoursMinutes(hours: Int, minutes: Int): String = "$hours h $minutes min"

    override fun signedInAs(email: String): String = "Inloggad som $email"
    override val signOut = "Logga ut"
    override val signOutHint = "När du loggar ut finns träningen kvar i den här webbläsaren, och assistentens API-nyckel glöms."
    override val otherAccountTitle = "Den här enheten har pass från ett annat konto"
    override val otherAccountBody =
        "Passen, rutinerna och programmen i den här webbläsaren loggades med ett annat konto. Inget synkas förrän du väljer. " +
            "Raderar du dem försvinner de från den här webbläsaren; det som synkats finns kvar i kontot det synkades till."
    override val otherAccountDelete = "Radera dem"
    override fun otherAccountAdd(email: String): String = "Lägg till dem i $email"
    override fun otherAccountUnsynced(count: Int): String =
        if (count == 1) "1 ändring i den här webbläsaren har aldrig synkats. Raderar du dem försvinner den."
        else "$count ändringar i den här webbläsaren har aldrig synkats. Raderar du dem försvinner de."
    override val deleteAccount = "Radera kontot…"
    override val deleteAccountTitle = "Radera ditt konto?"
    override fun deleteAccountBody(server: String): String =
        "Det här raderar ditt konto på $server och allt som sparats där: pass, rutiner, program och feedback. " +
            "Passen i den här webbläsaren finns kvar. Det går inte att ångra."
    override val deleteAccountEmail = "Skriv din e-post för att bekräfta"
    override val deleteAccountConfirm = "Radera kontot"
    override val accountDeleted = "Ditt konto är raderat. Passen i den här webbläsaren finns kvar."
    override fun deleteAccountFailure(result: DeleteAccountResult): String = when (result) {
        DeleteAccountResult.EMAIL_MISMATCH -> "Det är inte kontots e-post."
        DeleteAccountResult.NOT_ALLOWED -> "Den här inloggningen kan inte radera kontot. Logga ut, logga in igen och försök en gång till."
        DeleteAccountResult.NOT_A_SERVER -> "Den här servern kan inte radera konton än. Fråga den som driver den."
        DeleteAccountResult.NETWORK -> "Kunde inte nå servern. Kontrollera din uppkoppling."
        DeleteAccountResult.DELETED, DeleteAccountResult.SIGNED_OUT, DeleteAccountResult.SERVER -> "Servern fick ett fel. Försök igen om en stund."
    }
    override val signOutOthers = "Logga ut andra enheter…"
    override val signOutOthersTitle = "Logga ut alla andra enheter?"
    override val signOutOthersBody =
        "Andra telefoner, klockor, webben och anslutna assistenter måste logga in igen. Den här webbläsaren förblir inloggad."
    override val signOutOthersConfirm = "Logga ut andra enheter"
    override fun signedOutOthers(count: Int): String = when (count) {
        0 -> "Inga andra enheter var inloggade."
        1 -> "Loggade ut 1 annan enhet."
        else -> "Loggade ut $count andra enheter."
    }
    override fun signOutOthersFailure(result: SignOutOthersResult): String = when (result) {
        SignOutOthersResult.NotAServer -> "Servern kan inte göra det än. Fråga den som driver den."
        SignOutOthersResult.RateLimited -> "För många försök. Vänta en minut och försök igen."
        SignOutOthersResult.Network -> "Kunde inte nå servern. Kontrollera din uppkoppling."
        is SignOutOthersResult.Done, SignOutOthersResult.SignedOut, SignOutOthersResult.Server -> "Servern fick ett fel. Försök igen om en stund."
    }
    override val changePassword = "Byt lösenord…"
    override val changePasswordTitle = "Byt ditt lösenord"
    override val changePasswordBody = "Alla andra enheter loggas ut. Den här webbläsaren förblir inloggad."
    override val currentPassword = "Nuvarande lösenord"
    override val newPassword = "Nytt lösenord"
    override val changePasswordConfirm = "Byt lösenord"
    override val passwordChanged = "Lösenordet är bytt. Andra enheter är utloggade."
    override fun changePasswordFailure(result: ChangePasswordResult): String = when (result) {
        ChangePasswordResult.WRONG_PASSWORD -> "Det är inte ditt nuvarande lösenord."
        ChangePasswordResult.WEAK_PASSWORD -> "Lösenordet behöver minst 8 tecken."
        ChangePasswordResult.NO_PASSWORD -> "Det här kontot loggar in med Google eller Apple och har inget lösenord."
        ChangePasswordResult.RATE_LIMITED -> "För många försök. Vänta en minut och försök igen."
        ChangePasswordResult.NOT_A_SERVER -> "Servern kan inte göra det än. Fråga den som driver den."
        ChangePasswordResult.NETWORK -> "Kunde inte nå servern. Kontrollera din uppkoppling."
        ChangePasswordResult.CHANGED, ChangePasswordResult.SIGNED_OUT, ChangePasswordResult.SERVER -> "Servern fick ett fel. Försök igen om en stund."
    }
    override val syncNow = "Synka nu"
    override val syncing = "Synkar…"
    override val lastSyncNever = "Senaste synk: aldrig"
    override val lastSyncJustNow = "Synkade nyss"
    override fun lastSyncMinutesAgo(minutes: Int): String = "Synkade för $minutes min sedan"
    override fun lastSyncHoursAgo(hours: Int): String = "Synkade för $hours h sedan"
    override fun lastSyncOn(date: String): String = "Synkade $date"
    override fun syncFailure(failure: SyncFailure): String = when (failure) {
        SyncFailure.NETWORK -> "Senaste synken nådde inte servern. Den försöker igen när du är uppkopplad."
        SyncFailure.SERVER -> "Servern fick ett fel vid senaste synken. Synken försöker igen senare."
        SyncFailure.SIGNED_OUT -> "Servern loggade ut dig. Logga in igen för att fortsätta synka."
        SyncFailure.REJECTED -> "Servern avvisade senaste synken. Kontrollera att appen och servern är uppdaterade."
        SyncFailure.EMAIL_NOT_VERIFIED -> "Inte synkat än: din e-post är inte bekräftad."
        SyncFailure.E2EE_REQUIRED -> "Det här kontot är krypterat. Ange återställningsnyckeln för att synka."
        SyncFailure.E2EE_WRONG_KEY -> "Krypteringsnyckeln har ändrats. Ange den nya återställningsnyckeln för att synka."
        SyncFailure.E2EE_MIGRATING -> "Krypteringen ändras. Synken försöker igen senare."
        SyncFailure.E2EE_INVALID -> "Den krypterade synkningen kunde inte läsas. Kontrollera att appen och servern är uppdaterade."
    }
    override fun confirmEmail(email: String): String = "Bekräfta din e-post för att börja synka: öppna länken vi skickade till $email och välj sedan Synka nu."
    override val confirmResend = "Skicka länken igen"
    override fun confirmResult(result: ResendResult): String = when (result) {
        ResendResult.SENT -> "Vi har skickat en ny länk. Titta i inkorgen."
        ResendResult.RATE_LIMITED -> "Du har redan bett om flera länkar. Vänta en stund och försök igen."
        ResendResult.NETWORK, ResendResult.FAILED -> "Kunde inte skicka en ny länk. Kontrollera uppkopplingen och försök igen."
    }
}

/** The strings for a BCP 47 tag (`navigator.language`): Swedish for `sv*`, else English, the app's fallback. */
fun stringsFor(languageTag: String): Strings =
    if (languageTag.lowercase().let { it == "sv" || it.startsWith("sv-") }) Swedish else English
