package com.jarvis.assistant.di

import android.content.Context
import com.jarvis.assistant.data.assistant.AdvancedConversationManager
import com.jarvis.assistant.data.automation.AiCommandEngine
import com.jarvis.assistant.data.automation.AutomationManager
import com.jarvis.assistant.data.automation.PhoneAutomationBridge
import com.jarvis.assistant.data.background.BackgroundWorkManager
import com.jarvis.assistant.data.local.ApiKeyDataStore
import com.jarvis.assistant.data.local.UserPreferencesDataStore
import com.jarvis.assistant.data.local.db.JarvisDatabase
import com.jarvis.assistant.data.notifications.NotificationHelper
import com.jarvis.assistant.data.remote.DefaultGeminiModelProvider
import com.jarvis.assistant.data.remote.DirectGeminiGateway
import com.jarvis.assistant.data.remote.JarvisSystemPromptProvider
import com.jarvis.assistant.data.remote.NetworkModule
import com.jarvis.assistant.data.repository.AndroidNetworkChecker
import com.jarvis.assistant.data.repository.DataStoreUserPreferencesRepository
import com.jarvis.assistant.data.repository.FileAssistantRepositoryImpl
import com.jarvis.assistant.data.repository.GeminiChatRepository
import com.jarvis.assistant.data.repository.MemoryManager
import com.jarvis.assistant.data.repository.ReminderScheduler
import com.jarvis.assistant.data.repository.RoomAutomationAuditRepository
import com.jarvis.assistant.data.repository.RoomBackgroundWorkRepository
import com.jarvis.assistant.data.repository.RoomMemoryRepository
import com.jarvis.assistant.data.repository.RoomReminderRepository
import com.jarvis.assistant.data.repository.RoomSecurityEventRepository
import com.jarvis.assistant.data.repository.RoomTaskRepository
import com.jarvis.assistant.data.repository.SecureApiKeyRepository
import com.jarvis.assistant.data.repository.TaskManager
import com.jarvis.assistant.data.repository.WebSearchRepositoryImpl
import com.jarvis.assistant.data.security.BiometricAuthHelper
import com.jarvis.assistant.data.security.KeystoreCryptoManager
import com.jarvis.assistant.data.security.KeystoreWebSearchCredentialsRepository
import com.jarvis.assistant.data.security.SecurityManager
import com.jarvis.assistant.data.security.SecurityPinCrypto
import com.jarvis.assistant.domain.capability.AiModelProvider
import com.jarvis.assistant.domain.capability.LlmGateway
import com.jarvis.assistant.domain.model.ErrorCenter
import com.jarvis.assistant.domain.repository.ApiKeyRepository
import com.jarvis.assistant.domain.repository.AutomationAuditRepository
import com.jarvis.assistant.domain.repository.BackgroundWorkRepository
import com.jarvis.assistant.domain.repository.ChatRepository
import com.jarvis.assistant.domain.repository.FileAssistantRepository
import com.jarvis.assistant.domain.repository.MemoryRepository
import com.jarvis.assistant.domain.repository.ReminderRepository
import com.jarvis.assistant.domain.repository.SecurityEventRepository
import com.jarvis.assistant.domain.repository.TaskRepository
import com.jarvis.assistant.domain.repository.UserPreferencesRepository
import com.jarvis.assistant.domain.repository.WebSearchCredentialsRepository
import com.jarvis.assistant.domain.repository.WebSearchRepository
import com.jarvis.assistant.voice.AudioStateManager
import com.jarvis.assistant.voice.GeminiVoiceRepository
import com.jarvis.assistant.voice.SpeechRecognitionManager
import com.jarvis.assistant.voice.TextToSpeechManager
import com.jarvis.assistant.voice.VoiceCommandRouter
import com.jarvis.assistant.voice.VoicePermissionManager
import com.jarvis.assistant.voice.VoiceSessionManager
import com.jarvis.assistant.voice.VoiceSettingsRepository
import com.jarvis.assistant.voice.WakeWordManager
import com.jarvis.assistant.voice.WakeWordServiceController

class AppContainer(val appContext: Context) {

    private val moshi = NetworkModule.createMoshi()
    private val okHttpClient = NetworkModule.createOkHttpClient()

    private val database = JarvisDatabase.create(appContext)
    private val preferencesDataStore = UserPreferencesDataStore(appContext, moshi)
    private val apiKeyDataStore = ApiKeyDataStore(appContext, moshi)
    private val cryptoManager = KeystoreCryptoManager()
    val networkChecker = AndroidNetworkChecker(appContext)
    val errorCenter = ErrorCenter()

    val notificationHelper = NotificationHelper(appContext)
    val modelProvider: AiModelProvider = DefaultGeminiModelProvider()
    private val systemPromptProvider = JarvisSystemPromptProvider()

    val preferencesRepository: UserPreferencesRepository =
        DataStoreUserPreferencesRepository(preferencesDataStore)

    val memoryRepository: MemoryRepository =
        RoomMemoryRepository(database.memoryDao(), moshi)

    val memoryManager = MemoryManager(memoryRepository)

    // Episode 5 Persistence & Security Core
    val securityEventRepository: SecurityEventRepository =
        RoomSecurityEventRepository(database.securityEventDao())
    val automationAuditRepository: AutomationAuditRepository =
        RoomAutomationAuditRepository(database.automationAuditDao())
    val backgroundWorkRepository: BackgroundWorkRepository =
        RoomBackgroundWorkRepository(database.backgroundWorkDao())

    private val securityPinCrypto = SecurityPinCrypto(appContext)
    val biometricAuthHelper = BiometricAuthHelper(appContext)
    val securityManager = SecurityManager(
        pinCrypto = securityPinCrypto,
        biometricHelper = biometricAuthHelper,
        preferencesRepository = preferencesRepository,
        securityEventRepository = securityEventRepository,
        errorCenter = errorCenter,
        notificationHelper = notificationHelper
    )

    val llmGateway: LlmGateway = DirectGeminiGateway(
        baseOkHttpClient = okHttpClient,
        moshi = moshi
    )

    val apiKeyRepository: ApiKeyRepository = SecureApiKeyRepository(
        dataStore = apiKeyDataStore,
        cryptoManager = cryptoManager,
        llmGatewayProvider = { llmGateway },
        onSecurityEvent = { type, msg -> securityManager.recordSecurityEventAsync(type, msg) }
    )

    val chatRepository: ChatRepository = GeminiChatRepository(
        conversationDao = database.conversationDao(),
        llmGateway = llmGateway,
        apiKeyRepository = apiKeyRepository,
        preferencesRepository = preferencesRepository,
        memoryRepository = memoryRepository,
        systemPromptProvider = systemPromptProvider,
        networkChecker = networkChecker,
        notificationHelper = notificationHelper,
        moshi = moshi,
        errorCenter = errorCenter
    )

    val advancedConversationManager = AdvancedConversationManager(
        chatRepository = chatRepository,
        preferencesRepository = preferencesRepository
    )

    // Episode 4 Personal Assistant Modules
    val taskRepository: TaskRepository = RoomTaskRepository(database.taskDao())
    val taskManager = TaskManager(
        taskRepository = taskRepository,
        llmGateway = llmGateway,
        apiKeyRepository = apiKeyRepository,
        preferencesRepository = preferencesRepository,
        networkChecker = networkChecker
    )

    val reminderRepository: ReminderRepository = RoomReminderRepository(database.reminderDao())
    val reminderScheduler = ReminderScheduler(appContext)

    val webSearchCredentialsRepository: WebSearchCredentialsRepository =
        KeystoreWebSearchCredentialsRepository(appContext, cryptoManager)

    val webSearchRepository: WebSearchRepository = WebSearchRepositoryImpl(
        okHttpClient = okHttpClient,
        moshi = moshi,
        credentialsRepository = webSearchCredentialsRepository,
        preferencesRepository = preferencesRepository,
        llmGateway = llmGateway,
        apiKeyRepository = apiKeyRepository,
        networkChecker = networkChecker
    )

    val fileAssistantRepository: FileAssistantRepository = FileAssistantRepositoryImpl(
        documentDao = database.documentDao(),
        llmGateway = llmGateway,
        apiKeyRepository = apiKeyRepository,
        preferencesRepository = preferencesRepository,
        networkChecker = networkChecker
    )

    val automationManager = AutomationManager(
        taskRepository = taskRepository,
        reminderRepository = reminderRepository,
        reminderScheduler = reminderScheduler,
        chatRepository = chatRepository,
        memoryManager = memoryManager,
        preferencesRepository = preferencesRepository,
        notificationPermissionChecker = { notificationHelper.hasNotificationPermission() },
        automationAuditRepository = automationAuditRepository
    )

    // Episode 3 + 4 + 5 Voice, Wake Word & Automation Services
    val voicePermissionManager = VoicePermissionManager(appContext)
    val audioStateManager = AudioStateManager(appContext)
    val speechRecognitionManager = SpeechRecognitionManager(appContext, voicePermissionManager)
    val textToSpeechManager = TextToSpeechManager(appContext)
    val voiceCommandRouter = VoiceCommandRouter()
    val voiceSettingsRepository = VoiceSettingsRepository(preferencesRepository)
    val wakeWordServiceController = WakeWordServiceController(appContext, errorCenter)
    val wakeWordManager = WakeWordManager(wakeWordServiceController)
    val phoneAutomationBridge = PhoneAutomationBridge(appContext, errorCenter)

    val aiCommandEngine = AiCommandEngine(
        phoneAutomationBridge = phoneAutomationBridge,
        automationManager = automationManager,
        memoryManager = memoryManager,
        wakeWordServiceController = wakeWordServiceController,
        securityManager = securityManager,
        preferencesRepository = preferencesRepository,
        auditRepository = automationAuditRepository,
        errorCenter = errorCenter,
        apiKeyRepository = apiKeyRepository,
        llmGateway = llmGateway,
        networkChecker = networkChecker,
        moshi = moshi
    )

    val backgroundWorkManager = BackgroundWorkManager(
        context = appContext,
        repository = backgroundWorkRepository,
        errorCenter = errorCenter
    )

    val geminiVoiceRepository = GeminiVoiceRepository(
        chatRepository = chatRepository,
        apiKeyRepository = apiKeyRepository,
        preferencesRepository = preferencesRepository
    )

    val voiceSessionManager = VoiceSessionManager(
        speechRecognizer = speechRecognitionManager,
        ttsManager = textToSpeechManager,
        audioController = audioStateManager,
        commandRouter = voiceCommandRouter,
        geminiVoiceRepository = geminiVoiceRepository,
        voiceSettingsRepository = voiceSettingsRepository,
        wakeWordManager = wakeWordManager,
        automationManager = automationManager,
        webSearchRepository = webSearchRepository,
        phoneAutomationBridge = phoneAutomationBridge,
        aiCommandEngine = aiCommandEngine,
        wakeWordServiceController = wakeWordServiceController,
        securityManager = securityManager
    )
}
