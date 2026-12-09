package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.core.AccuracyDrillStore
import com.example.core.ApiKeyStoreRuntime
import com.example.core.FluencyDrillStore
import com.example.core.ImportedPhraseRuntime
import com.example.core.MonthlyCostCapRuntime
import com.example.core.ServiceProfileRuntime
import com.example.core.ServiceProfileType
import com.example.core.VocabularyBookStore
import com.example.core.configureAppCheck
import com.example.core.linkAnonymousAccountWithGoogle
import com.example.core.shouldClearSessionViewModels
import com.example.core.signOutUser
import com.example.data.ai.DirectGeminiRestClient
import com.example.data.ai.GeminiAiService
import com.example.data.audio.AudioPlayerManager
import com.example.data.audio.AudioRecorderManager
import com.example.data.audio.EXTRA_OPEN_EAR_TRAINING
import com.example.data.audio.EarTrainingRuntime
import com.example.data.audio.SessionAudioStore
import com.example.data.firestore.UsageLogRuntime
import com.example.data.firestore.VocaLabRepository
import com.example.data.model.CurriculumCatalog
import com.example.ui.MainTab
import com.example.ui.VocaLabViewModel
import com.example.ui.components.isSystemReducedMotionEnabled
import com.example.ui.tabFadeThroughTransitionSpec
import com.example.ui.screens.AccentStudioScreen
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.DialogueCoachScreen
import com.example.ui.screens.EarTrainingScreen
import com.example.ui.screens.ProfileScreen
import com.example.ui.screens.QuotaLedgerScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.VocabularyBookScreen
import com.example.ui.screens.VocabularyStudyOverlay
import com.example.ui.theme.VocaLabTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth

class MainActivity : ComponentActivity() {
    private var openEarTrainingTrigger by mutableStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure App Check with launch intent before any UI, ViewModels, or Firebase operations.
        configureAppCheck(this, intent)

        if (intent?.getBooleanExtra(EXTRA_OPEN_EAR_TRAINING, false) == true) {
            openEarTrainingTrigger += 1
        }

        enableEdgeToEdge()
        setContent {
            VocaLabTheme {
                VocaLabRoot(openEarTrainingTrigger = openEarTrainingTrigger)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(EXTRA_OPEN_EAR_TRAINING, false)) {
            openEarTrainingTrigger += 1
        }
    }
}

@Composable
private fun VocaLabRoot(openEarTrainingTrigger: Int) {
    val viewModelStoreOwner = LocalViewModelStoreOwner.current
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }
    // FirebaseUser is mutated in place by linkWithCredential, so profile changes need a revision.
    var accountRevision by remember { mutableIntStateOf(0) }

    DisposableEffect(viewModelStoreOwner) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            val nextUser = auth.currentUser
            if (shouldClearSessionViewModels(currentUser?.uid, nextUser?.uid)) {
                // The user ViewModel lives in the Activity store; signing out (or switching
                // account) must drop it so the next login gets fresh state and fresh listeners.
                viewModelStoreOwner?.viewModelStore?.clear()
            }
            currentUser = nextUser
            accountRevision += 1
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose {
            Firebase.auth.removeAuthStateListener(listener)
        }
    }

    val user = currentUser
    if (user == null) {
        AuthScreen(
            onAuthSuccess = {
                currentUser = Firebase.auth.currentUser
            }
        )
    } else {
        val uid = user.uid
        val revision = accountRevision
        val displayName = remember(user, revision) {
            user.displayName?.takeIf { it.isNotBlank() }
                ?: user.providerData.firstNotNullOfOrNull { it.displayName?.takeIf(String::isNotBlank) }
                ?: ""
        }
        val email = remember(user, revision) {
            user.email?.takeIf { it.isNotBlank() }
                ?: user.providerData.firstNotNullOfOrNull { it.email?.takeIf(String::isNotBlank) }
                ?: ""
        }
        val isAnonymous = remember(user, revision) { user.isAnonymous }
        key(uid) {
            VocaLabAuthenticatedShell(
                currentUserId = uid,
                userDisplayName = displayName,
                userEmail = email,
                isAnonymousAccount = isAnonymous,
                onAccountLinked = { accountRevision += 1 },
                openEarTrainingTrigger = openEarTrainingTrigger
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VocaLabAuthenticatedShell(
    currentUserId: String,
    userDisplayName: String,
    userEmail: String,
    isAnonymousAccount: Boolean,
    onAccountLinked: () -> Unit,
    openEarTrainingTrigger: Int
) {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    remember(appContext) {
        CurriculumCatalog.load(appContext)
        true
    }

    val viewModel: VocaLabViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val apiKeyStore = ApiKeyStoreRuntime.store(appContext)
                val serviceProfileStore = ServiceProfileRuntime.store(appContext)
                val monthlyCostCapStore = MonthlyCostCapRuntime.store(appContext)
                val monthlyCostCapGuard = MonthlyCostCapRuntime.guard(appContext)
                VocaLabViewModel(
                    appContext = appContext,
                    userId = currentUserId,
                    repository = VocaLabRepository(appContext),
                    apiKeyStore = apiKeyStore,
                    serviceProfileStore = serviceProfileStore,
                    aiService = GeminiAiService(
                        apiKeyStore = apiKeyStore,
                        directClient = DirectGeminiRestClient(
                            profileProvider = { type -> serviceProfileStore.resolveProfile(type) }
                        ),
                        costCapGuard = monthlyCostCapGuard
                    ),
                    recorder = AudioRecorderManager(),
                    player = AudioPlayerManager(appContext, EarTrainingRuntime.ttsCache(appContext)),
                    sessionAudioStore = SessionAudioStore(appContext),
                    fluencyDrillStore = FluencyDrillStore(appContext),
                    accuracyDrillStore = AccuracyDrillStore(appContext),
                    vocabularyBookStore = VocabularyBookStore(appContext),
                    importedPhraseStore = ImportedPhraseRuntime.store(appContext),
                    monthlyCostCapStore = monthlyCostCapStore,
                    monthlyCostCapGuard = monthlyCostCapGuard,
                    usageLogRecorder = UsageLogRuntime.recorder(appContext)
                )
            }
        }
    )

    val selectedTab by viewModel.selectedTab.collectAsStateWithLifecycle()
    val showSettings by viewModel.showSettings.collectAsStateWithLifecycle()
    val showQuotaLedger by viewModel.showQuotaLedger.collectAsStateWithLifecycle()
    val showVocabularyBook by viewModel.showVocabularyBook.collectAsStateWithLifecycle()
    val fluencyDrillSession by viewModel.fluencyDrillSession.collectAsStateWithLifecycle()
    val accuracyDrillSession by viewModel.accuracyDrillSession.collectAsStateWithLifecycle()
    val vocabularyStudySession by viewModel.vocabularyStudySession.collectAsStateWithLifecycle()
    val isQuotaLedgerOpen = showQuotaLedger
    val isSettingsOpen = showSettings && !isQuotaLedgerOpen
    val isVocabularyBookOpen = showVocabularyBook && selectedTab == MainTab.PROFILE && !isSettingsOpen && !isQuotaLedgerOpen
    val isVocabularyStudyOpen = vocabularyStudySession != null && isVocabularyBookOpen
    val isDrillOverlayOpen = (fluencyDrillSession != null || accuracyDrillSession != null) && selectedTab == MainTab.ACCENT && !isSettingsOpen && !isQuotaLedgerOpen
    val hidePrimaryChrome = isDrillOverlayOpen || isQuotaLedgerOpen || isSettingsOpen || isVocabularyBookOpen
    val toastMessage by viewModel.toastMessage.collectAsStateWithLifecycle()
    val costCapViolation by viewModel.costCapViolation.collectAsStateWithLifecycle()
    val apiKeyRequiredNotice by viewModel.apiKeyRequiredNotice.collectAsStateWithLifecycle()
    var linkingGoogleAccount by remember { mutableStateOf(false) }
    var linkGoogleAccountError by remember { mutableStateOf<String?>(null) }

    apiKeyRequiredNotice?.let { notice ->
        AlertDialog(
            onDismissRequest = { viewModel.dismissApiKeyRequiredNotice() },
            title = { Text("尚未绑定 API Key") },
            text = { Text(notice) },
            confirmButton = {
                Button(
                    onClick = { viewModel.openApiKeyBindingFromNotice() },
                    modifier = Modifier.testTag("api_key_required_bind_button")
                ) {
                    Text("去绑定")
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.dismissApiKeyRequiredNotice() }) {
                    Text("稍后")
                }
            },
            modifier = Modifier.testTag("api_key_required_dialog")
        )
    }

    costCapViolation?.let { violation ->
        AlertDialog(
            onDismissRequest = { viewModel.dismissCostCapViolation() },
            title = { Text("月度费用已达上限") },
            text = { Text(violation.message) },
            confirmButton = {
                Button(
                    onClick = { viewModel.openMonthlyCostCapSettings() },
                    modifier = Modifier.testTag("cost_cap_alert_open_settings_button")
                ) {
                    Text("去设置调整")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { viewModel.dismissCostCapViolation() },
                    modifier = Modifier.testTag("cost_cap_alert_dismiss_button")
                ) {
                    Text("知道了")
                }
            },
            modifier = Modifier.testTag("cost_cap_exceeded_dialog")
        )
    }

    LaunchedEffect(openEarTrainingTrigger) {
        if (openEarTrainingTrigger > 0) {
            viewModel.selectTab(MainTab.EAR_TRAINING)
        }
    }

    BackHandler(enabled = isQuotaLedgerOpen) {
        viewModel.closeQuotaLedger()
    }

    BackHandler(enabled = isSettingsOpen) {
        viewModel.closeSettings()
    }

    BackHandler(enabled = isVocabularyBookOpen && !isVocabularyStudyOpen) {
        viewModel.closeVocabularyBook()
    }

    val snackbarHostState = remember { SnackbarHostState() }
    val tabStateHolder = rememberSaveableStateHolder()
    LaunchedEffect(toastMessage) {
        val msg = toastMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearToast()
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavRail = maxWidth >= 700.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            topBar = {
                if (!isDrillOverlayOpen && !isVocabularyStudyOpen) {
                    TopAppBar(
                        title = {
                            Text(
                                text = when {
                                    isQuotaLedgerOpen -> "额度与费用"
                                    isSettingsOpen -> "设置"
                                    isVocabularyBookOpen -> "生词本"
                                    else -> when (selectedTab) {
                                        MainTab.ACCENT -> "VocaLab"
                                        MainTab.DIALOGUE -> "情景对话"
                                        MainTab.EAR_TRAINING -> "磨耳朵"
                                        MainTab.PROFILE -> "复习"
                                    }
                                },
                                style = MaterialTheme.typography.headlineSmall
                            )
                        },
                        navigationIcon = {
                            if (isQuotaLedgerOpen) {
                                IconButton(
                                    onClick = { viewModel.closeQuotaLedger() },
                                    modifier = Modifier.testTag("quota_ledger_back_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                        contentDescription = "返回设置"
                                    )
                                }
                            } else if (isSettingsOpen) {
                                IconButton(
                                    onClick = { viewModel.closeSettings() },
                                    modifier = Modifier.testTag("settings_back_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                        contentDescription = "返回"
                                    )
                                }
                            } else if (isVocabularyBookOpen) {
                                IconButton(
                                    onClick = { viewModel.closeVocabularyBook() },
                                    modifier = Modifier.testTag("vocabulary_book_back_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                        contentDescription = "返回复习"
                                    )
                                }
                            }
                        },
                        actions = {
                            if (!hidePrimaryChrome) {
                                IconButton(
                                    onClick = { viewModel.openSettings() },
                                    modifier = Modifier.testTag("top_bar_settings_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Settings,
                                        contentDescription = "设置"
                                    )
                                }
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.background,
                            titleContentColor = MaterialTheme.colorScheme.onBackground
                        )
                    )
                }
            },
            bottomBar = {
                if (!useNavRail && !hidePrimaryChrome) {
                    Column {
                        HorizontalDivider(
                            thickness = 0.5.dp,
                            color = MaterialTheme.colorScheme.outlineVariant
                        )
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.background,
                            tonalElevation = 0.dp
                        ) {
                            MainTab.entries.forEach { tab ->
                                val selected = selectedTab == tab
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { viewModel.selectTab(tab) },
                                    icon = {
                                        Icon(
                                            imageVector = tabIcon(tab, selected),
                                            contentDescription = tab.labelZh
                                        )
                                    },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = MaterialTheme.colorScheme.primary,
                                        selectedTextColor = MaterialTheme.colorScheme.onBackground,
                                        indicatorColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                    ),
                                    modifier = Modifier.testTag("nav_tab_${tab.name.lowercase()}")
                                )
                            }
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useNavRail && !hidePrimaryChrome) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.background,
                        modifier = Modifier.fillMaxHeight()
                    ) {
                        MainTab.entries.forEach { tab ->
                            val selected = selectedTab == tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { viewModel.selectTab(tab) },
                                icon = {
                                    Icon(
                                        imageVector = tabIcon(tab, selected),
                                        contentDescription = tab.labelZh
                                    )
                                },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                    selectedTextColor = MaterialTheme.colorScheme.onBackground,
                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                ),
                                modifier = Modifier.testTag("nav_rail_${tab.name.lowercase()}")
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    contentAlignment = Alignment.TopCenter
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .widthIn(max = 760.dp)
                    ) {
                        when {
                            isQuotaLedgerOpen -> QuotaLedgerScreen(viewModel = viewModel)
                            isSettingsOpen -> SettingsScreen(
                                userDisplayName = userDisplayName,
                                userEmail = userEmail,
                                viewModel = viewModel,
                                onOpenQuotaLedger = { viewModel.openQuotaLedger() },
                                onSignOut = {
                                    signOutUser(
                                        credentialManager = credentialManager,
                                        scope = scope
                                    )
                                },
                                isAnonymousAccount = isAnonymousAccount,
                                linkingGoogleAccount = linkingGoogleAccount,
                                linkGoogleAccountError = linkGoogleAccountError,
                                onLinkGoogleAccount = {
                                    if (!linkingGoogleAccount) {
                                        linkingGoogleAccount = true
                                        linkGoogleAccountError = null
                                        linkAnonymousAccountWithGoogle(
                                            context = context,
                                            credentialManager = credentialManager,
                                            scope = scope,
                                            onLinked = {
                                                linkingGoogleAccount = false
                                                onAccountLinked()
                                                viewModel.onAccountLinked()
                                            },
                                            onError = { message ->
                                                linkingGoogleAccount = false
                                                linkGoogleAccountError = message
                                            },
                                            onCancelled = {
                                                linkingGoogleAccount = false
                                            }
                                        )
                                    }
                                },
                                onDismissLinkGoogleAccountError = { linkGoogleAccountError = null }
                            )
                            else -> AnimatedContent(
                                targetState = selectedTab,
                                modifier = Modifier.fillMaxSize(),
                                transitionSpec = {
                                    tabFadeThroughTransitionSpec(
                                        reducedMotion = isSystemReducedMotionEnabled(context)
                                    )
                                },
                                contentKey = { it },
                                label = "main_tab_fade_through"
                            ) { targetTab ->
                                tabStateHolder.SaveableStateProvider(key = targetTab) {
                                    when (targetTab) {
                                        MainTab.ACCENT -> AccentStudioScreen(viewModel = viewModel)
                                        MainTab.DIALOGUE -> DialogueCoachScreen(viewModel = viewModel)
                                        MainTab.EAR_TRAINING -> EarTrainingScreen(viewModel = viewModel)
                                        MainTab.PROFILE -> when {
                                            isVocabularyBookOpen && vocabularyStudySession != null -> {
                                                vocabularyStudySession?.let { activeSession ->
                                                    VocabularyStudyOverlay(
                                                        session = activeSession,
                                                        viewModel = viewModel,
                                                        onExit = { viewModel.exitVocabularyStudy() }
                                                    )
                                                }
                                            }
                                            isVocabularyBookOpen -> VocabularyBookScreen(viewModel = viewModel)
                                            else -> ProfileScreen(
                                                viewModel = viewModel,
                                                onOpenVocabularyBook = { viewModel.openVocabularyBook() }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun tabIcon(tab: MainTab, selected: Boolean): ImageVector = when (tab) {
    MainTab.ACCENT -> if (selected) Icons.Rounded.GraphicEq else Icons.Outlined.GraphicEq
    MainTab.DIALOGUE -> if (selected) Icons.Rounded.Forum else Icons.Outlined.Forum
    MainTab.EAR_TRAINING -> if (selected) Icons.Rounded.Headphones else Icons.Outlined.Headphones
    MainTab.PROFILE -> if (selected) Icons.Rounded.Person else Icons.Outlined.Person
}
