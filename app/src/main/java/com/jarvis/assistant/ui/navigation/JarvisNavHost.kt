package com.jarvis.assistant.ui.navigation

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.jarvis.assistant.di.AppContainer
import com.jarvis.assistant.domain.model.DefaultScreen
import com.jarvis.assistant.ui.chat.ChatScreen
import com.jarvis.assistant.ui.chat.ChatViewModel
import com.jarvis.assistant.ui.dashboard.AdvancedAssistantViewModel
import com.jarvis.assistant.ui.dashboard.DashboardScreen
import com.jarvis.assistant.ui.settings.AboutJarvisScreen
import com.jarvis.assistant.ui.settings.AiAssistantSettingsScreen
import com.jarvis.assistant.ui.settings.ApiKeySettingsScreen
import com.jarvis.assistant.ui.settings.ApiKeySettingsViewModel
import com.jarvis.assistant.ui.settings.AppearanceSettingsScreen
import com.jarvis.assistant.ui.settings.BackupAndRestoreScreen
import com.jarvis.assistant.ui.settings.ChatSettingsScreen
import com.jarvis.assistant.ui.settings.GeneralSettingsScreen
import com.jarvis.assistant.ui.settings.LanguageSettingsScreen
import com.jarvis.assistant.ui.settings.MemorySettingsScreen
import com.jarvis.assistant.ui.settings.NotificationSettingsScreen
import com.jarvis.assistant.ui.settings.PermissionsManagerScreen
import com.jarvis.assistant.ui.settings.PersonalitySettingsScreen
import com.jarvis.assistant.ui.settings.PrivacySecurityScreen
import com.jarvis.assistant.ui.settings.ResetSettingsScreen
import com.jarvis.assistant.ui.settings.SettingsDashboardScreen
import com.jarvis.assistant.ui.settings.SettingsViewModel
import com.jarvis.assistant.ui.settings.SpeechSettingsScreen
import com.jarvis.assistant.ui.settings.VoiceAssistantSettingsScreen
import com.jarvis.assistant.ui.tasks.TasksAndRemindersScreen
import com.jarvis.assistant.ui.tools.ToolsAndKnowledgeScreen
import com.jarvis.assistant.ui.voice.VoiceAssistantScreen
import com.jarvis.assistant.ui.voice.VoiceAssistantViewModel

object JarvisRoutes {
    const val DASHBOARD = "dashboard"
    const val CHAT = "chat"
    const val VOICE_ASSISTANT = "voice_assistant"
    const val TASKS_REMINDERS = "tasks_reminders"
    const val TOOLS_KNOWLEDGE = "tools_knowledge"
    const val SETTINGS_DASHBOARD = "settings_dashboard"
    const val SETTINGS_GENERAL = "settings_general"
    const val SETTINGS_AI = "settings_ai"
    const val SETTINGS_GEMINI_API = "settings_gemini_api"
    const val SETTINGS_CHAT = "settings_chat"
    const val SETTINGS_PERSONALITY = "settings_personality"
    const val SETTINGS_LANGUAGE = "settings_language"
    const val SETTINGS_VOICE = "settings_voice"
    const val SETTINGS_SPEECH = "settings_speech"
    const val SETTINGS_MEMORY = "settings_memory"
    const val SETTINGS_NOTIFICATIONS = "settings_notifications"
    const val SETTINGS_PRIVACY = "settings_privacy"
    const val SETTINGS_APPEARANCE = "settings_appearance"
    const val SETTINGS_PERMISSIONS = "settings_permissions"
    const val SETTINGS_ABOUT = "settings_about"
    const val SETTINGS_BACKUP = "settings_backup"
    const val SETTINGS_RESET = "settings_reset"
}

@Composable
fun JarvisNavHost(
    appContainer: AppContainer,
    initialScreen: DefaultScreen,
    animationsEnabled: Boolean
) {
    val navController = rememberNavController()
    val startRoute = remember {
        when (initialScreen) {
            DefaultScreen.DASHBOARD -> JarvisRoutes.DASHBOARD
            DefaultScreen.CHAT -> JarvisRoutes.CHAT
            DefaultScreen.VOICE -> JarvisRoutes.VOICE_ASSISTANT
            DefaultScreen.SETTINGS -> JarvisRoutes.SETTINGS_DASHBOARD
        }
    }

    val settingsViewModel: SettingsViewModel = viewModel(
        factory = SettingsViewModel.Factory(
            preferencesRepository = appContainer.preferencesRepository,
            apiKeyRepository = appContainer.apiKeyRepository,
            chatRepository = appContainer.chatRepository,
            memoryRepository = appContainer.memoryRepository
        )
    )

    val voiceViewModel: VoiceAssistantViewModel = viewModel(
        factory = VoiceAssistantViewModel.Factory(
            voiceSessionManager = appContainer.voiceSessionManager,
            geminiVoiceRepository = appContainer.geminiVoiceRepository,
            voiceSettingsRepository = appContainer.voiceSettingsRepository,
            apiKeyRepository = appContainer.apiKeyRepository,
            preferencesRepository = appContainer.preferencesRepository,
            wakeWordManager = appContainer.wakeWordManager,
            permissionManager = appContainer.voicePermissionManager
        )
    )

    val advancedViewModel: AdvancedAssistantViewModel = viewModel(
        factory = AdvancedAssistantViewModel.Factory(
            preferencesRepository = appContainer.preferencesRepository,
            apiKeyRepository = appContainer.apiKeyRepository,
            chatRepository = appContainer.chatRepository,
            taskRepository = appContainer.taskRepository,
            taskManager = appContainer.taskManager,
            reminderRepository = appContainer.reminderRepository,
            reminderScheduler = appContainer.reminderScheduler,
            automationManager = appContainer.automationManager,
            webSearchCredentialsRepository = appContainer.webSearchCredentialsRepository,
            webSearchRepository = appContainer.webSearchRepository,
            fileAssistantRepository = appContainer.fileAssistantRepository,
            voiceSessionManager = appContainer.voiceSessionManager,
            notificationHelper = appContainer.notificationHelper,
            networkChecker = appContainer.networkChecker
        )
    )

    NavHost(
        navController = navController,
        startDestination = startRoute,
        enterTransition = { if (animationsEnabled) fadeIn() else EnterTransition.None },
        exitTransition = { if (animationsEnabled) fadeOut() else ExitTransition.None }
    ) {
        composable(route = JarvisRoutes.DASHBOARD) {
            DashboardScreen(
                viewModel = advancedViewModel,
                onOpenChat = {
                    navController.navigate(JarvisRoutes.CHAT) { launchSingleTop = true }
                },
                onOpenVoice = {
                    navController.navigate(JarvisRoutes.VOICE_ASSISTANT) { launchSingleTop = true }
                },
                onOpenTasksAndReminders = {
                    navController.navigate(JarvisRoutes.TASKS_REMINDERS) { launchSingleTop = true }
                },
                onOpenWebSearchAndDocs = {
                    navController.navigate(JarvisRoutes.TOOLS_KNOWLEDGE) { launchSingleTop = true }
                },
                onOpenSettings = {
                    navController.navigate(JarvisRoutes.SETTINGS_DASHBOARD) { launchSingleTop = true }
                },
                onOpenApiKeySettings = {
                    navController.navigate(JarvisRoutes.SETTINGS_GEMINI_API) { launchSingleTop = true }
                }
            )
        }

        composable(route = JarvisRoutes.CHAT) {
            val chatViewModel: ChatViewModel = viewModel(
                factory = ChatViewModel.Factory(
                    chatRepository = appContainer.chatRepository,
                    apiKeyRepository = appContainer.apiKeyRepository,
                    preferencesRepository = appContainer.preferencesRepository
                )
            )
            ChatScreen(
                viewModel = chatViewModel,
                onOpenVoiceAssistant = {
                    navController.navigate(JarvisRoutes.VOICE_ASSISTANT) {
                        launchSingleTop = true
                    }
                },
                onOpenSettings = {
                    navController.navigate(JarvisRoutes.SETTINGS_DASHBOARD) {
                        launchSingleTop = true
                    }
                },
                onOpenApiKeySettings = {
                    navController.navigate(JarvisRoutes.SETTINGS_GEMINI_API) {
                        launchSingleTop = true
                    }
                },
                onOpenConversations = {
                    navController.navigate(JarvisRoutes.SETTINGS_CHAT) {
                        launchSingleTop = true
                    }
                },
                onSpeakMessage = { text ->
                    voiceViewModel.speakMessage(text)
                },
                onOpenDashboard = {
                    navController.navigate(JarvisRoutes.DASHBOARD) { launchSingleTop = true }
                },
                onOpenTasks = {
                    navController.navigate(JarvisRoutes.TASKS_REMINDERS) { launchSingleTop = true }
                },
                onOpenTools = {
                    navController.navigate(JarvisRoutes.TOOLS_KNOWLEDGE) { launchSingleTop = true }
                }
            )
        }

        composable(route = JarvisRoutes.VOICE_ASSISTANT) {
            VoiceAssistantScreen(
                viewModel = voiceViewModel,
                onReturnToChat = {
                    if (!navController.popBackStack(JarvisRoutes.CHAT, inclusive = false)) {
                        navController.navigate(JarvisRoutes.CHAT) {
                            launchSingleTop = true
                        }
                    }
                },
                onOpenVoiceSettings = {
                    navController.navigate(JarvisRoutes.SETTINGS_VOICE) { launchSingleTop = true }
                },
                onOpenChatSettings = {
                    navController.navigate(JarvisRoutes.SETTINGS_CHAT) { launchSingleTop = true }
                },
                onOpenGeneralSettings = {
                    navController.navigate(JarvisRoutes.SETTINGS_DASHBOARD) { launchSingleTop = true }
                },
                onOpenApiKeySettings = {
                    navController.navigate(JarvisRoutes.SETTINGS_GEMINI_API) { launchSingleTop = true }
                },
                onOpenAppearanceSettings = {
                    navController.navigate(JarvisRoutes.SETTINGS_APPEARANCE) { launchSingleTop = true }
                },
                onOpenDashboard = {
                    navController.navigate(JarvisRoutes.DASHBOARD) { launchSingleTop = true }
                },
                onOpenTasksAndReminders = {
                    navController.navigate(JarvisRoutes.TASKS_REMINDERS) { launchSingleTop = true }
                },
                onOpenWebSearchAndDocs = {
                    navController.navigate(JarvisRoutes.TOOLS_KNOWLEDGE) { launchSingleTop = true }
                },
                onOpenMemorySettings = {
                    navController.navigate(JarvisRoutes.SETTINGS_MEMORY) { launchSingleTop = true }
                }
            )
        }

        composable(route = JarvisRoutes.TASKS_REMINDERS) {
            TasksAndRemindersScreen(
                viewModel = advancedViewModel,
                onNavigateBack = {
                    if (!navController.popBackStack()) {
                        navController.navigate(JarvisRoutes.DASHBOARD) { launchSingleTop = true }
                    }
                },
                onNavigateRoute = { route ->
                    navController.navigate(route) { launchSingleTop = true }
                }
            )
        }

        composable(route = JarvisRoutes.TOOLS_KNOWLEDGE) {
            ToolsAndKnowledgeScreen(
                viewModel = advancedViewModel,
                onNavigateBack = {
                    if (!navController.popBackStack()) {
                        navController.navigate(JarvisRoutes.DASHBOARD) { launchSingleTop = true }
                    }
                }
            )
        }

        composable(route = JarvisRoutes.SETTINGS_DASHBOARD) {
            SettingsDashboardScreen(
                viewModel = settingsViewModel,
                onNavigateBack = {
                    if (!navController.popBackStack()) {
                        navController.navigate(JarvisRoutes.CHAT) {
                            popUpTo(JarvisRoutes.SETTINGS_DASHBOARD) { inclusive = true }
                        }
                    }
                },
                onNavigateToCategory = { route ->
                    navController.navigate(route) { launchSingleTop = true }
                }
            )
        }

        composable(route = JarvisRoutes.SETTINGS_GENERAL) {
            GeneralSettingsScreen(
                viewModel = settingsViewModel,
                onNavigateBack = { navController.popBackStack() }
            )
        }

        composable(route = JarvisRoutes.SETTINGS_AI) {
            AiAssistantSettingsScreen(
                viewModel = settingsViewModel,
                onNavigateBack = { navController.popBackStack() }
            )
        }

        composable(route = JarvisRoutes.SETTINGS_GEMINI_API) {
            val apiKeyViewModel: ApiKeySettingsViewModel = viewModel(
                factory = ApiKeySettingsViewModel.Factory(
                    apiKeyRepository = appContainer.apiKeyRepository,
                    preferencesRepository = appContainer.preferencesRepository
                )
            )
            ApiKeySettingsScreen(
                viewModel = apiKeyViewModel,
                onNavigateBack = { navController.popBackStack() }
            )
        }

        composable(route = JarvisRoutes.SETTINGS_CHAT) {
            ChatSettingsScreen(
                viewModel = settingsViewModel,
                onNavigateBack = { navController.popBackStack() },
                onOpenChat = {
                    navController.navigate(JarvisRoutes.CHAT) {
                        popUpTo(JarvisRoutes.CHAT) { inclusive = true }
                        launchSingleTop = true
                    }
                }
            )
        }

        composable(route = JarvisRoutes.SETTINGS_PERSONALITY) {
            PersonalitySettingsScreen(
                viewModel = settingsViewModel,
                onNavigateBack = { navController.popBackStack() }
            )
        }

        composable(route = JarvisRoutes.SETTINGS_LANGUAGE) {
            LanguageSettingsScreen(
                viewModel = settingsViewModel,
                onNavigateBack = { navController.popBackStack() }
            )
        }

        composable(route = JarvisRoutes.SETTINGS_VOICE) {
            VoiceAssistantSettingsScreen(
                viewModel = settingsViewModel,
                voiceViewModel = voiceViewModel,
                onNavigateBack = { navController.popBackStack() },
                onOpenVoiceAssistant = {
                    navController.navigate(JarvisRoutes.VOICE_ASSISTANT) { launchSingleTop = true }
                }
            )
        }

        composable(route = JarvisRoutes.SETTINGS_SPEECH) {
            SpeechSettingsScreen(
                viewModel = settingsViewModel,
                voiceViewModel = voiceViewModel,
                onNavigateBack = { navController.popBackStack() },
                onOpenVoiceAssistant = {
                    navController.navigate(JarvisRoutes.VOICE_ASSISTANT) { launchSingleTop = true }
                }
            )
        }

        composable(route = JarvisRoutes.SETTINGS_MEMORY) {
            MemorySettingsScreen(
                viewModel = settingsViewModel,
                onNavigateBack = { navController.popBackStack() }
            )
        }

        composable(route = JarvisRoutes.SETTINGS_NOTIFICATIONS) {
            NotificationSettingsScreen(
                viewModel = settingsViewModel,
                onNavigateBack = { navController.popBackStack() }
            )
        }

        composable(route = JarvisRoutes.SETTINGS_PRIVACY) {
            PrivacySecurityScreen(
                viewModel = settingsViewModel,
                onNavigateBack = { navController.popBackStack() },
                onOpenGeminiApiSettings = {
                    navController.navigate(JarvisRoutes.SETTINGS_GEMINI_API) { launchSingleTop = true }
                },
                onOpenPermissions = {
                    navController.navigate(JarvisRoutes.SETTINGS_PERMISSIONS) { launchSingleTop = true }
                }
            )
        }

        composable(route = JarvisRoutes.SETTINGS_APPEARANCE) {
            AppearanceSettingsScreen(
                viewModel = settingsViewModel,
                onNavigateBack = { navController.popBackStack() }
            )
        }

        composable(route = JarvisRoutes.SETTINGS_PERMISSIONS) {
            PermissionsManagerScreen(
                onNavigateBack = { navController.popBackStack() }
            )
        }

        composable(route = JarvisRoutes.SETTINGS_ABOUT) {
            AboutJarvisScreen(
                viewModel = settingsViewModel,
                onNavigateBack = { navController.popBackStack() }
            )
        }

        composable(route = JarvisRoutes.SETTINGS_BACKUP) {
            BackupAndRestoreScreen(
                viewModel = settingsViewModel,
                onNavigateBack = { navController.popBackStack() }
            )
        }

        composable(route = JarvisRoutes.SETTINGS_RESET) {
            ResetSettingsScreen(
                viewModel = settingsViewModel,
                onNavigateBack = { navController.popBackStack() }
            )
        }
    }
}
