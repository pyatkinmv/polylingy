package com.polylingy.app

import com.polylingy.app.ui.LocalCoverImages
import com.polylingy.app.account.LocalAccount
import com.polylingy.app.account.LocalDevSignIn
import com.polylingy.app.account.SyncNotice
import com.polylingy.app.account.SignInGate
import com.polylingy.app.account.SignOutDialogs
import com.polylingy.app.account.LocalNow
import com.polylingy.app.ui.LocalCourseSheet
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.polylingy.app.ui.ErrorDialog
import androidx.compose.ui.text.TextStyle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.polylingy.app.library.LibraryScreen
import com.polylingy.app.library.LibraryViewModel
import com.polylingy.app.settings.SettingsScreen
import com.polylingy.app.settings.SettingsViewModel
import com.polylingy.app.course.CourseScreen
import com.polylingy.app.course.CourseViewModel
import com.polylingy.app.course.TopicScreen
import com.polylingy.app.course.UnitScreen
import com.polylingy.app.courses.CourseListScreen
import com.polylingy.app.courses.CourseListViewModel
import com.polylingy.app.study.StudyScreen
import com.polylingy.app.study.StudyViewModel
import com.polylingy.app.study.AdminScreen
import com.polylingy.app.study.TheoryScreen
import com.polylingy.app.ui.AppTheme
import com.polylingy.app.ui.LocalBuildNote
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.polylingy.content.compose.CourseContent
import com.polylingy.content.compose.PlayerDock
import com.polylingy.app.stats.StatisticsScreen
import com.polylingy.app.study.PracticeScreen
import com.polylingy.app.study.PracticeViewModel
import com.polylingy.app.stats.StatisticsViewModel
import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.serialization.Serializable
import kotlin.uuid.Uuid

private val log = KotlinLogging.logger {}

@Serializable
internal object CourseListRoute

/** Extra practice in a course, a unit ([unitId]) or a topic ([topicId]); apart from the plan. */
@Serializable
internal data class PracticeRoute(val courseId: String, val unitId: String? = null, val topicId: String? = null)

/** The library of courses on the server, next to the course list. */
@Serializable
internal object LibraryRoute

/** The statistics tab, next to the course list. */
@Serializable
internal object StatisticsRoute

@Serializable
internal data class CourseRoute(val courseId: String)

@Serializable
internal data class UnitRoute(val courseId: String, val unitId: String)

/** A topic that rests or is learned for good: when it comes back. */
@Serializable
internal data class TopicRoute(val courseId: String, val topicId: String)

/**
 * A unit's theory. [section] — scroll to it and light it up (opened by a link). [study] — the unit is starting:
 * the button under the theory goes on to the exercises, of [topicId] if set, keeping to [studyUnit] (null — the whole
 * course). [back] — opened from an exercise.
 */
@Serializable
internal data class TheoryRoute(
    val courseId: String,
    val unitId: String,
    val section: String? = null,
    val study: Boolean = false,
    val studyUnit: String? = null,
    val topicId: String? = null,
    val back: Boolean = false,
)

/** Exercises: from one topic the learner picked, else as the course's picker chooses (in one unit, or the whole course). */
@Serializable
internal data class StudyRoute(val courseId: String, val unitId: String? = null, val topicId: String? = null)

/** A unit's theory and all its exercises on one page, for reviewing a course; nothing is recorded. */
@Serializable
internal data class AdminRoute(val courseId: String, val unitId: String? = null, val topicId: String? = null)

/** The draft of a topic made by the AI from a text; its content lives in [AppContainer.topicMaker]. */
@Serializable
internal data class DraftRoute(val courseId: String)

/** The study settings of a course. */
@Serializable
internal data class SettingsRoute(val courseId: String)

/** Where a screen may go; screens never see the nav controller itself. */
class Navigator internal constructor(private val nav: NavHostController) {
    fun courses() {
        nav.popBackStack(CourseListRoute, inclusive = false)
    }

    /** The Library tab; from it, My Courses goes back to the list. */
    fun library() {
        log.info { "Opens the library" }
        nav.navigate(LibraryRoute) { launchSingleTop = true }
    }

    /** The statistics tab; from it, Courses goes back to the list. */
    fun statistics() {
        log.info { "Opens statistics" }
        nav.navigate(StatisticsRoute) { launchSingleTop = true }
    }

    fun course(courseId: Uuid) = go(CourseRoute(courseId.toString()))

    /** Extra practice over [scope] of the course; "Back" leads to where it was started. */
    fun practice(courseId: Uuid, scope: com.polylingy.core.study.PracticeScope) = go(
        when (scope) {
            com.polylingy.core.study.PracticeScope.Course -> PracticeRoute(courseId.toString())
            is com.polylingy.core.study.PracticeScope.Unit -> PracticeRoute(courseId.toString(), unitId = scope.unitId.toString())
            is com.polylingy.core.study.PracticeScope.Topic -> PracticeRoute(courseId.toString(), topicId = scope.topicId.toString())
        },
    )

    /** Back to the course screen already on the stack, or open it. */
    fun backToCourse(courseId: Uuid) {
        if (!nav.popBackStack<CourseRoute>(inclusive = false)) course(courseId)
    }

    fun unit(courseId: Uuid, unitId: Uuid) = go(UnitRoute(courseId.toString(), unitId.toString()))

    fun backToUnit(courseId: Uuid, unitId: Uuid) {
        if (!nav.popBackStack<UnitRoute>(inclusive = false)) unit(courseId, unitId)
    }

    fun topic(courseId: Uuid, topicId: Uuid) = go(TopicRoute(courseId.toString(), topicId.toString()))

    fun theory(courseId: Uuid, unitId: Uuid, section: Uuid? = null, back: Boolean = false) =
        go(TheoryRoute(courseId.toString(), unitId.toString(), section?.toString(), back = back))

    /** The theory of a unit that is starting, then the exercises, keeping to [studyUnit] (null — the whole course). */
    fun theoryThenStudy(courseId: Uuid, unitId: Uuid, studyUnit: Uuid?, topicId: Uuid?) =
        go(TheoryRoute(courseId.toString(), unitId.toString(), study = true, studyUnit = studyUnit?.toString(), topicId = topicId?.toString()))

    fun study(courseId: Uuid, unitId: Uuid?, topicId: Uuid? = null) =
        go(StudyRoute(courseId.toString(), unitId?.toString(), topicId?.toString()))

    /** From a theory page that starts a unit: the exercises replace the theory, so Back leads to where we came from. */
    fun studyInsteadOfTheory(courseId: Uuid, unitId: Uuid?, topicId: Uuid?) {
        nav.popBackStack()
        study(courseId, unitId, topicId)
    }

    fun admin(courseId: Uuid, unitId: Uuid? = null, topicId: Uuid? = null) = go(AdminRoute(courseId.toString(), unitId?.toString(), topicId?.toString()))

    /** The draft page of the topic being made. */
    fun draft(courseId: Uuid) = go(DraftRoute(courseId.toString()))

    fun settings(courseId: Uuid) = go(SettingsRoute(courseId.toString()))

    fun back() {
        nav.popBackStack()
    }

    private fun go(route: Any) {
        log.info { "Opens $route" }
        nav.navigate(route)
    }
}

@Composable
fun App(
    container: AppContainer,
    text: TextStyle = TextStyle.Default,
    onOpenLogs: (() -> Unit)? = null,
    buildNote: String? = null,
    devSignIn: Boolean = false,
    /** How selected text gets "Make a topic" in its right-click menu; the platform's own menu by default. */
    selectionMenu: com.polylingy.app.ai.SelectionMenu = com.polylingy.app.ai.NoSelectionMenu,
) {
    // A phone held upright is narrower than any desktop window can be (the window's minimum is 900 dp).
    val windowWidth = with(androidx.compose.ui.platform.LocalDensity.current) { androidx.compose.ui.platform.LocalWindowInfo.current.containerSize.width.toDp() }
    AppTheme(text) {
      CompositionLocalProvider(com.polylingy.app.ui.LocalCompact provides (windowWidth < 600.dp), LocalBuildNote provides buildNote, LocalDevSignIn provides devSignIn, LocalAccount provides container.accountController, LocalNow provides { container.clock.now().instant }, LocalCoverImages provides container.coverImages) {
        val error by ErrorReport.latest.collectAsState()
        error?.let { ErrorDialog(it.message, it.count, onOpenLogs, onDismiss = ErrorReport::dismiss) }
        val account = container.accountController
        val accountState by account.state.collectAsState()
        // Without an account there is no app, only the sign-in screen; leaving it disposes the screens, so they start fresh after signing in.
        if (container.signInRequired && accountState.session == null) SignInGate(account) else {
          val nav = rememberNavController()
          val go = remember(nav) { Navigator(nav) }
          // The docked player of a long recording sits under every screen: the sound goes on when the page is left, and so does its player.
          Column(Modifier.fillMaxSize()) {
          Box(Modifier.weight(1f)) {
          NavHost(nav, startDestination = CourseListRoute) {
              composable<CourseListRoute> {
                  CourseListScreen(
                      viewModel = viewModel {
                          CourseListViewModel(container.catalog, container.storage.courses, container.study, container.storage::brokenCourses, container.statistics::streak)
                      },
                      today = container.clock.now().localDate,
                      onOpen = go::course,
                      onSettings = go::settings,
                      onAdmin = { go.admin(it) },
                      onStatistics = go::statistics,
                      onLibrary = go::library,
                  )
              }
              composable<LibraryRoute> {
                  LibraryScreen(viewModel { LibraryViewModel(container.catalog, prepareCovers = container.coverImages::prepare) }, streak = container.statistics.streak(), onCourses = go::courses, onStatistics = go::statistics)
              }
              composable<StatisticsRoute> {
                  StatisticsScreen(viewModel { StatisticsViewModel(container.statistics, container.storage.courses) }, go)
              }
              composable<CourseRoute> { entry ->
                  val route = entry.toRoute<CourseRoute>()
                  val id = Uuid.parse(route.courseId)
                  CourseScreen(viewModel { CourseViewModel(container.study, id) }, container.clock, go)
              }
              composable<UnitRoute> { entry ->
                  val route = entry.toRoute<UnitRoute>()
                  val id = Uuid.parse(route.courseId)
                  val unitId = Uuid.parse(route.unitId)
                  UnitScreen(viewModel { CourseViewModel(container.study, id, scope = unitId) }, unitId, container.clock, go)
              }
              composable<TopicRoute> { entry ->
                  val route = entry.toRoute<TopicRoute>()
                  val id = Uuid.parse(route.courseId)
                  TopicScreen(viewModel { CourseViewModel(container.study, id) }, Uuid.parse(route.topicId), container.clock, go)
              }
              composable<TheoryRoute> { entry ->
                  val route = entry.toRoute<TheoryRoute>()
                  val course = container.storage.courses.get(Uuid.parse(route.courseId))
                  if (course != null) CourseLooked(container, course.id, selectionMenu) { TheoryScreen(
                      course = course,
                      unitId = Uuid.parse(route.unitId),
                      section = route.section?.let(Uuid::parse),
                      images = container.images(course.id),
                      onStart = if (route.study) ({ go.studyInsteadOfTheory(course.id, route.studyUnit?.let(Uuid::parse), route.topicId?.let(Uuid::parse)) }) else null,
                      onBack = if (route.back) go::back else null,
                      go = go,
                  ) }
              }
              composable<AdminRoute> { entry ->
                  val route = entry.toRoute<AdminRoute>()
                  val course = container.storage.courses.get(Uuid.parse(route.courseId))
                  if (course != null) CourseLooked(container, course.id, selectionMenu) {
                      AdminScreen(course, route.unitId?.let(Uuid::parse), route.topicId?.let(Uuid::parse), container.study, container.images(course.id), go)
                  }
              }
              composable<DraftRoute> { entry ->
                  val course = container.storage.courses.get(Uuid.parse(entry.toRoute<DraftRoute>().courseId))
                  if (course != null) CourseLooked(container, course.id, selectionMenu) {
                      com.polylingy.app.ai.DraftScreen(container.topicMaker, course, container.study, container.images(course.id), go)
                  }
              }
              composable<SettingsRoute> { entry ->
                  val courseId = Uuid.parse(entry.toRoute<SettingsRoute>().courseId)
                  SettingsScreen(viewModel { SettingsViewModel(container.study, container.clock, courseId) }, container.clock.now().localDate, go)
              }
              composable<PracticeRoute> { entry ->
                  val route = entry.toRoute<PracticeRoute>()
                  val courseId = Uuid.parse(route.courseId)
                  val scope = route.topicId?.let { com.polylingy.core.study.PracticeScope.Topic(Uuid.parse(it)) }
                      ?: route.unitId?.let { com.polylingy.core.study.PracticeScope.Unit(Uuid.parse(it)) }
                      ?: com.polylingy.core.study.PracticeScope.Course
                  CourseLooked(container, courseId, selectionMenu) {
                      PracticeScreen(
                          viewModel = viewModel { PracticeViewModel(container.study, courseId, scope) },
                          images = container.images(courseId),
                          today = container.clock.now().localDate,
                          go = go,
                      )
                  }
              }
              composable<StudyRoute> { entry ->
                  val route = entry.toRoute<StudyRoute>()
                  val courseId = Uuid.parse(route.courseId)
                  val unitId = route.unitId?.let(Uuid::parse)
                  CourseLooked(container, courseId, selectionMenu) {
                      StudyScreen(
                          viewModel = viewModel { StudyViewModel(container.study, courseId, unitId, route.topicId?.let(Uuid::parse)) },
                          images = container.images(courseId),
                          today = container.clock.now().localDate,
                          go = go,
                      )
                  }
              }
          }
          SyncNotice(container.accountController, Modifier.align(Alignment.BottomCenter))
          if (container.topicMaker.enabled) com.polylingy.app.ai.SavedMessage(container.topicMaker, go, Modifier.align(Alignment.BottomStart))
          }
          PlayerDock(container.nowPlaying, container.dockTitle)
          }
          if (container.topicMaker.enabled) com.polylingy.app.ai.TopicMakerDialog(container.topicMaker, go)
          SignOutDialogs(account)
        }
      }
    }
}

/** Content of one course: its sounds, annotations, palette and style. The palette paints only the sheet of the course ([Page]), not the app. */
@Composable
private fun CourseLooked(container: AppContainer, courseId: Uuid, selectionMenu: com.polylingy.app.ai.SelectionMenu, content: @Composable () -> Unit) {
    val look = container.look(courseId)
    // "Make a topic" is in the right-click menu of selected text only where it can work: a server with the AI, a signed-in person, a connection.
    val maker = container.topicMaker.takeIf { it.enabled }
    val account by container.accountController.state.collectAsState()
    val online = account.session != null && account.problem !is com.polylingy.client.SyncResult.Offline
    val onMake: ((String) -> Unit)? = if (maker != null && online) ({ selected -> maker.open(courseId, selected) }) else null
    selectionMenu.Provide(onMake) {
        CourseContent(container.audio(courseId), container.annotations(courseId), container.dockTitle, look.colors, look.style) {
            CompositionLocalProvider(LocalCourseSheet provides look.colors) { content() }
        }
    }
}
