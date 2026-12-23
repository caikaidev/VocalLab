package im.kaiye.vocalab

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import im.kaiye.vocalab.core.AccuracyDrillStore
import im.kaiye.vocalab.core.ApiKeyStoreRuntime
import im.kaiye.vocalab.core.AppThemeMode
import im.kaiye.vocalab.core.FluencyDrillStore
import im.kaiye.vocalab.core.ImportedPhraseRuntime
import im.kaiye.vocalab.core.MonthlyCostCapRuntime
import im.kaiye.vocalab.core.ServiceProfileRuntime
import im.kaiye.vocalab.core.ServiceProfileType
import im.kaiye.vocalab.core.ThemeModeRuntime
import im.kaiye.vocalab.core.VocabularyBookStore
import im.kaiye.vocalab.core.configureAppCheck
import im.kaiye.vocalab.core.linkAnonymousAccountWithGoogle
import im.kaiye.vocalab.core.shouldClearSessionViewModels
import im.kaiye.vocalab.core.signOutUser
import im.kaiye.vocalab.data.ai.DirectGeminiRestClient
import im.kaiye.vocalab.data.ai.GeminiAiService
import im.kaiye.vocalab.data.audio.AudioPlayerManager
import im.kaiye.vocalab.data.audio.AudioRecorderManager
import im.kaiye.vocalab.data.audio.EXTRA_OPEN_EAR_TRAINING
import im.kaiye.vocalab.data.audio.EarTrainingRuntime
import im.kaiye.vocalab.data.audio.SessionAudioStore
import im.kaiye.vocalab.data.firestore.UsageLogRuntime
import im.kaiye.vocalab.data.firestore.VocaLabRepository
import im.kaiye.vocalab.data.model.CurriculumCatalog
import im.kaiye.vocalab.data.model.DailyPassageCatalog
import im.kaiye.vocalab.ui.MainTab
import im.kaiye.vocalab.ui.MainTabPage
import im.kaiye.vocalab.ui.VocaLabViewModel
import im.kaiye.vocalab.ui.screens.AccentStudioScreen
import im.kaiye.vocalab.ui.screens.AuthScreen
import im.kaiye.vocalab.ui.screens.DialogueCoachScreen
import im.kaiye.vocalab.ui.components.GlassBottomBar
import im.kaiye.vocalab.ui.components.LocalGlassBottomInset
import androidx.compose.runtime.saveable.rememberSaveable
import im.kaiye.vocalab.ui.screens.EarTrainingSubMode
import im.kaiye.vocalab.ui.screens.ListeningPlayer
import im.kaiye.vocalab.ui.screens.ListeningShortcut
import im.kaiye.vocalab.ui.screens.ListeningSource
import im.kaiye.vocalab.ui.screens.rememberListeningTarget
import im.kaiye.vocalab.ui.screens.EarTrainingScreen
import im.kaiye.vocalab.ui.screens.ProfileScreen
import im.kaiye.vocalab.ui.screens.QuotaLedgerScreen
import im.kaiye.vocalab.ui.screens.SettingsScreen
import im.kaiye.vocalab.ui.screens.VocabularyBookScreen
import im.kaiye.vocalab.ui.screens.VocabularyStudyOverlay
import im.kaiye.vocalab.ui.theme.LocalOpticalSurfaceTokens
import im.kaiye.vocalab.ui.theme.OpticalGlassSurface
import im.kaiye.vocalab.ui.theme.PlusJakartaSansFontFamily
import im.kaiye.vocalab.ui.theme.VocaLabTheme
import im.kaiye.vocalab.ui.theme.glassBackdropSource
import im.kaiye.vocalab.ui.theme.rememberGlassBackdropState
import im.kaiye.vocalab.ui.theme.rememberGlassChromeStyle
import im.kaiye.vocalab.ui.theme.opticalSpecularBorder
import im.kaiye.vocalab.ui.theme.studioAmbientCanvas
import im.kaiye.vocalab.ui.theme.tactilePressScale
import com.google.firebase.Firebase
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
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
            val themeModeStore = remember { ThemeModeRuntime.store(applicationContext) }
            val themeMode by themeModeStore.themeMode.collectAsStateWithLifecycle()
            val systemDark = isSystemInDarkTheme()
            val isDarkTheme = themeMode.resolveDarkTheme(systemDark)

            DisposableEffect(isDarkTheme) {
                enableEdgeToEdge(
                    statusBarStyle = if (isDarkTheme) {
                        SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(
                            android.graphics.Color.TRANSPARENT,
                            android.graphics.Color.TRANSPARENT
                        )
                    },
                    navigationBarStyle = if (isDarkTheme) {
                        SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(
                            android.graphics.Color.TRANSPARENT,
                            android.graphics.Color.TRANSPARENT
                        )
                    }
                )
                onDispose {}
            }

            VocaLabTheme(darkTheme = isDarkTheme) {
                VocaLabRoot(
                    openEarTrainingTrigger = openEarTrainingTrigger,
                    themeMode = themeMode,
                    onSelectThemeMode = themeModeStore::setThemeMode
                )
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
private fun VocaLabRoot(
    openEarTrainingTrigger: Int,
    themeMode: AppThemeMode,
    onSelectThemeMode: (AppThemeMode) -> Unit
) {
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
                openEarTrainingTrigger = openEarTrainingTrigger,
                themeMode = themeMode,
                onSelectThemeMode = onSelectThemeMode
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun VocaLabAuthenticatedShell(
    currentUserId: String,
    userDisplayName: String,
    userEmail: String,
    isAnonymousAccount: Boolean,
    onAccountLinked: () -> Unit,
    openEarTrainingTrigger: Int,
    themeMode: AppThemeMode,
    onSelectThemeMode: (AppThemeMode) -> Unit
) {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    remember(appContext) {
        CurriculumCatalog.load(appContext)
        DailyPassageCatalog.load(appContext)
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
    var earMode by rememberSaveable { mutableStateOf(EarTrainingSubMode.PHRASE_LIST) }
    val route = when {
        selectedTab != MainTab.EAR_TRAINING -> null
        earMode == EarTrainingSubMode.DAILY_PASSAGE -> ListeningSource.DAILY
        else -> ListeningSource.PHRASES
    }
    val target = rememberListeningTarget(viewModel, route)
    var folded by rememberSaveable { mutableStateOf<ListeningSource?>(null) }
    LaunchedEffect(target) {
        if (target?.playing != true || target.source != folded) folded = null
    }
    val todayReviewItems by viewModel.todayReviewItems.collectAsStateWithLifecycle()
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
            earMode = EarTrainingSubMode.PHRASE_LIST
            viewModel.selectTab(MainTab.EAR_TRAINING)
        }
    }

    SecondaryBackNavigation(isQuotaLedgerOpen, isSettingsOpen, isVocabularyBookOpen && !isVocabularyStudyOpen,
        viewModel::closeQuotaLedger, viewModel::closeSettings, viewModel::closeVocabularyBook)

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
        val density = LocalDensity.current
        val glassStyle = rememberGlassChromeStyle()
        val glassBackdrop = rememberGlassBackdropState()
        val showTabLayer = !useNavRail && !hidePrimaryChrome
        val showPlayerLayer = !hidePrimaryChrome && target?.expanded(folded) == true
        // On wide screens the rail owns navigation, so the bar exists only for the player layer.
        val showGlassBar = showTabLayer || showPlayerLayer
        var glassBarHeightPx by remember { mutableIntStateOf(0) }
        val imeBottom = WindowInsets.ime.asPaddingValues().calculateBottomPadding()
        val navBarsBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val glassBottomInset = if (showGlassBar) {
            (with(density) { glassBarHeightPx.toDp() } - imeBottom).coerceAtLeast(0.dp)
        } else {
            0.dp
        }

        val showShortcut = !hidePrimaryChrome && !showPlayerLayer && target != null && imeBottom == 0.dp
        var shortcutHeight by remember { mutableStateOf(0) }
        CompositionLocalProvider(LocalGlassBottomInset provides glassBottomInset) {
        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            containerColor = Color.Transparent,
            snackbarHost = {
                SnackbarHost(
                    hostState = snackbarHostState,
                    modifier = Modifier.padding(bottom = (glassBottomInset - navBarsBottom).coerceAtLeast(0.dp))
                )
            },
            modifier = Modifier
                .fillMaxSize()
                .glassBackdropSource(
                    state = glassBackdrop,
                    enabled = showGlassBar,
                    blurRadius = glassStyle.blurRadius,
                    saturation = glassStyle.saturation
                )
                .studioAmbientCanvas(),
            topBar = {
                if (!isDrillOverlayOpen && !isVocabularyStudyOpen) {
                    val isBrandTitle = !isQuotaLedgerOpen && !isSettingsOpen &&
                        !isVocabularyBookOpen && selectedTab == MainTab.ACCENT
                    val headerTitle = when {
                        isQuotaLedgerOpen -> "额度与费用"
                        isSettingsOpen -> "设置"
                        isVocabularyBookOpen -> "生词本"
                        else -> when (selectedTab) {
                            MainTab.ACCENT -> "VocaLab"
                            MainTab.DIALOGUE -> "情景对话"
                            MainTab.EAR_TRAINING -> "磨耳朵"
                            MainTab.PROFILE -> "复习"
                        }
                    }
                    val backSpec: Triple<() -> Unit, String, String>? = when {
                        isQuotaLedgerOpen -> Triple(
                            { viewModel.closeQuotaLedger() },
                            "返回设置",
                            "quota_ledger_back_button"
                        )
                        isSettingsOpen -> Triple(
                            { viewModel.closeSettings() },
                            "返回",
                            "settings_back_button"
                        )
                        isVocabularyBookOpen -> Triple(
                            { viewModel.closeVocabularyBook() },
                            "返回复习",
                            "vocabulary_book_back_button"
                        )
                        else -> null
                    }
                    VocaLabCompactHeader(
                        title = headerTitle,
                        isBrandTitle = isBrandTitle,
                        backAction = backSpec?.first,
                        backContentDescription = backSpec?.second,
                        backTestTag = backSpec?.third,
                        showPrimaryActions = !hidePrimaryChrome,
                        onOpenSettings = { viewModel.openSettings() }
                    )
                }
            }
        ) { innerPadding ->
            val layoutDirection = LocalLayoutDirection.current
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(
                        start = innerPadding.calculateStartPadding(layoutDirection),
                        top = innerPadding.calculateTopPadding(),
                        end = innerPadding.calculateEndPadding(layoutDirection),
                        // With the glass bar, pages run underneath it and pad via LocalGlassBottomInset;
                        // only the keyboard still shortens the page.
                        bottom = if (showGlassBar) imeBottom else innerPadding.calculateBottomPadding()
                    )
            ) {
                if (useNavRail && !hidePrimaryChrome) {
                    OpticalGlassSurface(
                        shape = RoundedCornerShape(28.dp),
                        containerColor = LocalOpticalSurfaceTokens.current.dockFill,
                        elevation = 6.dp,
                        modifier = Modifier
                            .padding(start = 12.dp, top = 8.dp, bottom = 16.dp)
                            .fillMaxHeight()
                    ) {
                        NavigationRail(
                            containerColor = Color.Transparent,
                            modifier = Modifier.fillMaxHeight()
                        ) {
                            Spacer(modifier = Modifier.height(8.dp))
                            MainTab.entries.forEach { tab ->
                                val selected = selectedTab == tab
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { viewModel.selectTab(tab) },
                                    icon = {
                                        Box {
                                            Icon(
                                                imageVector = tabIcon(tab, selected),
                                                contentDescription = tab.labelZh
                                            )
                                            if (tab == MainTab.PROFILE && todayReviewItems.isNotEmpty()) {
                                                ReviewCountBadge(
                                                    count = todayReviewItems.size,
                                                    modifier = Modifier
                                                        .align(Alignment.TopEnd)
                                                        .offset(x = 6.dp, y = (-5).dp)
                                                )
                                            }
                                        }
                                    },
                                    label = {
                                        Text(
                                            text = tab.labelZh,
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    },
                                    colors = NavigationRailItemDefaults.colors(
                                        selectedIconColor = MaterialTheme.colorScheme.primary,
                                        selectedTextColor = MaterialTheme.colorScheme.primary,
                                        indicatorColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
                                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                    ),
                                    modifier = Modifier.testTag("nav_rail_${tab.name.lowercase()}")
                                )
                            }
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
                                themeMode = themeMode,
                                onSelectThemeMode = onSelectThemeMode,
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
                            else -> MainTabPage(tabStateHolder, selectedTab) {
                                when (selectedTab) {
                                    MainTab.ACCENT -> AccentStudioScreen(viewModel = viewModel)
                                    MainTab.DIALOGUE -> DialogueCoachScreen(viewModel = viewModel)
                                    MainTab.EAR_TRAINING -> {
                                        // Scroll clearance only: no permanent layout slot for the floating pill.
                                        val clearance = if (showShortcut) {
                                            maxOf(glassBottomInset, navBarsBottom) +
                                                with(density) { shortcutHeight.toDp() } + 8.dp
                                        } else glassBottomInset
                                        CompositionLocalProvider(LocalGlassBottomInset provides clearance) {
                                            EarTrainingScreen(
                                                viewModel = viewModel,
                                                subMode = earMode,
                                                onModeChange = { earMode = it }
                                            )
                                        }
                                    }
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

        if (showGlassBar) {
            GlassBottomBar(
                backdrop = glassBackdrop,
                style = glassStyle,
                showTabs = showTabLayer,
                playerVisible = showPlayerLayer,
                playerContent = {
                    if (showPlayerLayer && target != null) {
                        key(target.source) {
                            ListeningPlayer(viewModel, target) { folded = target.source }
                        }
                    }
                },
                tabsContent = {
                    PrimaryNavigationBar(
                        selectedTab = selectedTab,
                        onSelect = viewModel::selectTab,
                        reviewBadgeCount = todayReviewItems.size
                    )
                },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .onSizeChanged { glassBarHeightPx = it.height }
            )
        }
        if (showShortcut && target != null) {
            ListeningShortcut(
                viewModel, target, onExpand = { folded = null },
                modifier = Modifier.align(Alignment.BottomStart)
                    .padding(start = if (useNavRail) 96.dp else 16.dp,
                        bottom = maxOf(glassBottomInset, navBarsBottom) + 8.dp)
                    .onSizeChanged { shortcutHeight = it.height }
            )
        }
    }
}

@Composable
private fun VocaLabCompactHeader(
    title: String,
    isBrandTitle: Boolean,
    backAction: (() -> Unit)?,
    backContentDescription: String?,
    backTestTag: String?,
    showPrimaryActions: Boolean,
    onOpenSettings: () -> Unit
) {
    val optics = LocalOpticalSurfaceTokens.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(
                start = if (backAction != null) 12.dp else 16.dp,
                end = 12.dp,
                top = 4.dp,
                bottom = 2.dp
            )
            .height(48.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (backAction != null && backContentDescription != null && backTestTag != null) {
                val backInteraction = remember { MutableInteractionSource() }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(48.dp)
                        .tactilePressScale(backInteraction, pressedScale = 0.92f)
                        .clickable(
                            interactionSource = backInteraction,
                            indication = ripple(bounded = false, radius = 22.dp),
                            onClick = backAction
                        )
                        .testTag(backTestTag)
                ) {
                    OpticalGlassSurface(
                        shape = CircleShape,
                        containerColor = optics.glassFill,
                        elevation = 2.dp,
                        borderWidth = 0.75.dp,
                        modifier = Modifier.size(40.dp)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.fillMaxSize()
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = backContentDescription,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }

            Text(
                text = title,
                style = if (isBrandTitle) {
                    MaterialTheme.typography.titleLarge
                } else {
                    MaterialTheme.typography.titleMedium
                },
                color = MaterialTheme.colorScheme.onBackground
            )

            if (isBrandTitle) {
                Box(
                    modifier = Modifier
                        .size(5.5.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary)
                )
            }
        }

        if (showPrimaryActions) {
            val settingsInteraction = remember { MutableInteractionSource() }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(48.dp)
                    .tactilePressScale(settingsInteraction, pressedScale = 0.92f)
                    .clickable(
                        interactionSource = settingsInteraction,
                        indication = ripple(bounded = false, radius = 22.dp),
                        onClick = onOpenSettings
                    )
                    .testTag("top_bar_settings_button")
            ) {
                OpticalGlassSurface(
                    shape = CircleShape,
                    containerColor = optics.glassFill,
                    elevation = 2.dp,
                    borderWidth = 0.75.dp,
                    modifier = Modifier.size(40.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Settings,
                            contentDescription = "设置",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun PrimaryNavigationBar(
    selectedTab: MainTab,
    reviewBadgeCount: Int = 0,
    onSelect: (MainTab) -> Unit
) {
    val optics = LocalOpticalSurfaceTokens.current
    val glass = rememberGlassChromeStyle()
    val tabs = MainTab.entries
    val selectedIndex = tabs.indexOf(selectedTab).coerceAtLeast(0)

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(64.dp)
            .padding(horizontal = 5.dp, vertical = 5.dp)
    ) {
        val slotWidth = maxWidth / tabs.size.coerceAtLeast(1)
        val pillOffset by animateDpAsState(
            targetValue = slotWidth * selectedIndex,
            animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
            label = "floating_dock_active_pill_offset"
        )

        // Concentric active optical capsule (23dp inner + 5dp inset = 28dp bar radius)
        val pillShape = RoundedCornerShape(23.dp)
        Box(
            modifier = Modifier
                .offset(x = pillOffset)
                .width(slotWidth)
                .fillMaxHeight()
                .padding(horizontal = 1.dp)
                .clip(pillShape)
                .background(
                    if (optics.isDark) {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.78f)
                    } else {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
                    }
                )
                .border(
                    width = 0.75.dp,
                    brush = Brush.verticalGradient(
                        0f to if (optics.isDark) {
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.24f)
                        } else {
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                        },
                        1f to if (optics.isDark) {
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.06f)
                        } else {
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.05f)
                        }
                    ),
                    shape = pillShape
                )
        )

        Row(
            modifier = Modifier
                .fillMaxSize()
                .selectableGroup(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            tabs.forEach { tab ->
                val selected = selectedTab == tab
                val interactionSource = remember { MutableInteractionSource() }
                val iconColor by animateColorAsState(
                    targetValue = if (selected) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        glass.contentMuted
                    },
                    animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
                    label = "dock_icon_color_${tab.name}"
                )
                val iconScale by animateFloatAsState(
                    targetValue = if (selected) 1.05f else 0.96f,
                    animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
                    label = "dock_icon_scale_${tab.name}"
                )

                Column(
                    modifier = Modifier
                        .width(slotWidth)
                        .fillMaxHeight()
                        .clip(pillShape)
                        .selectable(
                            selected = selected,
                            onClick = { onSelect(tab) },
                            role = Role.Tab,
                            interactionSource = interactionSource,
                            indication = ripple(bounded = true, color = MaterialTheme.colorScheme.primary)
                        )
                        .testTag("nav_tab_${tab.name.lowercase()}"),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Box {
                        Icon(
                            imageVector = tabIcon(tab, selected),
                            contentDescription = tab.labelZh,
                            tint = iconColor,
                            modifier = Modifier
                                .size(20.dp)
                                .graphicsLayer {
                                    scaleX = iconScale
                                    scaleY = iconScale
                                }
                        )
                        if (tab == MainTab.PROFILE && reviewBadgeCount > 0) {
                            ReviewCountBadge(
                                count = reviewBadgeCount,
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .offset(x = 6.dp, y = (-5).dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = tab.labelZh,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontFamily = PlusJakartaSansFontFamily,
                            fontSize = 11.sp,
                            lineHeight = 14.sp,
                            letterSpacing = 0.15.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                        ),
                        color = iconColor,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

/**
 * Numeric pending-review badge drawn over the PROFILE (复习) tab icon.
 * Hidden entirely when there is nothing to review today.
 */
@Composable
private fun ReviewCountBadge(count: Int, modifier: Modifier = Modifier) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(16.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.error)
            .testTag("nav_tab_profile_review_badge")
    ) {
        Text(
            text = if (count > 9) "9+" else count.toString(),
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 9.sp,
                fontWeight = FontWeight.SemiBold
            ),
            color = MaterialTheme.colorScheme.onError,
            maxLines = 1,
            softWrap = false
        )
    }
}

private fun tabIcon(tab: MainTab, selected: Boolean): ImageVector = when (tab) {
    MainTab.ACCENT -> if (selected) Icons.Rounded.GraphicEq else Icons.Outlined.GraphicEq
    MainTab.DIALOGUE -> if (selected) Icons.Rounded.Forum else Icons.Outlined.Forum
    MainTab.EAR_TRAINING -> if (selected) Icons.Rounded.Headphones else Icons.Outlined.Headphones
    MainTab.PROFILE -> if (selected) Icons.Rounded.Person else Icons.Outlined.Person
}

@Composable
internal fun SecondaryBackNavigation(
    quota: Boolean, settings: Boolean, vocabulary: Boolean,
    closeQuota: () -> Unit, closeSettings: () -> Unit, closeVocabulary: () -> Unit
) {
    BackHandler(enabled = quota || settings || vocabulary) {
        when {
            quota -> closeQuota()
            settings -> closeSettings()
            else -> closeVocabulary()
        }
    }
}
