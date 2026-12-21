    package com.yusufteker.planora

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import io.github.aakira.napier.Napier
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.debounce
import androidx.compose.runtime.setValue
import com.yusufteker.planora.core.ui.components.clearFocusOnTap
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.ui.NavDisplay
import com.yusufteker.planora.core.domain.usecase.RegisterFcmTokenUseCase
import com.yusufteker.planora.core.navigation.LocalNavigator
import com.yusufteker.planora.core.navigation.Navigator
import com.yusufteker.planora.core.navigation.Screen
import com.yusufteker.planora.core.navigation.DeepLinkManager
import com.yusufteker.planora.core.preferences.SessionPreferences
import com.yusufteker.planora.core.preferences.ThemePreferences
import com.yusufteker.planora.core.preferences.defaultSecondary
import com.yusufteker.planora.core.snackbar.SnackbarManager
import com.yusufteker.planora.core.theme.PlanoraTheme
import com.yusufteker.planora.feature.auth.presentation.login.LoginScreen
import com.yusufteker.planora.feature.auth.presentation.login.LoginViewModel
import com.yusufteker.planora.feature.auth.presentation.onboarding.OnboardingScreen
import com.yusufteker.planora.feature.auth.presentation.onboarding.OnboardingViewModel
import com.yusufteker.planora.feature.auth.presentation.register.RegisterScreen
import com.yusufteker.planora.feature.auth.presentation.register.RegisterViewModel
import com.yusufteker.planora.feature.auth.presentation.splash.SplashScreen
import com.yusufteker.planora.feature.auth.presentation.splash.SplashViewModel
import com.yusufteker.planora.feature.home.presentation.create_post.CreatePostScreen
import com.yusufteker.planora.feature.home.presentation.create_post.CreatePostViewModel
import com.yusufteker.planora.feature.home.presentation.event_detail.EventDetailEvent
import com.yusufteker.planora.feature.home.presentation.event_detail.EventDetailScreen
import com.yusufteker.planora.feature.home.presentation.event_detail.EventDetailViewModel
import com.yusufteker.planora.feature.home.presentation.event_editor.EventEditorEvent
import com.yusufteker.planora.feature.home.presentation.event_editor.EventEditorScreen
import com.yusufteker.planora.feature.home.presentation.event_editor.EventEditorViewModel
import com.yusufteker.planora.feature.home.presentation.task_detail.TaskDetailEvent
import com.yusufteker.planora.feature.home.presentation.task_detail.TaskDetailScreen
import com.yusufteker.planora.feature.home.presentation.task_detail.TaskDetailViewModel
import com.yusufteker.planora.feature.home.presentation.main.MainScreen
import com.yusufteker.planora.feature.home.presentation.pending_posts.PendingPostsScreen
import com.yusufteker.planora.feature.home.presentation.pending_posts.PendingPostsViewModel
import com.yusufteker.planora.feature.home.presentation.plan_room_detail.PlanRoomDetailEvent
import com.yusufteker.planora.feature.home.presentation.plan_room_detail.PlanRoomDetailScreen
import com.yusufteker.planora.feature.home.presentation.plan_room_detail.PlanRoomDetailViewModel
import com.yusufteker.planora.feature.home.presentation.search.SearchUsersScreen
import com.yusufteker.planora.feature.home.presentation.search.SearchUsersViewModel
import com.yusufteker.planora.feature.home.presentation.task_editor.TaskEditorEvent
import com.yusufteker.planora.feature.home.presentation.task_editor.TaskEditorScreen
import com.yusufteker.planora.feature.home.presentation.task_editor.TaskEditorViewModel
import com.yusufteker.planora.feature.home.presentation.global_search.GlobalSearchScreen
import com.yusufteker.planora.feature.home.presentation.global_search.GlobalSearchViewModel
import org.koin.compose.getKoin
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlin.time.Duration.Companion.milliseconds

private const val USER_ID_LOADING = "__PLANORA_USER_ID_LOADING__"

/**
 * Root composable for the Planora application.
 *
 * Sets up:
 * - PlanoraTheme (with automatic dark mode)
 * - Navigation 3 (NavDisplay with user-owned back stack)
 * - Screen routing to feature composables
 *
 * @param initialScreen Pre-resolved first destination (Android resolves this during the native
 *   SplashScreen on IO so no custom Compose splash is needed). When null (e.g. iOS), resolves
 *   immediately on IO with zero artificial delay.
 */
@OptIn(FlowPreview::class)
@Composable
fun App(initialScreen: Screen? = null) {
    val koin = getKoin()
    val themePreferences = koinInject<ThemePreferences>()
    val isDarkModePref by themePreferences.isDarkMode.collectAsStateWithLifecycle(initialValue = null)
    val themeColorPref by themePreferences.themeColor.collectAsState()
    val secondaryThemeColorPref by themePreferences.secondaryThemeColor.collectAsState()
    val isDark = isDarkModePref ?: isSystemInDarkTheme()

    PlanoraTheme(
        themeColor = themeColorPref,
        secondaryThemeColor = secondaryThemeColorPref,
        darkTheme = isDark
    ) {
        val snackbarManager = koinInject<SnackbarManager>()
        val snackbarHostState = remember { SnackbarHostState() }
        val activeMessage by snackbarManager.messages.collectAsStateWithLifecycle()

        LaunchedEffect(activeMessage) {
            activeMessage?.let { msg ->
                snackbarHostState.showSnackbar(msg.message)
                snackbarManager.clearMessage(msg.id)
            }
        }

        val sessionPreferences = koinInject<SessionPreferences>()
        val rawUserId by sessionPreferences.userIdFlow.collectAsStateWithLifecycle(initialValue = USER_ID_LOADING)
        val isUserIdLoaded = rawUserId != USER_ID_LOADING
        val userId: String? = if (isUserIdLoaded) rawUserId else sessionPreferences.cachedUserId
        val vmKey = userId ?: "guest"

        val appVersionViewModel = koinViewModel<com.yusufteker.planora.core.ui.version.AppVersionViewModel>()
        val updateStatus by appVersionViewModel.updateStatus.collectAsStateWithLifecycle()
        var isOptionalUpdateDismissed by remember { androidx.compose.runtime.mutableStateOf(false) }

        when (val status = updateStatus) {
            is com.yusufteker.planora.core.domain.usecase.UpdateStatus.ForceUpdateRequired -> {
                com.yusufteker.planora.core.ui.components.ForceUpdateDialog(
                    config = status.config,
                    isForceUpdate = true
                )
            }
            is com.yusufteker.planora.core.domain.usecase.UpdateStatus.OptionalUpdateAvailable -> {
                if (!isOptionalUpdateDismissed) {
                    com.yusufteker.planora.core.ui.components.ForceUpdateDialog(
                        config = status.config,
                        isForceUpdate = false,
                        onDismiss = { isOptionalUpdateDismissed = true }
                    )
                }
            }
            com.yusufteker.planora.core.domain.usecase.UpdateStatus.UpToDate -> { /* Up to date */ }
        }

        var resolvedInitialRoute by remember(initialScreen) {
            androidx.compose.runtime.mutableStateOf<Screen?>(initialScreen)
        }
        if (resolvedInitialRoute == null) {
            LaunchedEffect(Unit) {
                resolvedInitialRoute = withContext(Dispatchers.IO) {
                    val snapshot = sessionPreferences.getStartupSessionSnapshot()
                    val isLoggedIn = if (snapshot.isFirstRun) {
                        sessionPreferences.clearSession()
                        sessionPreferences.markAppAsRun()
                        false
                    } else {
                        sessionPreferences.getRefreshToken() != null
                    }
                    when {
                        snapshot.lastSeenOverviewIndex < OnboardingViewModel.TOTAL_PAGES -> Screen.Onboarding
                        isLoggedIn -> Screen.Main()
                        else -> Screen.Login
                    }
                }
            }
            androidx.compose.foundation.layout.Box(
                modifier = Modifier.fillMaxSize()
            )
            return@PlanoraTheme
        }

        val backStack = remember(resolvedInitialRoute) {
            mutableStateListOf<Screen>(resolvedInitialRoute!!)
        }
        val navigator = remember(backStack) { Navigator(backStack) }

        LaunchedEffect(navigator.backStack.lastOrNull()) {
            val currentScreen = navigator.backStack.lastOrNull()
            if (currentScreen != null) {
                val screenName = currentScreen::class.simpleName ?: "UnknownScreen"
                Napier.d("SCREEN: $screenName açıldı")
            }
        }

        // Lazy resolution: do not eagerly instantiate SQLite/HttpClient/Repositories during first frame
        LaunchedEffect(isUserIdLoaded, userId) {
            if (!isUserIdLoaded) return@LaunchedEffect
            if (userId != null) {
                withContext(Dispatchers.IO) {
                    val registerFcmTokenUseCase = koin.get<RegisterFcmTokenUseCase>()
                    val planRepository = koin.get<com.yusufteker.planora.feature.home.domain.repository.PlanRepository>()
                    val authRepository = koin.get<com.yusufteker.planora.feature.auth.domain.repository.AuthRepository>()
                    com.yusufteker.planora.core.utils.NotificationSyncBridge.setSyncHandler {
                        planRepository.fetchMyTasks()
                    }
                    com.yusufteker.planora.core.utils.NotificationSyncBridge.setRoomSyncHandler {
                        planRepository.fetchMyRooms()
                    }
                    try {
                        registerFcmTokenUseCase()
                    } catch (_: Exception) {
                    }
                    try {
                        authRepository.fetchMyProfile()
                    } catch (_: Exception) {
                        // Ignore network failure on startup sync
                    }
                }
            } else {
                val currentScreen = navigator.backStack.lastOrNull()
                if (currentScreen != null &&
                    currentScreen !is Screen.Splash &&
                    currentScreen !is Screen.Onboarding &&
                    currentScreen !is Screen.Login &&
                    currentScreen !is Screen.Register
                ) {
                    navigator.setRoot(Screen.Login)
                }
            }
        }

        // Observe all tasks and reschedule alarms on IO whenever the task list changes
        LaunchedEffect(isUserIdLoaded, userId) {
            if (!isUserIdLoaded) return@LaunchedEffect
            if (userId != null) {
                val planRepository = koin.get<com.yusufteker.planora.feature.home.domain.repository.PlanRepository>()
                val reminderManager = koin.get<com.yusufteker.planora.core.reminder.ReminderManager>()
                // Performans: debounce ile hızlı ardışık DB değişikliklerinde
                // gereksiz cancel+reschedule döngüsünü önle ve AlarmManager IPC'yi IO thread'de çalıştır
                planRepository.observeAllTasks()
                    .debounce(1000L.milliseconds)
                    .collect { tasks ->
                        withContext(Dispatchers.IO) {
                            reminderManager.scheduleAllReminders(tasks)
                        }
                    }
            } else if (resolvedInitialRoute !is Screen.Login && resolvedInitialRoute !is Screen.Onboarding) {
                // Only cancel reminders if transitioning out of a logged-in session
                val reminderManager = koin.get<com.yusufteker.planora.core.reminder.ReminderManager>()
                withContext(Dispatchers.IO) {
                    reminderManager.cancelAllReminders()
                }
            }
        }

        val deepLinkUrl by DeepLinkManager.deepLinkFlow.collectAsStateWithLifecycle(initialValue = "")
        val currentScreen = navigator.backStack.lastOrNull()
        LaunchedEffect(deepLinkUrl, userId, currentScreen) {
            if (deepLinkUrl.isNotEmpty() && userId != null && currentScreen is Screen.Main) { // Only handle if logged in
                Napier.d("DEEPLINK DEBUG: Conditions met! Parsing URL with UseCase...")
                val processDeepLinkUseCase = koin.get<com.yusufteker.planora.feature.home.domain.use_case.ProcessDeepLinkUseCase>()
                when (val result = processDeepLinkUseCase(deepLinkUrl)) {
                    is com.yusufteker.planora.feature.home.domain.use_case.DeepLinkResult.NavigateToEvent -> {
                        navigator.navigate(
                            Screen.EventDetail(
                                eventId = result.eventId,
                                planRoomId = result.planRoomId,
                                sharedTitle = result.sharedTitle,
                                sharedNote = result.sharedNote,
                                sharedDate = result.sharedDate,
                                sharedSender = result.sharedSender
                            )
                        )
                    }
                    is com.yusufteker.planora.feature.home.domain.use_case.DeepLinkResult.NavigateToTask -> {
                        if (result.taskId.isNullOrEmpty()) {
                            navigator.navigate(
                                Screen.TaskEditor(
                                    sharedTitle = result.sharedTitle,
                                    sharedNote = result.sharedNote,
                                    sharedDate = result.sharedDate,
                                    sharedSender = result.sharedSender
                                )
                            )
                        } else {
                            navigator.navigate(
                                Screen.TaskDetail(
                                    taskId = result.taskId,
                                    sharedTitle = result.sharedTitle,
                                    sharedNote = result.sharedNote,
                                    sharedDate = result.sharedDate,
                                    sharedSender = result.sharedSender
                                )
                            )
                        }
                    }
                    is com.yusufteker.planora.feature.home.domain.use_case.DeepLinkResult.NavigateToNote -> {
                        navigator.navigate(
                            Screen.NoteEditor(
                                noteId = result.noteId,
                                sharedNote = result.sharedNote,
                                sharedSender = result.sharedSender
                            )
                        )
                    }
                    is com.yusufteker.planora.feature.home.domain.use_case.DeepLinkResult.NavigateToRoom -> {
                        navigator.navigate(
                            Screen.PlanRoomDetail(
                                roomId = result.roomId
                            )
                        )
                    }
                    is com.yusufteker.planora.feature.home.domain.use_case.DeepLinkResult.NavigateToCalendar -> {
                        navigator.setRoot(Screen.Main(initialDestination = "Home"))
                    }
                    is com.yusufteker.planora.feature.home.domain.use_case.DeepLinkResult.NavigateToPlanRooms -> {
                        navigator.setRoot(Screen.Main(initialDestination = "PlanRooms"))
                    }
                    is com.yusufteker.planora.feature.home.domain.use_case.DeepLinkResult.NavigateToPremium -> {
                        navigator.navigate(Screen.Premium)
                    }
                    com.yusufteker.planora.feature.home.domain.use_case.DeepLinkResult.InvalidOrIgnored -> {
                        Napier.d("DEEPLINK DEBUG: Invalid or Ignored deep link")
                    }
                }
                DeepLinkManager.consumeLink()
            }
        }

        CompositionLocalProvider(LocalNavigator provides navigator) {
            Scaffold(
                snackbarHost = { SnackbarHost(snackbarHostState) },
                modifier = Modifier
                    .fillMaxSize()
                    .clearFocusOnTap()
            ) { _ -> // paddingValues kullanılmıyor, iç sayfalarda insets kendileri hesaplanıyor
                NavDisplay(
                    modifier = Modifier.fillMaxSize(),
                    backStack = navigator.backStack,
                    onBack = { navigator.pop() },
                    entryProvider = entryProvider {
                    // ── Splash Graph ─────────────────────────
                    entry<Screen.Splash> {
                        val viewModel = koinViewModel<SplashViewModel>()
                        SplashScreen(
                            viewModel = viewModel
                        )
                    }

                    entry<Screen.Onboarding> {
                        val viewModel = koinViewModel<OnboardingViewModel>()
                        OnboardingScreen(
                            viewModel = viewModel
                        )
                    }

                    // ── Auth Graph ───────────────────────────
                    entry<Screen.Login> {
                        val viewModel = koinViewModel<LoginViewModel>()
                        LoginScreen(
                            viewModel = viewModel
                        )
                    }

                    entry<Screen.Register> {
                        val viewModel = koinViewModel<RegisterViewModel>()
                        RegisterScreen(
                            viewModel = viewModel
                        )
                    }

                    entry<Screen.ForgotPassword> {
                        val viewModel = koinViewModel<com.yusufteker.planora.feature.auth.presentation.forgot_password.ForgotPasswordViewModel>()
                        com.yusufteker.planora.feature.auth.presentation.forgot_password.ForgotPasswordScreen(
                            viewModel = viewModel
                        )
                    }

                    // ── Main Graph (Container for Bottom Navigation) ─────────

                    entry<Screen.Main> { screen ->
                        MainScreen(initialDestination = screen.initialDestination)
                    }

                    entry<Screen.AiChat> {
                        val viewModel = koinViewModel<com.yusufteker.planora.feature.home.presentation.aichat.AiChatViewModel>(key = vmKey)
                        com.yusufteker.planora.feature.home.presentation.aichat.AiChatScreen(
                            viewModel = viewModel,
                            onNavigateBack = { navigator.pop() },
                            onNavigateToPremium = { navigator.navigate(Screen.Premium) }
                        )
                    }

                    entry<Screen.PendingPosts> {
                        val viewModel = koinViewModel<PendingPostsViewModel>(key = vmKey)
                        PendingPostsScreen(
                            viewModel = viewModel,
                            onNavigateBack = { navigator.pop() },
                            onNavigateToEdit = { postId -> navigator.navigate(Screen.CreatePost(postId)) }
                        )
                    }

                    entry<Screen.SearchUsers> {
                        val viewModel = koinViewModel<SearchUsersViewModel>(key = vmKey)
                        SearchUsersScreen(viewModel)
                    }

                    entry<Screen.FollowList> { screen ->
                        val viewModel = koinViewModel<com.yusufteker.planora.feature.home.presentation.follow_list.FollowListViewModel>(key = vmKey)
                        com.yusufteker.planora.feature.home.presentation.follow_list.FollowListScreen(
                            viewModel = viewModel,
                            initialTab = screen.initialTab
                        )
                    }

                    entry<Screen.Profile> { screen ->
                        val viewModel = koinViewModel<com.yusufteker.planora.feature.home.presentation.profile.ProfileViewModel>(
                            key = "${vmKey}_profile_${screen.userId ?: "me"}"
                        )
                        com.yusufteker.planora.feature.home.presentation.profile.ProfileScreen(
                            viewModel = viewModel,
                            userId = screen.userId
                        )
                    }

                    entry<Screen.CreatePost> { screen ->
                        val viewModel = koinViewModel<CreatePostViewModel>(
                            key = screen.id.toString(),
                            parameters = { parametersOf(screen.postId) }
                        )
                        CreatePostScreen(
                            viewModel = viewModel,
                            onNavigateBack = { navigator.pop() }
                        )
                    }
                    
                    entry<Screen.PlanRoomDetail> { screen ->
                        val viewModel = koinViewModel<PlanRoomDetailViewModel>(
                            key = "${vmKey}_${screen.roomId}"
                        )
                        
                        // Set the room ID using a side effect when this composition starts
                        LaunchedEffect(screen.roomId) {
                            viewModel.onEvent(PlanRoomDetailEvent.LoadRoom(screen.roomId))
                        }
                        
                        PlanRoomDetailScreen(
                            viewModel = viewModel,
                            onNavigateBack = { navigator.pop() },
                            onNavigateToCreateTask = { roomId, initialDateMs -> navigator.navigate(Screen.TaskEditor(planRoomId = roomId, sharedDate = initialDateMs)) },
                            onNavigateToCreateEvent = { roomId, initialDateMs -> navigator.navigate(Screen.EventEditor(planRoomId = roomId, sharedDate = initialDateMs)) },
                            onNavigateToTaskEditor = { taskId -> navigator.navigate(Screen.TaskDetail(taskId = taskId, planRoomId = screen.roomId)) },
                            onNavigateToEventDetail = { eventId -> navigator.navigate(Screen.EventDetail(eventId = eventId, planRoomId = screen.roomId)) },
                            onNavigateToEventEditor = { eventId -> navigator.navigate(Screen.EventEditor(eventId = eventId, planRoomId = screen.roomId)) },
                            onNavigateToNoteEditor = { noteId -> navigator.navigate(Screen.NoteEditor(noteId = noteId, planRoomId = screen.roomId)) },
                            onNavigateToPremium = { navigator.navigate(Screen.Premium) }
                        )
                    }

                    entry<Screen.TaskDetail> { screen ->
                        val viewModel = koinViewModel<TaskDetailViewModel>(
                            key = "task_detail_${screen.taskId}_${screen.planRoomId}"
                        )
                        LaunchedEffect(screen.taskId, screen.planRoomId) {
                            viewModel.onEvent(TaskDetailEvent.OnLoadTask(
                                taskId = screen.taskId,
                                planRoomId = screen.planRoomId,
                                sharedTitle = screen.sharedTitle,
                                sharedNote = screen.sharedNote,
                                sharedDate = screen.sharedDate,
                                sharedSender = screen.sharedSender
                            ))
                        }
                        TaskDetailScreen(
                            viewModel = viewModel,
                            onNavigateBack = { navigator.pop() },
                            onNavigateToEditTask = { taskId, roomId -> navigator.navigate(Screen.TaskEditor(taskId = taskId, planRoomId = roomId)) },
                            onNavigateToCopyTask = { taskId, roomId -> navigator.navigate(Screen.TaskEditor(copyFromTaskId = taskId, planRoomId = roomId)) },
                            onNavigateToFocus = { id -> navigator.navigate(Screen.Focus(taskId = id)) },
                            onNavigateToCreateNote = { parentId -> navigator.navigate(Screen.NoteEditor(parentId = parentId, planRoomId = screen.planRoomId)) },
                            onNavigateToEditNote = { noteId -> navigator.navigate(Screen.NoteEditor(noteId = noteId, planRoomId = screen.planRoomId)) },
                            onNavigateToPlanRoom = { roomId -> navigator.navigate(Screen.PlanRoomDetail(roomId = roomId)) }
                        )
                    }

                    entry<Screen.TaskEditor> { screen ->
                        val viewModel = koinViewModel<TaskEditorViewModel>(
                            key = "task_editor_${screen.taskId}_${screen.copyFromTaskId}_${screen.planRoomId}_${screen.parentId}_${screen.sharedDate}"
                        )
                        LaunchedEffect(screen.taskId, screen.copyFromTaskId, screen.planRoomId, screen.parentId, screen.sharedTitle, screen.sharedDate) {
                            viewModel.onEvent(TaskEditorEvent.OnLoadTask(
                                taskId = screen.taskId, 
                                planRoomId = screen.planRoomId, 
                                parentId = screen.parentId,
                                sharedTitle = screen.sharedTitle,
                                sharedNote = screen.sharedNote,
                                sharedDate = screen.sharedDate,
                                sharedSender = screen.sharedSender,
                                copyFromTaskId = screen.copyFromTaskId
                            ))
                        }
                        TaskEditorScreen(
                            viewModel = viewModel,
                            onNavigateBack = { navigator.pop() },
                            onNavigateToFocus = { id -> navigator.navigate(Screen.Focus(taskId = id)) },
                            onNavigateToCreateNote = { parentId -> navigator.navigate(Screen.NoteEditor(parentId = parentId, planRoomId = screen.planRoomId)) },
                            onNavigateToEditNote = { noteId -> navigator.navigate(Screen.NoteEditor(noteId = noteId, planRoomId = screen.planRoomId)) },
                            onNavigateToPlanRoom = { roomId -> navigator.navigate(Screen.PlanRoomDetail(roomId = roomId)) },
                            autoFocusTitle = screen.taskId == null && screen.copyFromTaskId == null
                        )
                    }

                    entry<Screen.NoteEditor> { screen ->
                        val viewModel = koinViewModel<com.yusufteker.planora.feature.home.presentation.note_editor.NoteEditorViewModel>(
                            key = screen.noteId ?: "new_note_${screen.parentId}",
                            parameters = {parametersOf(screen.noteId, screen.planRoomId, screen.parentId) }
                        )
                        androidx.compose.runtime.LaunchedEffect(screen) {
                            viewModel.onEvent(com.yusufteker.planora.feature.home.presentation.note_editor.NoteEditorEvent.OnLoadNote(
                                noteId = screen.noteId, 
                                planRoomId = screen.planRoomId, 
                                parentId = screen.parentId,
                                sharedNote = screen.sharedNote,
                                sharedSender = screen.sharedSender
                            ))
                        }
                        com.yusufteker.planora.feature.home.presentation.note_editor.NoteEditorScreen(
                            viewModel = viewModel,
                            onNavigateBack = { navigator.pop() }
                        )
                    }

                    entry<Screen.EventDetail> { screen ->
                        val viewModel = koinViewModel<EventDetailViewModel>(
                            key = "event_detail_${screen.eventId}_${screen.planRoomId}"
                        )
                        LaunchedEffect(screen.eventId, screen.planRoomId) {
                            viewModel.onEvent(EventDetailEvent.OnLoadEvent(
                                eventId = screen.eventId, 
                                planRoomId = screen.planRoomId,
                                sharedTitle = screen.sharedTitle,
                                sharedNote = screen.sharedNote,
                                sharedDate = screen.sharedDate,
                                sharedSender = screen.sharedSender
                            ))
                        }
                        EventDetailScreen(
                            viewModel = viewModel,
                            onNavigateBack = { navigator.pop() },
                            onNavigateToEditEvent = { eventId, roomId -> navigator.navigate(Screen.EventEditor(eventId = eventId, planRoomId = roomId)) },
                            onNavigateToCopyEvent = { eventId, roomId -> navigator.navigate(Screen.EventEditor(copyFromEventId = eventId, planRoomId = roomId)) },
                            onNavigateToPlanRoom = { roomId -> navigator.navigate(Screen.PlanRoomDetail(roomId = roomId)) },
                            onNavigateToEditTask = { taskId -> navigator.navigate(Screen.TaskEditor(taskId = taskId, planRoomId = screen.planRoomId)) },
                            onNavigateToEditNote = { noteId -> navigator.navigate(Screen.NoteEditor(noteId = noteId, planRoomId = screen.planRoomId)) }
                        )
                    }

                    entry<Screen.EventEditor> { screen ->
                        val viewModel = koinViewModel<EventEditorViewModel>(
                            key = screen.eventId ?: "new_event_${screen.copyFromEventId}_${screen.sharedDate}",
                            parameters = { parametersOf(screen.eventId) }
                        )
                        LaunchedEffect(screen) {
                            viewModel.onEvent(EventEditorEvent.OnLoadEvent(
                                eventId = screen.eventId, 
                                planRoomId = screen.planRoomId,
                                sharedTitle = screen.sharedTitle,
                                sharedNote = screen.sharedNote,
                                sharedDate = screen.sharedDate,
                                sharedSender = screen.sharedSender,
                                copyFromEventId = screen.copyFromEventId
                            ))
                        }
                        EventEditorScreen(
                            viewModel = viewModel,
                            onNavigateBack = { navigator.pop() },
                            onNavigateToCreateTask = { parentId -> navigator.navigate(Screen.TaskEditor(parentId = parentId, planRoomId = screen.planRoomId, sharedDate = viewModel.state.value.startDateTimeMs)) },
                            onNavigateToCreateNote = { parentId -> navigator.navigate(Screen.NoteEditor(parentId = parentId, planRoomId = screen.planRoomId)) },
                            onNavigateToEditTask = { taskId -> navigator.navigate(Screen.TaskEditor(taskId = taskId, planRoomId = screen.planRoomId)) },
                            onNavigateToEditNote = { noteId -> navigator.navigate(Screen.NoteEditor(noteId = noteId, planRoomId = screen.planRoomId)) },
                            onNavigateToPlanRoom = { roomId -> navigator.navigate(Screen.PlanRoomDetail(roomId = roomId)) },
                            autoFocusTitle = screen.eventId == null && screen.copyFromEventId == null
                        )
                    }

                    entry<Screen.Focus> { screen ->
                        val viewModel = koinViewModel<com.yusufteker.planora.feature.home.presentation.focus.FocusViewModel>(key = vmKey)
                        com.yusufteker.planora.feature.home.presentation.focus.FocusScreen(
                            viewModel = viewModel,
                            taskId = screen.taskId,
                            onNavigateBack = { navigator.pop() }
                        )
                    }

                    entry<Screen.Premium> {
                        val viewModel = koinViewModel<com.yusufteker.planora.feature.home.presentation.premium.PremiumViewModel>(key = vmKey)
                        com.yusufteker.planora.feature.home.presentation.premium.PremiumScreen(
                            viewModel = viewModel,
                            onNavigateBack = { navigator.pop() },
                            onNavigateToComparison = { navigator.navigate(Screen.PlanComparison) }
                        )
                    }

                    entry<Screen.Trash> {
                        val viewModel = koinViewModel<com.yusufteker.planora.feature.home.presentation.trash.TrashViewModel>(key = vmKey)
                        com.yusufteker.planora.feature.home.presentation.trash.TrashScreen(
                            viewModel = viewModel,
                            onNavigateBack = { navigator.pop() }
                        )
                    }

                    entry<Screen.Analytics> {
                        val isPremium by sessionPreferences.isPremiumFlow.collectAsStateWithLifecycle(initialValue = null)
                        // Premium guard: free user'ı direkt Premium paywall'a yönlendir
                        LaunchedEffect(isPremium) {
                            if (isPremium == false) {
                                navigator.pop()
                                navigator.navigate(Screen.Premium)
                            }
                        }
                        if (isPremium != false) {
                            val viewModel = koinViewModel<com.yusufteker.planora.feature.home.presentation.analytics.AnalyticsViewModel>(key = vmKey)
                            com.yusufteker.planora.feature.home.presentation.analytics.AnalyticsScreen(
                                viewModel = viewModel,
                                onNavigateBack = { navigator.pop() },
                                onNavigateToPremium = { navigator.navigate(Screen.Premium) }
                            )
                        }
                    }

                    entry<Screen.PlanComparison> {
                        com.yusufteker.planora.feature.home.presentation.premium.PlanComparisonScreen(
                            onNavigateBack = { navigator.pop() },
                            onNavigateToPremium = { navigator.navigate(Screen.Premium) }
                        )
                    }

                    entry<Screen.CalendarImport> {
                        val viewModel = koinViewModel<com.yusufteker.planora.feature.home.presentation.calendar_import.CalendarImportViewModel>(key = vmKey)
                        com.yusufteker.planora.feature.home.presentation.calendar_import.CalendarImportScreen(
                            viewModel = viewModel,
                            onNavigateBack = { navigator.pop() }
                        )
                    }

                    entry<Screen.GlobalSearch> {
                        val viewModel = koinViewModel<GlobalSearchViewModel>()
                        GlobalSearchScreen(
                            viewModel = viewModel,
                            onNavigateBack = { navigator.pop() },
                            onNavigateToTaskEditor = { taskId -> navigator.navigate(Screen.TaskEditor(taskId = taskId)) },
                            onNavigateToEventEditor = { eventId -> navigator.navigate(Screen.EventEditor(eventId = eventId)) },
                            onNavigateToNoteEditor = { noteId -> navigator.navigate(Screen.NoteEditor(noteId = noteId)) },
                            onNavigateToRoomDetail = { roomId -> navigator.navigate(Screen.PlanRoomDetail(roomId = roomId)) }
                        )
                    }
                } // closes entryProvider
            )
            } // Close Scaffold
        }
    }
}
