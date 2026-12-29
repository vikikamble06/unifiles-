package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.core.common.FileCategory
import com.example.core.common.FileItem
import com.example.core.common.UniFilesMainViewModel
import com.example.core.security.configureAppCheck
import com.example.data.repository.UniFilesRepository
import com.example.features.aiassistant.AiAssistantScreen
import com.example.features.aiassistant.AiAssistantViewModel
import com.example.features.cloud.CloudWorkspaceScreen
import com.example.features.create.CreateHubScreen
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.example.core.common.StoragePermissionDialog
import com.example.core.storage.StoragePermissionHandler
import com.example.features.dashboard.DashboardScreen
import com.example.features.explorer.ExplorerScreen
import com.example.features.pdftools.PdfToolkitScreen
import com.example.features.scanner.ScannerScreen
import com.example.features.search.SearchScreen
import com.example.features.settings.SettingsScreen
import com.example.features.tools.SmartToolsScreen
import com.example.features.vault.VaultScreen
import com.example.features.vault.VaultViewModel
import com.example.features.viewer.UniversalViewerScreen
import com.example.ui.theme.UniFilesTheme
import kotlinx.coroutines.launch

private object Routes {
    const val HOME = "home"
    const val BROWSE = "browse"
    const val CREATE = "create"
    const val SMART_TOOLS = "smart_tools"
    const val SETTINGS = "settings"
    const val SEARCH = "search"
    const val VIEWER = "viewer"
    const val PDF_TOOLS = "pdf_tools"
    const val SCANNER = "scanner"
    const val AI_ASSISTANT = "ai_assistant"
    const val VAULT = "vault"
    const val CLOUD = "cloud"
}

private data class TopTab(
    val route: String,
    val label: String,
    val icon: ImageVector,
    val selectedIcon: ImageVector
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure Firebase App Check with launch intent before any UI or ViewModels.
        configureAppCheck(this, intent)

        enableEdgeToEdge()

        val repository = UniFilesRepository(applicationContext)
        val mainViewModel = UniFilesMainViewModel(repository)
        val aiViewModel = AiAssistantViewModel(repository.gemini)
        val vaultViewModel = VaultViewModel(repository)

        val externalOpenUri = if (intent?.action == Intent.ACTION_VIEW) intent.data else null

        setContent {
            val prefs by mainViewModel.preferences.collectAsStateWithLifecycle()
            UniFilesTheme(themeMode = prefs.themeMode) {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    UniFilesAppRoot(
                        mainViewModel = mainViewModel,
                        aiViewModel = aiViewModel,
                        vaultViewModel = vaultViewModel,
                        initialExternalUri = externalOpenUri?.toString()
                    )
                }
            }
        }
    }
}

@Composable
private fun UniFilesAppRoot(
    mainViewModel: UniFilesMainViewModel,
    aiViewModel: AiAssistantViewModel,
    vaultViewModel: VaultViewModel,
    initialExternalUri: String?
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val navController = rememberNavController()
    val backStack by navController.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route ?: Routes.HOME
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var showPermissionDialog by remember { mutableStateOf(false) }
    var dismissedPermissionThisSession by remember { mutableStateOf(false) }
    var hasFullAccess by remember { mutableStateOf(StoragePermissionHandler.isStoragePermissionGranted(context)) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasFullAccess = StoragePermissionHandler.isStoragePermissionGranted(context)
                mainViewModel.refreshAll(forceRescan = true)
                if (!hasFullAccess && !dismissedPermissionThisSession) {
                    showPermissionDialog = true
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    if (showPermissionDialog && !hasFullAccess) {
        StoragePermissionDialog(
            onDismiss = {
                showPermissionDialog = false
                dismissedPermissionThisSession = true
            },
            onRequestPermission = {
                showPermissionDialog = false
                val intent = StoragePermissionHandler.requestAllFilesAccessIntent(context)
                runCatching { context.startActivity(intent) }
            }
        )
    }

    val prefs by mainViewModel.preferences.collectAsStateWithLifecycle()
    val storageStats by mainViewModel.storageStats.collectAsStateWithLifecycle()
    val isScanningStorage by mainViewModel.isScanningStorage.collectAsStateWithLifecycle()
    val recents by mainViewModel.recents.collectAsStateWithLifecycle()
    val frequentFiles by mainViewModel.frequentFiles.collectAsStateWithLifecycle()
    val favoriteUris by mainViewModel.favoriteUris.collectAsStateWithLifecycle()
    val workspaces by mainViewModel.workspaces.collectAsStateWithLifecycle()
    val activityLogs by mainViewModel.activityLogs.collectAsStateWithLifecycle()
    val linkedFolders by mainViewModel.linkedFolders.collectAsStateWithLifecycle()
    val searchHistory by mainViewModel.searchHistory.collectAsStateWithLifecycle()
    val explorerState by mainViewModel.explorerState.collectAsStateWithLifecycle()
    val allWorkspaceFiles by mainViewModel.allWorkspaceFiles.collectAsStateWithLifecycle()
    val searchResults by mainViewModel.searchResults.collectAsStateWithLifecycle()
    val duplicates by mainViewModel.duplicates.collectAsStateWithLifecycle()
    val largeFiles by mainViewModel.largeFiles.collectAsStateWithLifecycle()
    val isScanningTools by mainViewModel.isScanningTools.collectAsStateWithLifecycle()

    var activeViewerItem by remember { mutableStateOf<FileItem?>(null) }
    var aiContextText by remember { mutableStateOf<String?>(null) }
    var smartToolsTab by remember { mutableIntStateOf(0) }

    LaunchedEffect(Unit) {
        mainViewModel.toastEvents.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    LaunchedEffect(initialExternalUri) {
        if (!initialExternalUri.isNullOrBlank()) {
            val item = mainViewModel.repository.getFileItem(initialExternalUri)
            if (item != null) {
                activeViewerItem = item
                mainViewModel.repository.recordOpened(item)
                navController.navigate(Routes.VIEWER)
            }
        }
    }

    fun openFileItem(item: FileItem) {
        scope.launch {
            mainViewModel.repository.recordOpened(item)
            activeViewerItem = item
            navController.navigate(Routes.VIEWER)
        }
    }

    fun openAiWithContext(excerpt: String?) {
        aiContextText = excerpt
        navController.navigate(Routes.AI_ASSISTANT)
    }

    val tabs = remember {
        listOf(
            TopTab(Routes.HOME, "Home", Icons.Outlined.Home, Icons.Filled.Home),
            TopTab(Routes.BROWSE, "Files", Icons.Outlined.Folder, Icons.Filled.Folder),
            TopTab(Routes.CREATE, "Create", Icons.Outlined.AddCircleOutline, Icons.Filled.AddCircle),
            TopTab(Routes.SMART_TOOLS, "Tools", Icons.Outlined.Build, Icons.Filled.Build),
            TopTab(Routes.SETTINGS, "Settings", Icons.Outlined.Settings, Icons.Filled.Settings)
        )
    }
    val showBottomChrome = currentRoute in tabs.map { it.route }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                if (showBottomChrome && !useRail) {
                    NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                        tabs.forEach { tab ->
                            val selected = currentRoute == tab.route
                            NavigationBarItem(
                                selected = selected,
                                onClick = {
                                    navController.navigate(tab.route) {
                                        popUpTo(Routes.HOME) { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = {
                                    Icon(
                                        if (selected) tab.selectedIcon else tab.icon,
                                        contentDescription = tab.label
                                    )
                                },
                                label = { Text(tab.label) },
                                modifier = Modifier.testTag("nav_${tab.route}")
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                if (showBottomChrome && useRail) {
                    NavigationRail(containerColor = MaterialTheme.colorScheme.surface) {
                        tabs.forEach { tab ->
                            val selected = currentRoute == tab.route
                            NavigationRailItem(
                                selected = selected,
                                onClick = {
                                    navController.navigate(tab.route) {
                                        popUpTo(Routes.HOME) { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = { Icon(if (selected) tab.selectedIcon else tab.icon, tab.label) },
                                label = { Text(tab.label) }
                            )
                        }
                    }
                }

                NavHost(
                    navController = navController,
                    startDestination = Routes.HOME,
                    modifier = Modifier.weight(1f).fillMaxSize()
                ) {
                    composable(Routes.HOME) {
                        DashboardScreen(
                            storageStats = storageStats,
                            recents = recents,
                            frequentFiles = frequentFiles,
                            workspaces = workspaces,
                            favoriteUris = favoriteUris,
                            hasFullStorageAccess = hasFullAccess,
                            isScanning = isScanningStorage,
                            onRequestStorageAccess = {
                                val intent = StoragePermissionHandler.requestAllFilesAccessIntent(context)
                                runCatching { context.startActivity(intent) }
                            },
                            onRefreshStorage = { mainViewModel.refreshAll(forceRescan = true) },
                            onClearTrash = { mainViewModel.clearTrash() },
                            onSearchClick = { navController.navigate(Routes.SEARCH) },
                            onActivityClick = {
                                smartToolsTab = 3
                                navController.navigate(Routes.SMART_TOOLS)
                            },
                            onSettingsClick = { navController.navigate(Routes.SETTINGS) },
                            onOpenCategory = { cat, favOnly ->
                                mainViewModel.openCategory(cat, favOnly)
                                navController.navigate(Routes.BROWSE)
                            },
                            onOpenFolder = { folder ->
                                mainViewModel.navigateToFolder(folder)
                                navController.navigate(Routes.BROWSE)
                            },
                            onOpenRecent = { recent ->
                                scope.launch {
                                    val resolved = mainViewModel.repository.getFileItem(recent.fileUri)
                                    if (resolved != null) openFileItem(resolved)
                                    else mainViewModel.emitMessage("File moved or deleted.")
                                }
                            },
                            onToggleFavoriteUri = { mainViewModel.toggleFavorite(it) },
                            onOpenCreate = { navController.navigate(Routes.CREATE) },
                            onOpenPdfTools = { navController.navigate(Routes.PDF_TOOLS) },
                            onOpenScanner = { navController.navigate(Routes.SCANNER) },
                            onOpenVault = { navController.navigate(Routes.VAULT) },
                            onOpenSmartTools = { tab ->
                                smartToolsTab = tab
                                navController.navigate(Routes.SMART_TOOLS)
                            },
                            onOpenCloud = { navController.navigate(Routes.CLOUD) },
                            onOpenAiAssistant = { openAiWithContext(null) }
                        )
                    }
                    composable(Routes.BROWSE) {
                        ExplorerScreen(
                            state = explorerState,
                            viewMode = prefs.defaultViewMode,
                            sortField = prefs.defaultSortField,
                            sortDirection = prefs.defaultSortDirection,
                            linkedFolders = linkedFolders,
                            workspaces = workspaces,
                            viewModel = mainViewModel,
                            onOpenFile = ::openFileItem,
                            onSearchClick = { navController.navigate(Routes.SEARCH) }
                        )
                    }
                    composable(Routes.CREATE) {
                        CreateHubScreen(
                            viewModel = mainViewModel,
                            onDocumentCreated = ::openFileItem,
                            onOpenScanner = { navController.navigate(Routes.SCANNER) },
                            onOpenPdfToolkit = { navController.navigate(Routes.PDF_TOOLS) },
                            onOpenAiAssistant = { openAiWithContext(null) }
                        )
                    }
                    composable(Routes.SETTINGS) {
                        SettingsScreen(
                            preferences = prefs,
                            storageStats = storageStats,
                            linkedFolders = linkedFolders,
                            viewModel = mainViewModel,
                            onOpenVault = { navController.navigate(Routes.VAULT) },
                            onOpenCloud = { navController.navigate(Routes.CLOUD) }
                        )
                    }
                    composable(Routes.SEARCH) {
                        SearchScreen(
                            results = searchResults,
                            searchHistory = searchHistory,
                            onQueryChange = { q, cat -> mainViewModel.runSearch(q, cat) },
                            onDeleteHistory = { mainViewModel.deleteSearchHistory(it) },
                            onClearHistory = { mainViewModel.clearSearchHistory() },
                            onOpenFile = ::openFileItem,
                            onBack = { navController.popBackStack() }
                        )
                    }
                    composable(Routes.VIEWER) {
                        val item = activeViewerItem
                        if (item != null) {
                            UniversalViewerScreen(
                                item = item,
                                repository = mainViewModel.repository,
                                darkPdfDefault = prefs.darkPdfReadingMode,
                                onBack = {
                                    mainViewModel.refreshAll()
                                    navController.popBackStack()
                                },
                                onAskAi = { excerpt -> openAiWithContext(excerpt) },
                                onToast = { mainViewModel.emitMessage(it) }
                            )
                        }
                    }
                    composable(Routes.PDF_TOOLS) {
                        PdfToolkitScreen(
                            workspaceFiles = allWorkspaceFiles,
                            repository = mainViewModel.repository,
                            onBack = { navController.popBackStack() },
                            onOpenScanner = { navController.navigate(Routes.SCANNER) },
                            onOpenFile = ::openFileItem,
                            onRefreshWorkspace = { mainViewModel.refreshAll() },
                            onToast = { mainViewModel.emitMessage(it) }
                        )
                    }
                    composable(Routes.SCANNER) {
                        ScannerScreen(
                            repository = mainViewModel.repository,
                            onBack = { navController.popBackStack() },
                            onSavedPdf = {
                                mainViewModel.refreshAll()
                                openFileItem(it)
                            },
                            onToast = { mainViewModel.emitMessage(it) }
                        )
                    }
                    composable(Routes.AI_ASSISTANT) {
                        AiAssistantScreen(
                            viewModel = aiViewModel,
                            documentContext = aiContextText,
                            askConsentEveryTime = prefs.askAiConsentEveryTime,
                            consentGrantedOnce = prefs.aiConsentGrantedOnce,
                            onRememberConsent = {
                                mainViewModel.setAiConsentPolicy(prefs.askAiConsentEveryTime, true)
                            },
                            onBack = { navController.popBackStack() }
                        )
                    }
                    composable(Routes.VAULT) {
                        VaultScreen(
                            viewModel = vaultViewModel,
                            autoLockSeconds = prefs.vaultAutoLockSeconds,
                            onBack = {
                                mainViewModel.refreshAll()
                                navController.popBackStack()
                            }
                        )
                    }
                    composable(Routes.SMART_TOOLS) {
                        SmartToolsScreen(
                            initialTab = smartToolsTab,
                            duplicates = duplicates,
                            largeFiles = largeFiles,
                            workspaces = workspaces,
                            activityLogs = activityLogs,
                            isScanning = isScanningTools,
                            onRunScan = { mainViewModel.runSmartScan() },
                            onOpenFile = ::openFileItem,
                            onDeleteFile = { mainViewModel.deleteItems(listOf(it)) },
                            onCreateWorkspace = { name, desc -> mainViewModel.createWorkspace(name, desc) },
                            onDeleteWorkspace = { mainViewModel.deleteWorkspace(it) },
                            onClearActivity = { mainViewModel.clearLogs() },
                            onBack = { navController.popBackStack() }
                        )
                    }
                    composable(Routes.CLOUD) {
                        CloudWorkspaceScreen(onBack = { navController.popBackStack() })
                    }
                }
            }
        }
    }
}
