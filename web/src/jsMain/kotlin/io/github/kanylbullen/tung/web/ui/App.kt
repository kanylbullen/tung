package io.github.kanylbullen.tung.web.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import io.github.kanylbullen.tung.web.WebContainer
import io.github.kanylbullen.tung.web.sync.Account
import kotlinx.browser.window
import org.jetbrains.compose.web.dom.A
import org.jetbrains.compose.web.dom.Div
import org.jetbrains.compose.web.dom.Nav
import org.jetbrains.compose.web.dom.P
import org.jetbrains.compose.web.dom.Span
import org.jetbrains.compose.web.dom.Text
import org.w3c.dom.events.Event

/** The screens by the location's hash: `#/` Home, `#/history` History, `#/workout` the workout in progress; back and forward work. */
enum class Route(val hash: String) {
    HOME("#/"),
    HISTORY("#/history"),
    WORKOUT("#/workout"),
    ROUTINES("#/routines"),
    PROGRESS("#/progress"),
    SETTINGS("#/settings"),
    ADMIN("#/settings/admin"),
    FEEDBACK("#/settings/feedback"),
    SUMMARY("#/summary"),
    EXERCISES("#/exercises"),
    PROGRAMS("#/programs"),
    IMPORT("#/import"),
    ASSISTANT("#/assistant"),
    ;

    companion object {
        fun of(hash: String): Route = entries.firstOrNull { it.hash == hash }
            // The longest prefix wins, so `#/settings/admin/users` is Server admin, not Settings.
            ?: entries.filter { it != HOME && hash.startsWith(it.hash + "/") }.maxByOrNull { it.hash.length }
            ?: HOME
    }
}

/** The one screen on show: loading, the sign-in, or Home and History once signed in. */
@Composable
fun App(container: WebContainer) {
    val strings = container.strings
    when (val phase = container.phase.collectAsState().value) {
        WebContainer.Phase.Loading -> Div({ classes("loading") }) { Text(strings.loading) }
        is WebContainer.Phase.Failed -> Div({ classes("screen") }) {
            Div({ classes("wordmark") }) { Text(strings.appName) }
            P({ classes("error"); attr("role", "alert") }) { Text(strings.storageUnavailable) }
            P({ classes("hint") }) { Text(phase.message) }
        }
        WebContainer.Phase.Ready -> {
            val account = container.settings.account.collectAsState().value
            // Weights are written when a screen is built, so a new unit rebuilds the screen (the choice is made in Settings).
            val unit = container.preferences.weightUnit.collectAsState().value
            key(unit) { if (account == null) SignInScreen(container) else SignedIn(container, account) }
        }
    }
}

@Composable
private fun SignedIn(container: WebContainer, account: Account) {
    var hash by remember { mutableStateOf(window.location.hash) }
    val route = Route.of(hash)
    DisposableEffect(Unit) {
        val listener: (Event) -> Unit = { hash = window.location.hash }
        window.addEventListener("hashchange", listener)
        onDispose { window.removeEventListener("hashchange", listener) }
    }
    val detailId = hash.removePrefix("#/history/").takeIf { hash.startsWith("#/history/") && it.isNotEmpty() }
    val routineId = hash.removePrefix("#/routines/").takeIf { hash.startsWith("#/routines/") && it.isNotEmpty() }
    val programId = hash.removePrefix("#/programs/").takeIf { hash.startsWith("#/programs/") && it.isNotEmpty() }
    val exerciseRoute = hash.removePrefix("#/exercises/").takeIf { hash.startsWith("#/exercises/") && it.isNotEmpty() }
    val summaryId = hash.removePrefix("#/summary/").takeIf { hash.startsWith("#/summary/") && it.isNotEmpty() }
    val progressId = hash.removePrefix("#/progress/").takeIf { hash.startsWith("#/progress/") && it.isNotEmpty() }
    val spoken = hash.takeIf { it.startsWith("#/assistant?ask=") }?.removePrefix("#/assistant?ask=")?.let { js("decodeURIComponent")(it) as String }
    when {
        spoken != null -> AssistantScreen(container, spoken)
        summaryId != null -> SummaryScreen(container, summaryId)
        exerciseRoute != null -> ExercisePageScreen(container, exerciseRoute)
        programId != null -> ProgramScreen(container, programId)
        route == Route.PROGRAMS -> ProgramsScreen(container)
        route == Route.EXERCISES -> ExercisesScreen(container, account)
        progressId != null -> ExerciseProgressScreen(container, progressId)
        route == Route.PROGRESS -> ProgressScreen(container, account)
        route == Route.ADMIN -> AdminScreen(container, account, hash)
        route == Route.FEEDBACK -> FeedbackScreen(container, account)
        route == Route.IMPORT -> ImportScreen(container)
        route == Route.ASSISTANT -> AssistantScreen(container)
        route == Route.SETTINGS -> SettingsScreen(container, account)
        detailId != null -> WorkoutDetailScreen(container, detailId)
        routineId != null -> RoutineScreen(container, routineId)
        route == Route.ROUTINES -> RoutinesScreen(container, account)
        route == Route.HOME -> HomeScreen(container, account)
        route == Route.HISTORY -> HistoryScreen(container, account)
        route == Route.WORKOUT -> WorkoutScreen(container)
    }
    val tab = when {
        detailId != null -> Route.HISTORY
        routineId != null || route == Route.PROGRAMS -> Route.ROUTINES
        progressId != null -> Route.PROGRESS
        else -> route
    }
    // The workout and the summary have their own bottom, as on the phone.
    if (route != Route.WORKOUT && route != Route.SETTINGS && route != Route.ADMIN && route != Route.FEEDBACK && route != Route.SUMMARY && route != Route.IMPORT && route != Route.ASSISTANT && spoken == null) BottomBar(tab, container)
}

/** Home · History, the phone's bottom bar; the current one in the accent, announced as the current page. */
@Composable
private fun BottomBar(current: Route, container: WebContainer) {
    val strings = container.strings
    Nav({ classes("bottom-bar") }) {
        listOf(
            Triple(Route.HOME, strings.home, Icons.HOME),
            Triple(Route.ROUTINES, strings.routines, Icons.LIST),
            Triple(Route.EXERCISES, strings.exercises, Icons.DUMBBELL),
            Triple(Route.HISTORY, strings.history, Icons.HISTORY),
            Triple(Route.PROGRESS, strings.progress, Icons.TRENDING_UP),
        ).forEach { (route, label, icon) ->
            A(href = route.hash, attrs = {
                classes("tab")
                if (route == current) {
                    classes("current")
                    attr("aria-current", "page")
                }
            }) {
                Icon(icon)
                Span({ classes("tab-label") }) { Text(label) }
            }
        }
    }
}
