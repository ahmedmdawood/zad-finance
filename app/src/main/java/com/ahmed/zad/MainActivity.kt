package com.ahmed.zad

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.EventRepeat
import androidx.compose.material.icons.filled.Handshake
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Savings
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.viewmodel.compose.viewModel

class MainActivity : FragmentActivity() {
    internal var quickAddRequested by mutableStateOf(false)
        private set

    internal var widgetBudgetRequested by mutableStateOf(false)
    internal var widgetEditId by mutableStateOf<Long?>(null)
        private set

    internal fun consumeWidgetEdit() { widgetEditId = null }

    internal fun consumeQuickAdd() { quickAddRequested = false }

    private val appVm: MainViewModel by viewModels()

    /** Elapsed-realtime of the last launch of another screen (picker, camera, file dialog); 0 = none. */
    private var externalLaunchAt = 0L

    private inline fun <T> markExternal(launch: () -> T): T {
        externalLaunchAt = android.os.SystemClock.elapsedRealtime()
        try {
            return launch()
        } catch (e: Throwable) {
            externalLaunchAt = 0L
            throw e
        }
    }

    // Every way this activity can open another screen goes through one of these.
    override fun startActivityForResult(intent: android.content.Intent, requestCode: Int, options: Bundle?) =
        markExternal { super.startActivityForResult(intent, requestCode, options) }

    override fun startActivityForResult(intent: android.content.Intent, requestCode: Int) =
        markExternal { super.startActivityForResult(intent, requestCode) }

    override fun startActivity(intent: android.content.Intent) =
        markExternal { super.startActivity(intent) }

    override fun startActivity(intent: android.content.Intent, options: Bundle?) =
        markExternal { super.startActivity(intent, options) }

    override fun startIntentSenderForResult(
        intent: android.content.IntentSender, requestCode: Int, fillInIntent: android.content.Intent?,
        flagsMask: Int, flagsValues: Int, extraFlags: Int, options: Bundle?,
    ) = markExternal {
        super.startIntentSenderForResult(intent, requestCode, fillInIntent, flagsMask, flagsValues, extraFlags, options)
    }

    override fun onStart() {
        super.onStart()
        // Back from our own picker/camera: stay unlocked unless it took suspiciously long.
        if (externalLaunchAt != 0L &&
            android.os.SystemClock.elapsedRealtime() - externalLaunchAt > EXTERNAL_GRACE_MS
        ) appVm.lockApp()
    }

    override fun onResume() {
        super.onResume()
        externalLaunchAt = 0L
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations && externalLaunchAt == 0L) appVm.lockApp()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val defaultCrashHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                CrashLog.record(applicationContext, error)
            } catch (_: Throwable) {
            }
            defaultCrashHandler?.uncaughtException(thread, error)
        }
        enableEdgeToEdge()
        ZadNotifications.createChannels(this)
        ExpenseReminders.sync(this)
        BalanceWidgetProvider.refresh(this)
        setContent {
            val vm: MainViewModel = viewModel()
            val themeId by vm.themeId.collectAsState()
            val darkOverride by vm.darkOverride.collectAsState()

            // Theme transition: a beam of the new theme's background color
            // sweeps in from the top-right corner of the screen with a glowing
            // leading edge until it covers everything, the theme swaps beneath
            // it, then the cover fades out. One composition of the app plus a
            // single gradient rect per frame, so it stays light on weak hardware.
            var baseTheme by remember { mutableStateOf(themeId) }
            var baseDark by remember { mutableIntStateOf(darkOverride) }
            val reveal = remember { Animatable(0f) }
            val coverAlpha = remember { Animatable(1f) }
            var revealing by remember { mutableStateOf(false) }
            val currentName by vm.userName.collectAsState()

            LaunchedEffect(themeId, darkOverride) {
                if (themeId == baseTheme && darkOverride == baseDark) return@LaunchedEffect
                val slow = currentName.isEmpty()
                revealing = true
                reveal.snapTo(0f)
                coverAlpha.snapTo(1f)
                reveal.animateTo(1f, tween(if (slow) 800 else 600, easing = FastOutSlowInEasing))
                baseTheme = themeId
                baseDark = darkOverride
                coverAlpha.animateTo(0f, tween(if (slow) 550 else 400, easing = FastOutSlowInEasing))
                revealing = false
            }

            Box(Modifier.fillMaxSize()) {
                ZadAppTheme(baseTheme, baseDark) {
                    ZadAppContent(vm)
                }
                if (revealing) {
                    val revealScheme = themeScheme(themeId, darkOverride)
                    androidx.compose.foundation.Canvas(
                        Modifier.fillMaxSize().graphicsLayer { alpha = coverAlpha.value }
                    ) {
                        // Beam sweeping from the top-right corner to bottom-left:
                        // solid new-mode color behind a glowing leading edge.
                        val beam = 0.22f
                        val p = reveal.value * (1f + beam)
                        val edge = (p - beam).coerceIn(0f, 1f)
                        val glow = (p - 0.045f).coerceIn(0f, 1f)
                        val head = p.coerceAtMost(1f)
                        drawRect(
                            brush = androidx.compose.ui.graphics.Brush.linearGradient(
                                0f to revealScheme.background,
                                edge to revealScheme.background,
                                glow to revealScheme.primary.copy(alpha = 0.55f),
                                head to androidx.compose.ui.graphics.Color.Transparent,
                                1f to androidx.compose.ui.graphics.Color.Transparent,
                                start = androidx.compose.ui.geometry.Offset(size.width, 0f),
                                end = androidx.compose.ui.geometry.Offset(0f, size.height),
                            )
                        )
                    }
                }
            }
        }
        quickAddRequested = savedInstanceState?.getBoolean(QUICK_ADD_STATE) == true
        handleLaunchIntent(intent)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean(QUICK_ADD_STATE, quickAddRequested)
        super.onSaveInstanceState(outState)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleLaunchIntent(intent)
    }

    private fun handleLaunchIntent(intent: Intent?) {
        if (intent?.getBooleanExtra(EXTRA_WIDGET_BUDGET, false) == true) {
            intent.removeExtra(EXTRA_WIDGET_BUDGET)
            widgetBudgetRequested = true
        }
        intent?.getLongExtra(EXTRA_WIDGET_EDIT, 0)?.takeIf { it > 0 }?.let {
            intent.removeExtra(EXTRA_WIDGET_EDIT)
            widgetEditId = it
        }
        if (intent?.getBooleanExtra(ZadNotifications.EXTRA_OPEN_ADD_EXPENSE, false) == true) {
            intent.removeExtra(ZadNotifications.EXTRA_OPEN_ADD_EXPENSE)
            quickAddRequested = true
        }
    }

    companion object {
        private const val EXTERNAL_GRACE_MS = 5 * 60_000L
        internal const val EXTRA_WIDGET_EDIT = "widget_edit_transaction"
        internal const val EXTRA_WIDGET_BUDGET = "widget_open_budget"
        private const val QUICK_ADD_STATE = "quick_add_pending"
    }
}

/** Screen position of the light/dark switch, set from Settings so the reveal starts there. */
object ThemeReveal {
    var origin: Offset = Offset.Unspecified
}

@Composable
fun ZadAppContent(vm: MainViewModel) {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) {
        val name by vm.userName.collectAsState()
        val unlocked by vm.appUnlocked.collectAsState()
        val lockEnabled by vm.appLockEnabled.collectAsState()
        val activity = androidx.compose.ui.platform.LocalContext.current as? MainActivity
        when {
            name.isEmpty() -> OnboardingScreen(vm)
            lockEnabled && !unlocked -> LockedScreen(onUnlock = {
                activity?.let {
                    AppLock.authenticate(
                        it,
                        onSuccess = { vm.markAppUnlocked() },
                        onFailed = { },
                    )
                }
            })
            else -> {
                // Keep the data flows running while the blank gate is shown, so numbers are never an empty initial value.
                vm.accounts.collectAsState(); vm.transactions.collectAsState(); vm.debts.collectAsState()
                vm.obligations.collectAsState(); vm.budgets.collectAsState(); vm.plans.collectAsState()
                vm.todaySpendPiasters.collectAsState(); vm.remainingMonthBudgetPiasters.collectAsState()
                val ready by vm.dataReady.collectAsState()
                if (ready) MainScaffold(vm) else androidx.compose.foundation.layout.Box(Modifier.fillMaxSize())
            }
        }
        val needsPassword by vm.needsPasswordPrompt.collectAsState()
        if (needsPassword) PasswordPromptDialog(vm)
    }
}

@Composable
fun MainScaffold(vm: MainViewModel) {
    val tab by vm.tab.collectAsState()
    val overlay by vm.overlay.collectAsState()
    val whatsNew by vm.whatsNew.collectAsState()
    LaunchedEffect(vm) { vm.maybeShowWhatsNew() }
    LaunchedEffect(whatsNew) {
        if (!whatsNew.isNullOrEmpty()) {
            vm.acknowledgeWhatsNew()
            vm.openOverlay(Overlay.WhatsNew)
        }
    }

    androidx.activity.compose.BackHandler(
        enabled = overlay != Overlay.None || tab != ZadTab.HOME,
    ) {
        when (val current = overlay) {
            is Overlay.EditPlan -> vm.openOverlay(Overlay.PlanDetail(current.planId))
            Overlay.None -> vm.setTab(ZadTab.HOME)
            else -> vm.closeOverlay()
        }
    }

    val activity = androidx.compose.ui.platform.LocalContext.current as? MainActivity
    val budgetRequested = activity?.widgetBudgetRequested == true
    val editId = activity?.widgetEditId
    LaunchedEffect(budgetRequested) {
        if (budgetRequested) { vm.closeOverlay(); vm.setTab(ZadTab.SETTINGS) }
    }
    LaunchedEffect(editId) {
        if (editId != null) {
            val row = ZadDatabase.get(vm.getApplication()).dao().transactionById(editId)
            if (row != null && !row.hidden && row.deletedAt == null) vm.openOverlay(Overlay.AddTransaction(row.type, row.id))
            activity?.consumeWidgetEdit()
        }
    }
    val quickAdd = activity?.quickAddRequested == true
    LaunchedEffect(quickAdd) {
        if (quickAdd) {
            vm.openOverlay(Overlay.AddTransaction("EXPENSE"))
            activity?.consumeQuickAdd()
        }
    }

    val undoOffer by vm.undo.collectAsState()
    val snackbarHost = remember { SnackbarHostState() }
    LaunchedEffect(undoOffer) {
        val offer = undoOffer ?: return@LaunchedEffect
        val result = kotlinx.coroutines.withTimeoutOrNull(5000) {
            snackbarHost.showSnackbar(offer.label, actionLabel = "رجّع", duration = SnackbarDuration.Indefinite)
        }
        if (result == SnackbarResult.ActionPerformed) vm.performUndo() else vm.dismissUndo()
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHost) },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = tab == ZadTab.HOME,
                    onClick = { vm.closeOverlay(); vm.setTab(ZadTab.HOME) },
                    icon = { Icon(Icons.Default.Home, contentDescription = null) },
                    label = { Text("الرئيسية", fontSize = 11.sp, fontWeight = FontWeight.Medium) },
                )
                NavigationBarItem(
                    selected = tab == ZadTab.ACCOUNTS,
                    onClick = { vm.closeOverlay(); vm.setTab(ZadTab.ACCOUNTS) },
                    icon = { Icon(Icons.Default.AccountBalanceWallet, contentDescription = null) },
                    label = { Text("الحسابات", fontSize = 11.sp) },
                )
                NavigationBarItem(
                    selected = tab == ZadTab.DEBTS,
                    onClick = { vm.closeOverlay(); vm.setTab(ZadTab.DEBTS) },
                    icon = { Icon(Icons.Default.Handshake, contentDescription = null) },
                    label = { Text("الديون", fontSize = 11.sp) },
                )
                NavigationBarItem(
                    selected = tab == ZadTab.OBLIGATIONS,
                    onClick = { vm.closeOverlay(); vm.setTab(ZadTab.OBLIGATIONS) },
                    icon = { Icon(Icons.Default.EventRepeat, contentDescription = null) },
                    label = { Text("الالتزامات", fontSize = 11.sp) },
                )
                NavigationBarItem(
                    selected = tab == ZadTab.PLANS,
                    onClick = { vm.closeOverlay(); vm.setTab(ZadTab.PLANS) },
                    icon = { Icon(Icons.Default.Savings, contentDescription = null) },
                    label = { Text("الخطط", fontSize = 11.sp) },
                )
                NavigationBarItem(
                    selected = tab == ZadTab.SETTINGS,
                    onClick = { vm.closeOverlay(); vm.setTab(ZadTab.SETTINGS) },
                    icon = { Icon(Icons.Default.Settings, contentDescription = null) },
                    label = { Text("الإعدادات", fontSize = 11.sp) },
                )
            }
        }
    ) { padding ->
        Box(Modifier.padding(padding)) {
        when (val current = overlay) {
            is Overlay.AddTransaction -> AddTransactionScreen(vm, current.type, current.editId)
            is Overlay.CardPurchase -> CardPurchaseScreen(vm, current.accountId)
            is Overlay.CardPayment -> CardPaymentScreen(vm, current.accountId)
            is Overlay.AddAccount -> AddAccountScreen(vm, current.editId)
            Overlay.AddDebt -> AddDebtScreen(vm)
            is Overlay.EditDebt -> AddDebtScreen(vm, current.debtId)
            is Overlay.DebtDetail -> DebtDetailScreen(vm, current.debtId)
            is Overlay.PayDebt -> PayDebtScreen(vm, current.debtId, current.paymentId)
            Overlay.AddObligation -> AddObligationScreen(vm)
            is Overlay.EditObligation -> AddObligationScreen(vm, current.obligationId)
            is Overlay.ObligationDetail -> ObligationHistoryScreen(vm, current.obligationId)
            is Overlay.PayOccurrence -> PayOccurrenceScreen(vm, current.occurrenceId, current.edit)
            Overlay.AddPlan -> AddPlanScreen(vm)
            is Overlay.EditPlan -> AddPlanScreen(vm, current.planId)
            is Overlay.PlanDetail -> PlanDetailScreen(vm, current.planId)
            Overlay.About -> AboutScreen(vm)
            Overlay.Charts -> ChartsScreen(vm)
            Overlay.Calendar -> CalendarScreen(vm)
            Overlay.Trash -> TrashScreen(vm)
            Overlay.FullLog -> FullLogScreen(vm)
            Overlay.Notes -> NotesScreen(vm)
            is Overlay.MonthClose -> MonthCloseScreen(vm, current.id)
            Overlay.MonthCloses -> MonthClosesScreen(vm)
            Overlay.Secrets -> SecretsScreen(vm)
            Overlay.Gifts -> GiftsScreen(vm)
            Overlay.RawData -> RawDataScreen(vm)
            Overlay.WhatsNew -> WhatsNewScreen(vm)
            Overlay.CrashReport -> CrashLogScreen(vm)
            Overlay.None -> AnimatedContent(
                targetState = tab,
                transitionSpec = { fadeIn(tween(240)) togetherWith fadeOut(tween(180)) },
                label = "tabContent",
            ) { t ->
                when (t) {
                    ZadTab.HOME -> HomeTab(vm)
                    ZadTab.ACCOUNTS -> AccountsTab(vm)
                    ZadTab.DEBTS -> DebtsTab(vm)
                    ZadTab.OBLIGATIONS -> ObligationsTab(vm)
                    ZadTab.PLANS -> PlansTab(vm)
                    ZadTab.SETTINGS -> SettingsTab(vm)
                }
            }
        }
        }
    }
}
