package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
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
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Person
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
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.core.AccuracyDrillStore
import com.example.core.ApiKeyStore
import com.example.core.FluencyDrillStore
import com.example.core.configureAppCheck
import com.example.core.signOutUser
import com.example.data.ai.GeminiAiService
import com.example.data.audio.AudioPlayerManager
import com.example.data.audio.AudioRecorderManager
import com.example.data.audio.EXTRA_OPEN_EAR_TRAINING
import com.example.data.audio.EarTrainingRuntime
import com.example.data.audio.SessionAudioStore
import com.example.data.firestore.VocaLabRepository
import com.example.data.model.CurriculumCatalog
import com.example.ui.MainTab
import com.example.ui.VocaLabViewModel
import com.example.ui.screens.AccentStudioScreen
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.DialogueCoachScreen
import com.example.ui.screens.EarTrainingScreen
import com.example.ui.screens.ProfileScreen
import com.example.ui.screens.QuotaLedgerScreen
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
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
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
        val displayName = user.displayName.orEmpty()
        val email = user.email.orEmpty()
        key(uid) {
            VocaLabAuthenticatedShell(
                currentUserId = uid,
                userDisplayName = displayName,
                userEmail = email,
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
                val apiKeyStore = ApiKeyStore(appContext)
                VocaLabViewModel(
                    appContext = appContext,
                    userId = currentUserId,
                    repository = VocaLabRepository(appContext),
                    apiKeyStore = apiKeyStore,
                    aiService = GeminiAiService(apiKeyStore),
                    recorder = AudioRecorderManager(),
                    player = AudioPlayerManager(appContext, EarTrainingRuntime.ttsCache(appContext)),
                    sessionAudioStore = SessionAudioStore(appContext),
                    fluencyDrillStore = FluencyDrillStore(appContext),
                    accuracyDrillStore = AccuracyDrillStore(appContext)
                )
            }
        }
    )

    val selectedTab by viewModel.selectedTab.collectAsStateWithLifecycle()
    val showQuotaLedger by viewModel.showQuotaLedger.collectAsStateWithLifecycle()
    val fluencyDrillSession by viewModel.fluencyDrillSession.collectAsStateWithLifecycle()
    val accuracyDrillSession by viewModel.accuracyDrillSession.collectAsStateWithLifecycle()
    val isDrillOverlayOpen = (fluencyDrillSession != null || accuracyDrillSession != null) && selectedTab == MainTab.ACCENT
    val isQuotaLedgerOpen = showQuotaLedger && selectedTab == MainTab.PROFILE
    val hidePrimaryChrome = isDrillOverlayOpen || isQuotaLedgerOpen
    val toastMessage by viewModel.toastMessage.collectAsStateWithLifecycle()

    LaunchedEffect(openEarTrainingTrigger) {
        if (openEarTrainingTrigger > 0) {
            viewModel.selectTab(MainTab.EAR_TRAINING)
        }
    }

    BackHandler(enabled = isQuotaLedgerOpen) {
        viewModel.closeQuotaLedger()
    }

    val snackbarHostState = remember { SnackbarHostState() }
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
                if (!isDrillOverlayOpen) {
                    TopAppBar(
                        title = {
                            Text(
                                text = if (isQuotaLedgerOpen) {
                                    "额度与费用"
                                } else {
                                    when (selectedTab) {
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
                                        contentDescription = "返回复习"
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
                                    label = {
                                        Text(
                                            text = tab.labelZh,
                                            style = MaterialTheme.typography.labelMedium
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
                                label = { Text(tab.labelZh) },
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
                        when (selectedTab) {
                            MainTab.ACCENT -> AccentStudioScreen(viewModel = viewModel)
                            MainTab.DIALOGUE -> DialogueCoachScreen(viewModel = viewModel)
                            MainTab.EAR_TRAINING -> EarTrainingScreen(viewModel = viewModel)
                            MainTab.PROFILE -> if (isQuotaLedgerOpen) {
                                QuotaLedgerScreen(viewModel = viewModel)
                            } else {
                                ProfileScreen(
                                    userDisplayName = userDisplayName,
                                    userEmail = userEmail,
                                    viewModel = viewModel,
                                    onOpenQuotaLedger = { viewModel.openQuotaLedger() },
                                    onSignOut = {
                                        signOutUser(
                                            credentialManager = credentialManager,
                                            scope = scope
                                        )
                                    }
                                )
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
