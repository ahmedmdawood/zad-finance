package com.ahmed.zad

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Switch
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun SettingsTab(vm: MainViewModel) {
    val name by vm.userName.collectAsState()
    val themeId by vm.themeId.collectAsState()
    val hidden by vm.privacyHidden.collectAsState()
    val hasPassword by vm.hasPassword.collectAsState()
    val salaryExpr by vm.expectedSalary.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val photoSet by vm.userPhotoSet.collectAsState()
    val photoRevision by vm.userPhotoRevision.collectAsState()
    var showPhotoBrowser by remember { mutableStateOf(false) }
    val startPhotoPicker = rememberZadImagePicker(
        onUnavailable = { showPhotoBrowser = true },
        onPicked = { uri ->
            runCatching { context.contentResolver.openInputStream(uri) }.getOrNull()?.let(vm::saveUserPhoto)
        },
    )

    var nameDraft by remember(name) { mutableStateOf(name) }
    var salaryDraft by remember(salaryExpr) { mutableStateOf(salaryExpr) }
    var showPasswordDialog by remember { mutableStateOf(false) }
    var backupMessage by remember { mutableStateOf<String?>(null) }
    val voiceEnabled by vm.voiceEnabled.collectAsState()
    val budgets by vm.budgets.collectAsState()
    val transactions by vm.transactions.collectAsState()
    val appLockEnabled by vm.appLockEnabled.collectAsState()
    val quickAddEnabled by vm.quickAddEnabled.collectAsState()
    val weeklyDigestEnabled by vm.weeklyDigestEnabled.collectAsState()
    val dailyReminderEnabled by vm.dailyReminderEnabled.collectAsState()
    val reminderIntervalHours by vm.reminderIntervalHours.collectAsState()
    val accountsList by vm.accounts.collectAsState()
    val customCategories by vm.customCategories.collectAsState()
    val trashItems by vm.trash.collectAsState()

    var newCategoryName by remember { mutableStateOf("") }
    var newCategoryIcon by remember { mutableStateOf("أخرى") }
    var csvMonthOffset by remember { mutableStateOf(0) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }
    val csvLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv")
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                backupMessage = try {
                    val ym = java.time.YearMonth.now().minusMonths(csvMonthOffset.toLong())
                    exportMonthCsv(context, uri, transactions.filterNot { it.hidden }, accountsList, ym.year, ym.monthValue)
                    "اتعمل ملف الإكسل بنجاح"
                } catch (e: Exception) {
                    "فشل تصدير الملف"
                }
            }
        }
    }

    fun askNotificationPermission() {
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            try {
                notificationPermissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
            } catch (e: Exception) { }
        }
    }
    var budgetCategory by remember { mutableStateOf(EXPENSE_CATEGORIES.first()) }
    var budgetExpr by remember { mutableStateOf("") }

    val reportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                backupMessage = try {
                    generateMonthlyReport(context, uri, transactions.filterNot { it.hidden }, EXPENSE_CATEGORIES)
                    "اتعمل التقرير بنجاح"
                } catch (e: Exception) {
                    "فشل إنشاء التقرير"
                }
            }
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                backupMessage = try {
                    exportDatabase(context, vm.dbPath(), uri)
                    "اتعملت نسخة احتياطية بنجاح"
                } catch (e: Exception) {
                    "فشل النسخ الاحتياطي"
                }
            }
        }
    }
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                backupMessage = try {
                    importDatabase(context, vm.dbPath(), uri)
                    "اتستعدت النسخة. التطبيق هيقفل دلوقتي؛ افتحه من تاني."
                } catch (e: Exception) {
                    "فشلت الاستعادة: الملف مش نسخة زاد صالحة"
                }
            }
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Spacer(Modifier.height(4.dp))
        Text("الإعدادات", fontSize = 20.sp, fontWeight = FontWeight.Bold)
        SettingsVersionLine(vm)

        val crashFile = remember { java.io.File(context.filesDir, "last_crash.txt") }
        var crashText by remember { mutableStateOf(if (crashFile.exists()) runCatching { crashFile.readText() }.getOrDefault("") else "") }
        if (crashText.isNotBlank()) {
            val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("آخر عطل حصل في التطبيق", fontWeight = FontWeight.SemiBold)
                    Text("لو التطبيق قفل لوحده، انسخ التقرير ده وابعته عشان نحدد المشكلة بالظبط.", fontSize = 12.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = {
                            clipboard.setText(androidx.compose.ui.text.AnnotatedString(crashText))
                        }) { Text("نسخ التقرير", fontSize = 12.sp) }
                        OutlinedButton(onClick = {
                            runCatching { crashFile.delete() }
                            crashText = ""
                        }) { Text("مسح", fontSize = 12.sp) }
                    }
                }
            }
        }

        SettingsGroup("الحساب", "الاسم والصورة الشخصية") {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("الاسم", fontWeight = FontWeight.SemiBold)
                OutlinedTextField(
                    value = nameDraft,
                    onValueChange = { nameDraft = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                PressScaleButton(
                    onClick = { vm.changeName(nameDraft.trim()) },
                    enabled = nameDraft.isNotBlank() && nameDraft.trim() != name,
                ) { Text("حفظ الاسم") }
            }
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("الصورة الشخصية", fontWeight = FontWeight.SemiBold)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val photo = remember(photoSet, photoRevision) {
                        if (!photoSet) null else runCatching {
                            android.graphics.BitmapFactory.decodeFile(context.filesDir.resolve("user_photo.jpg").absolutePath)?.asImageBitmap()
                        }.getOrNull()
                    }
                    if (photo != null) {
                        Image(
                            bitmap = photo, contentDescription = null,
                            modifier = Modifier.size(52.dp).clip(CircleShape).border(2.dp, MaterialTheme.colorScheme.primary, CircleShape),
                            contentScale = ContentScale.Crop,
                        )
                    } else {
                        Box(
                            Modifier.size(52.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(name.firstOrNull()?.toString() ?: "؟", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text("بتظهر على بطاقتك في الرئيسية", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { showPhotoBrowser = true }) {
                                Text(if (photoSet) "تغيير" else "اختيار صورة", fontSize = 12.sp)
                            }
                            if (photoSet) {
                                OutlinedButton(onClick = { vm.clearUserPhoto() }) { Text("إزالة", fontSize = 12.sp) }
                            }
                        }
                        if (showPhotoBrowser) {
                            ZadPhotoBrowserDialog(
                                onPick = { uri ->
                                    showPhotoBrowser = false
                                    runCatching { context.contentResolver.openInputStream(uri) }.getOrNull()?.let(vm::saveUserPhoto)
                                },
                                onDismiss = { showPhotoBrowser = false },
                            )
                        }
                    }
                }
            }
        }

        SettingsGroup("السمات", "الألوان والوضع الداكن") {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("الثيم", fontWeight = FontWeight.SemiBold)
                val darkOverride by vm.darkOverride.collectAsState()
                val theme = themeById(themeId)
                val isDark = if (darkOverride == -1) theme.defaultDark else darkOverride == 1
                ThemePicker(selected = themeId, isDark = isDark, onSelect = { id, dark ->
                    vm.setTheme(id)
                    vm.setDarkOverride(if (dark) 1 else 0)
                })
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("الوضع الداكن", modifier = Modifier.weight(1f), fontSize = 14.sp)
                    Switch(
                        checked = isDark,
                        onCheckedChange = { vm.setDarkOverride(if (it) 1 else 0) },
                        modifier = Modifier.onGloballyPositioned { coords ->
                            val pos = coords.localToWindow(androidx.compose.ui.geometry.Offset.Zero)
                            ThemeReveal.origin = androidx.compose.ui.geometry.Offset(
                                pos.x + coords.size.width / 2f,
                                pos.y + coords.size.height / 2f,
                            )
                        },
                    )
                }
            }
        }

        SettingsGroup("الخصوصية والأمان", "إخفاء الأرقام وحماية العمليات وقفل التطبيق") {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("الخصوصية", fontWeight = FontWeight.SemiBold)
                Text("العمليات المخفية محمية في السجل ومش بتظهر في تصدير CSV أو PDF. النسخة الاحتياطية الكاملة بتشملها، فاحفظها في مكان آمن.", fontSize = 12.sp)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("إخفاء الأرقام", modifier = Modifier.weight(1f), fontSize = 14.sp)
                    Switch(checked = hidden, onCheckedChange = { vm.onEyeTapped() })
                }
                if (hasPassword) {
                    OutlinedButton(onClick = { vm.clearPassword() }, enabled = transactions.none { it.hidden }, modifier = Modifier.fillMaxWidth()) {
                        Text("إزالة كلمة مرور العرض")
                    }
                    if (transactions.any { it.hidden }) Text("لازم تلغي إخفاء العمليات بكلمة المرور من السجل قبل إزالة كلمة المرور.", fontSize = 12.sp)
                } else {
                    OutlinedButton(onClick = { showPasswordDialog = true }, modifier = Modifier.fillMaxWidth()) {
                        Text("تعيين كلمة مرور لإظهار الأرقام")
                    }
                }
            }
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("الأمان", fontWeight = FontWeight.SemiBold)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("قفل التطبيق بالبصمة أو قفل الجهاز", modifier = Modifier.weight(1f), fontSize = 14.sp)
                    Switch(checked = appLockEnabled, onCheckedChange = { vm.setAppLockEnabled(it) })
                }
            }
        }

        SettingsGroup("الإدخال والإشعارات", "الإدخال الصوتي والتنبيهات والتذكير") {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("الإدخال الصوتي", fontWeight = FontWeight.SemiBold)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("قول المبلغ بدل ما تكتبه", modifier = Modifier.weight(1f), fontSize = 14.sp)
                    Switch(checked = voiceEnabled, onCheckedChange = { vm.setVoiceEnabled(it) })
                }
                Text(
                    "اختياري بالكامل والتطبيق شغال من غيره. التعرف الصوتي ممكن يغلط أحيانًا، فراجع المبلغ قبل الحفظ. بيشتغل أوفلاين بعد أول تحميل لحزمة اللغة.",
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (voiceEnabled) {
                    SpeechInstallPrompt()
                }
            }
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("الإشعارات", fontWeight = FontWeight.SemiBold)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("إضافة مصروف سريعة من الإشعارات", modifier = Modifier.weight(1f), fontSize = 14.sp)
                    Switch(checked = quickAddEnabled, onCheckedChange = {
                        if (it) askNotificationPermission()
                        vm.setQuickAddEnabled(it)
                    })
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("ملخص أسبوعي (الجمعة ٦ مساءً)", modifier = Modifier.weight(1f), fontSize = 14.sp)
                    Switch(checked = weeklyDigestEnabled, onCheckedChange = {
                        if (it) askNotificationPermission()
                        vm.setWeeklyDigestEnabled(it)
                    })
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("تنبيه ٧٥٪ و٩٠٪ من ميزانية الشهر", modifier = Modifier.weight(1f), fontSize = 14.sp)
                    Switch(
                        checked = vm.budgetAlertsEnabled.collectAsState().value,
                        onCheckedChange = {
                            if (it) askNotificationPermission()
                            vm.setBudgetAlertsEnabled(it)
                        },
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("تذكير بتسجيل المصاريف", modifier = Modifier.weight(1f), fontSize = 14.sp)
                    Switch(checked = dailyReminderEnabled, onCheckedChange = {
                        if (it) askNotificationPermission()
                        vm.setExpenseReminder(it, reminderIntervalHours)
                    })
                }
                if (dailyReminderEnabled) {
                    Text("التكرار", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(1 to "كل ساعة", 2 to "كل ساعتين", 3 to "كل ٣ ساعات",
                            6 to "كل ٦ ساعات", 24 to "مرة في اليوم").forEach { (hours, label) ->
                            FilterChip(
                                selected = reminderIntervalHours == hours,
                                onClick = { vm.setExpenseReminder(true, hours) },
                                label = { Text(label, fontSize = 12.sp) },
                            )
                        }
                    }
                    Text("فيه مراجعة للمصاريف كل مساء. والتذكير المتكرر بيظهر لو لسه ما سجّلتش حركة. مفيش تذكير من ١١ بالليل لحد ٨ الصبح.",
                        fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        SettingsGroup("أنواع الحسابات", "إدارة أسماء الأنواع المخصصة") { AccountTypeManagement(vm) }

        SettingsGroup("أزرار الودجت", "احفظ مبالغ الأزرار السريعة والحساب اللي بتصرف منه") {
            WidgetPresetSettings(accountsList)
        }

        SettingsGroup("الجديد في زاد", "كل اللي اتضاف واتصلح، واللي جاي") {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val (added, fixed, releases) = releaseCounts()
                Text(
                    "${arabicDigits(added.toString())} ميزة و${arabicDigits(fixed.toString())} تصليح في " +
                        "${arabicDigits(releases.toString())} إصدارات.",
                    fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                )
                Button(onClick = { vm.openOverlay(Overlay.WhatsNew) }, modifier = Modifier.fillMaxWidth()) {
                    Text("افتح الجديد في زاد")
                }
            }
        }

        SettingsGroup("آخر عطل محلي", "تقرير تقني للعطل الأخير، من غير أي بيانات مالية") {
            CrashLogSettingsCard()
            androidx.compose.foundation.layout.Row(
                Modifier.padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
            ) {
                androidx.compose.material3.OutlinedButton(onClick = { vm.openOverlay(Overlay.CrashReport) }) {
                    Text("عرض آخر عطل")
                }
            }
        }

        SettingsGroup("أسرار زاد", "خمسين سر مخبّى في البرنامج، وتلميحات محدودة") {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val found = vm.foundSecrets.collectAsState().value
                val unlocked = vm.secretsUnlocked.collectAsState().value
                Text(
                    if (unlocked) "لقيت ${arabicDigits(found.size.toString())} من ${arabicDigits(SECRET_TOTAL.toString())}"
                    else "لسه مقفولة — فيه جملة واحدة في بحث السجل بتفتحها.",
                    fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                )
                Button(onClick = { vm.openOverlay(Overlay.Secrets) }, modifier = Modifier.fillMaxWidth()) {
                    Text("افتح صفحة الأسرار")
                }
            }
        }

        SettingsGroup("إغلاق الشهر", "اقفل الفترة الحالية وابدأ فترة جديدة مع مقارنة محفوظة", titleModifier = secretTaps(vm, 40, 3)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "إغلاق الشهر يقفل الفترة الحالية ويبدأ فترة جديدة من دلوقتي، ويحفظ مقارنة بالفترة اللي قبلها: إيه اللي زاد وإيه الفئات الجديدة. الحركات القديمة بتفضل في السجل والتقارير زي ما هي.",
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Button(onClick = { vm.closeCurrentMonth() }, modifier = Modifier.fillMaxWidth()) { Text("إغلاق الشهر الحالي") }
                val closes = vm.monthCloses.collectAsState().value
                if (closes.isNotEmpty()) {
                    TextButton(onClick = { vm.openOverlay(Overlay.MonthCloses) }) {
                        Text("مقارنات الشهر المحفوظة (${arabicDigits(closes.size.toString())})")
                    }
                    closes.take(3).forEach { row ->
                        Text(
                            "${row.label}: " + if (hidden) MASKED_MONEY else formatMoney(row.totalPiasters),
                            fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        val budgetActivity = context as? MainActivity
        SettingsGroup("ميزانيات الفئات", "حدود شهرية للمصاريف حسب الفئة", budgetActivity?.widgetBudgetRequested == true,
            onOpenedFromWidget = { budgetActivity?.widgetBudgetRequested = false }) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("حدود المصاريف الشهرية", fontWeight = FontWeight.SemiBold)
                Text("مثال: حدد للأكل ٢٠٠٠ جنيه في الشهر. زاد يجمع مصاريف الأكل وينبهك لو هتعدي الحد. ده تنبيه بس، مش حساب جديد ولا خصم إضافي، ومش بيمنعك تصرف.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                budgets.forEach { budget ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.weight(1f)) {
                            Text(budget.category, fontSize = 14.sp, maxLines = 1)
                            Text(
                                "حد الشهر: " + formatMoney(budget.limitPiasters),
                                fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        TextButton(onClick = { vm.clearBudget(budget.category) }) {
                            Text("إزالة", fontSize = 12.sp)
                        }
                    }
                }
                CategoryChips(selected = budgetCategory, categories = vm.allCategories(), onSelect = { budgetCategory = it })
                CalculatorAmountInput(value = budgetExpr, onValueChange = { budgetExpr = it }, label = "حد الشهر للفئة المختارة")
                PressScaleButton(
                    onClick = {
                        try {
                            val (p, _) = evaluateToPiasters(budgetExpr)
                            if (p > 0) { vm.setBudget(budgetCategory, budgetExpr); budgetExpr = "" }
                        } catch (e: EvalException) { }
                    },
                    enabled = budgetExpr.isNotBlank(),
                ) { Text("حفظ ميزانية $budgetCategory") }
            }
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("فئات مخصصة", fontWeight = FontWeight.SemiBold)
                if (customCategories.isNotEmpty()) {
                    customCategories.forEach { category -> CategoryManagementRow(vm, category) }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.foundation.layout.FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.width(120.dp),
                    ) {
                        categoryPickerIcons.forEach { (key, icon) ->
                            val selected = key == newCategoryIcon
                            Box(
                                Modifier
                                    .size(30.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(
                                        if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
                                        else MaterialTheme.colorScheme.surfaceVariant,
                                    )
                                    .clickable { newCategoryIcon = key },
                                contentAlignment = Alignment.Center,
                            ) {
                                androidx.compose.material3.Icon(
                                    androidx.compose.ui.res.painterResource(icon), contentDescription = key,
                                    modifier = Modifier.size(17.dp),
                                    tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    OutlinedTextField(
                        value = newCategoryName,
                        onValueChange = { newCategoryName = it },
                        modifier = Modifier.weight(1f),
                        placeholder = { Text("اسم الفئة الجديدة", fontSize = 13.sp) },
                        singleLine = true,
                    )
                }
                PressScaleButton(
                    onClick = {
                        vm.addCategory(newCategoryName, newCategoryIcon, "#5C6BC0")
                        newCategoryName = ""
                        newCategoryIcon = "أخرى"
                    },
                    enabled = newCategoryName.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("إضافة الفئة") }
            }
        }

        SettingsGroup("البيانات والتقارير", "PDF وExcel / CSV والنسخ الاحتياطي") {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("التقرير الشهري", fontWeight = FontWeight.SemiBold)
                Text(
                    "ملخص PDF لدخلك ومصروفاتك الشهر ده، مقسومة على الفئات.",
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedButton(
                    onClick = {
                        runCatching { reportLauncher.launch("zad-report.pdf") }.onFailure {
                            scope.launch {
                                backupMessage = try {
                                    val target = downloadsUri(context, "zad-report.pdf", "application/pdf")
                                    if (target == null) {
                                        "فشل إنشاء التقرير"
                                    } else {
                                        generateMonthlyReport(context, target, transactions.filterNot { it.hidden }, EXPENSE_CATEGORIES)
                                        "اتحفظ التقرير في التنزيلات"
                                    }
                                } catch (e: Exception) {
                                    "فشل إنشاء التقرير"
                                }
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("إنشاء تقرير الشهر (PDF)") }
            }
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("النسخ الاحتياطي", fontWeight = FontWeight.SemiBold)
                Text(
                    "بياناتك كلها محلية على جهازك. اعمل نسخة احتياطية واحتفظ بيها في مكان آمن.",
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            runCatching { exportLauncher.launch("zad-backup.db") }.onFailure {
                                scope.launch {
                                    backupMessage = try {
                                        val target = downloadsUri(context, "zad-backup.db", "application/octet-stream")
                                        if (target == null) {
                                            "فشل النسخ الاحتياطي"
                                        } else {
                                            exportDatabase(context, vm.dbPath(), target)
                                            "اتحفظت النسخة الاحتياطية في التنزيلات"
                                        }
                                    } catch (e: Exception) {
                                        "فشل النسخ الاحتياطي"
                                    }
                                }
                            }
                        },
                        modifier = Modifier.weight(1f),
                    ) { Text("نسخ احتياطي", fontSize = 13.sp) }
                    OutlinedButton(
                        onClick = {
                            runCatching { importLauncher.launch(arrayOf("*/*")) }.onFailure {
                                backupMessage = "مفيش تطبيق ملفات على الجهاز يقدر يفتح النسخة الاحتياطية"
                            }
                        },
                        modifier = Modifier.weight(1f),
                    ) { Text("استعادة", fontSize = 13.sp) }
                }
                backupMessage?.let { Text(it, fontSize = 12.sp, color = MaterialTheme.colorScheme.primary) }
            }
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("تصدير Excel / CSV", fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = csvMonthOffset == 0,
                        onClick = { csvMonthOffset = 0 },
                        label = { Text("الشهر ده", fontSize = 12.sp) },
                    )
                    FilterChip(
                        selected = csvMonthOffset == 1,
                        onClick = { csvMonthOffset = 1 },
                        label = { Text("الشهر اللي فات", fontSize = 12.sp) },
                    )
                }
                PressScaleButton(
                    onClick = {
                        val ym = java.time.YearMonth.now().minusMonths(csvMonthOffset.toLong())
                        val fileName = "zad-${ym.year}-" + "%02d".format(ym.monthValue) + ".csv"
                        runCatching { csvLauncher.launch(fileName) }.onFailure {
                            scope.launch {
                                backupMessage = try {
                                    val target = downloadsUri(context, fileName, "text/csv")
                                    if (target == null) {
                                        "فشل تصدير الملف"
                                    } else {
                                        exportMonthCsv(context, target, transactions.filterNot { it.hidden }, accountsList, ym.year, ym.monthValue)
                                        "اتحفظ الملف في التنزيلات"
                                    }
                                } catch (e: Exception) {
                                    "فشل تصدير الملف"
                                }
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    androidx.compose.material3.Icon(
                        androidx.compose.ui.res.painterResource(R.drawable.ic_download), contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("تصدير الشهر المختار (Excel / CSV)")
                }
            }
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier.fillMaxWidth().clickable { vm.openOverlay(Overlay.Trash) },
        ) {
            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("سلة المحذوفات", fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Text(
                    if (trashItems.isEmpty()) "" else trashItems.size.toString(),
                    fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text("‹", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        }

        OutlinedButton(onClick = vm::showWhatsNew, modifier = Modifier.fillMaxWidth()) { Text("الجديد في زاد") }

        SettingsGroup("نسخة مشفّرة ومجدولة", "AES-256-GCM بكلمة سر، ونسخ تلقائي في فولدر تختاره") {
            EncryptedBackupSettings(vm)
        }

        SettingsGroup("تنظيم أموالك", "المرتب المتوقع والملاحظات") {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("المرتب الشهري المتوقع", fontWeight = FontWeight.SemiBold)
                OutlinedTextField(
                    value = salaryDraft,
                    onValueChange = { salaryDraft = it },
                    singleLine = true, visualTransformation = arabicNumberField,
                    placeholder = { Text("مثال: 2500") },
                    modifier = Modifier.fillMaxWidth(),
                )
                if (salaryDraft.isNotBlank()) {
                    val salaryPreview = try {
                        evaluateToPiasters(salaryDraft).first to null
                    } catch (e: EvalException) {
                        null to (e.message ?: "خطأ")
                    }
                    if (salaryPreview.first != null) {
                        Text("= ${formatMoney(salaryPreview.first!!)}", color = MaterialTheme.colorScheme.primary, fontSize = 13.sp)
                    } else {
                        Text(salaryPreview.second ?: "", color = MaterialTheme.colorScheme.error, fontSize = 13.sp)
                    }
                }
                PressScaleButton(onClick = { vm.setExpectedSalary(salaryDraft.trim()) }) { Text("حفظ المرتب") }
            }
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("الملاحظات", fontWeight = FontWeight.SemiBold)
                Text("ملاحظاتك وتذكيراتك، والمميزة تفضل فوق دايماً.", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                PressScaleButton(onClick = { vm.openOverlay(Overlay.Notes) }, modifier = Modifier.fillMaxWidth()) { Text("فتح الملاحظات") }
            }
        }

        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier.fillMaxWidth().clickable { vm.openOverlay(Overlay.About) },
        ) {
            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("عن زاد", fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Text("‹", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }


        Spacer(Modifier.height(24.dp))
    }

    if (showPasswordDialog) {
        var pw by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showPasswordDialog = false },
            title = { Text("كلمة مرور العرض") },
            text = {
                Column {
                    Text("هتحتاجها كل مرة تظهر فيها الأرقام. من غيرها الأرقام تفضل مخفية.", fontSize = 13.sp)
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = pw,
                        onValueChange = { pw = it },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                    )
                }
            },
            confirmButton = {
                PressScaleButton(
                    onClick = { vm.setPassword(pw); showPasswordDialog = false },
                    enabled = pw.length >= 4,
                ) { Text("حفظ") }
            },
            dismissButton = { PressScaleButton(onClick = { showPasswordDialog = false }) { Text("إلغاء") } },
        )
    }
}

@Composable
fun AboutScreen(vm: MainViewModel) {
    val uriHandler = LocalUriHandler.current
    val special by vm.isSpecial.collectAsState()
    var eggTaps by remember { mutableStateOf(0) }
    var showEgg by remember { mutableStateOf(false) }
    var creditTaps by remember { mutableStateOf(0) }
    var aboutVersionTaps by remember { mutableStateOf(0) }
    var secretLine by remember { mutableStateOf<String?>(null) }
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Spacer(Modifier.height(8.dp))

        // Hero: brand block with a two-tone wash.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(26.dp))
                .background(
                    Brush.linearGradient(
                        listOf(
                            MaterialTheme.colorScheme.primary,
                            MaterialTheme.colorScheme.tertiary,
                            MaterialTheme.colorScheme.secondary,
                        )
                    )
                )
                .padding(horizontal = 22.dp, vertical = 26.dp)
                .clickable {
                    eggTaps++
                    if (eggTaps >= 5) {
                        vm.markSecretFound(41)
                        showEgg = true
                        eggTaps = 0
                    }
                },
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    "زاد",
                    fontSize = 46.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.onPrimary,
                )
                Text(
                    "إدارة أموالك، بطريقتك.",
                    fontSize = 15.sp,
                    color = MaterialTheme.colorScheme.onPrimary,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    listOf(R.drawable.ic_coins, R.drawable.ic_chart, R.drawable.ic_target).forEach { icon ->
                        androidx.compose.material3.Icon(
                            androidx.compose.ui.res.painterResource(icon), contentDescription = null,
                            modifier = Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onPrimary,
                        )
                    }
                }
            }
        }

        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("ليه زاد؟", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Text(
                    "زاد اتعمل عشان حد زيك: عارف إن الفلوس بتيجي وبتروح، بس مش عارف بالظبط معاه كام، " +
                        "ولا فلوسه فين، ولا بيصرفها في إيه. بدل ما تقعد تجمع الحكاية من كذا مكان، " +
                        "زاد بيلمها لك في مكان واحد: حساباتك، دخلك، مصروفك، ديونك، بطاقاتك، " +
                        "والتزاماتك وخططك.",
                    fontSize = 14.sp, lineHeight = 22.sp,
                )
                Text(
                    "كله على جهازك، من غير إنترنت ولا حسابات.",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Text(
            "«احلم وإحنا ننفذ.»",
            fontSize = 18.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.align(Alignment.CenterHorizontally),
        )

        if (special) {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Row(
                    Modifier.padding(14.dp).fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    AdBadge()
                    Spacer(Modifier.padding(horizontal = 5.dp))
                    Text("أحمد داود", color = GoldColor, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                }
                TextButton(
                    onClick = { vm.clearSpecialIdentity() },
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                ) { Text("رجّع الاسم العادي", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }

        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(
                Modifier.padding(16.dp).fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    "الإصدار " + arabicDigits(zadReleases.first().version),
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.clickable {
                        aboutVersionTaps++
                        if (aboutVersionTaps >= 3) {
                            aboutVersionTaps = 0
                            if (vm.markSecretFound(43)) secretLine = "لقيت سر: بداية الحكاية."
                        }
                    },
                )
                Text(
                    "Created with care by ahmed dawood", fontSize = 14.sp, fontWeight = FontWeight.Medium,
                    modifier = Modifier.clickable {
                        creditTaps++
                        if (creditTaps >= 7) {
                            creditTaps = 0
                            if (vm.markSecretFound(42)) secretLine = "لقيت سر: من أول نسخة."
                        }
                    },
                )
                Text("EST. 2026", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = { uriHandler.openUri("https://www.instagram.com/rzzx08/") },
                modifier = Modifier.weight(1f),
            ) { Text("Instagram", fontSize = 13.sp) }
            OutlinedButton(
                onClick = { uriHandler.openUri("https://www.linkedin.com/in/ahmedmohameddawood/") },
                modifier = Modifier.weight(1f),
            ) { Text("LinkedIn", fontSize = 13.sp) }
        }

        PressScaleButton(onClick = { vm.closeOverlay() }, modifier = Modifier.fillMaxWidth()) { Text("رجوع") }
        Spacer(Modifier.height(24.dp))
    }

    secretLine?.let { line ->
        SecretFoundBanner(line, modifier = Modifier.fillMaxWidth())
    }
    if (showEgg) {
        EasterEggDialog(onClose = { showEgg = false })
    }
}

/** The old secret, redrawn: dark card, gold coins, drawn sparkle, no emoji. */
@Composable
fun EasterEggDialog(onClose: () -> Unit) {
    val spin by rememberInfiniteTransition(label = "coins").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2400, easing = LinearEasing)),
        label = "coinfall",
    )
    val gold = androidx.compose.ui.graphics.Color(0xFFC9A227)
    AlertDialog(
        onDismissRequest = onClose,
        containerColor = androidx.compose.ui.graphics.Color(0xFF0A0906),
        confirmButton = { PressScaleButton(onClick = onClose) { Text("تمام", color = gold) } },
        icon = {
            androidx.compose.material3.Icon(
                androidx.compose.ui.res.painterResource(com.ahmed.zad.R.drawable.ic_sparkle), contentDescription = null,
                tint = gold, modifier = Modifier.size(26.dp),
            )
        },
        title = { Text("انت لقيت السر", fontWeight = FontWeight.Bold, color = gold) },
        text = {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Canvas(Modifier.fillMaxWidth().height(120.dp)) {
                    val deep = androidx.compose.ui.graphics.Color(0xFF8C6D1F)
                    for (i in 0 until 18) {
                        val frac = (i * 0.618034f) % 1f
                        val speed = 0.55f + (i % 5) * 0.11f
                        val y = ((spin * speed + i * 0.13f) % 1f) * size.height
                        val x = frac * size.width
                        val r = 6f + (i % 3) * 3f
                        drawCircle(deep, radius = r + 2f, center = androidx.compose.ui.geometry.Offset(x, y))
                        drawCircle(gold, radius = r, center = androidx.compose.ui.geometry.Offset(x, y))
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "ده سر صغير مخباه ليك. كل قرش دهب بينزل هنا هو قرش هتوفره بإذن الله.",
                    fontSize = 13.sp, lineHeight = 20.sp,
                    color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.9f),
                )
            }
        },
    )
}

/** One self-contained, accessible accordion row, closed until the user opens it. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun SettingsGroup(title: String, subtitle: String, openFromWidget: Boolean = false,
                          onOpenedFromWidget: () -> Unit = {}, titleModifier: Modifier = Modifier,
                          content: @Composable () -> Unit) {
    var expanded by androidx.compose.runtime.saveable.rememberSaveable(title) { mutableStateOf(false) }
    val bringIntoView = remember { androidx.compose.foundation.relocation.BringIntoViewRequester() }
    androidx.compose.runtime.LaunchedEffect(openFromWidget) {
        if (openFromWidget) { expanded = true; kotlinx.coroutines.delay(200); bringIntoView.bringIntoView(); onOpenedFromWidget() }
    }
    Card(
        modifier = Modifier.fillMaxWidth().animateContentSize().bringIntoViewRequester(bringIntoView),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column {
            Row(
                modifier = Modifier.fillMaxWidth().clickable { expanded = !expanded }.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(title, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, modifier = titleModifier)
                    Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                }
                Text(if (expanded) "⌃" else "⌄", fontSize = 22.sp, color = MaterialTheme.colorScheme.primary)
            }
            if (expanded) {
                androidx.compose.material3.HorizontalDivider(modifier = Modifier.padding(horizontal = 14.dp))
                content()
            }
        }
    }
}


@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun WidgetPresetSettings(accounts: List<AccountEntity>) {
    val context = LocalContext.current
    val prefs = remember(context) { ZadPrefs(context) }
    val liquid = accounts.filterNot { it.type == "CREDIT" }
    var accountId by remember { mutableStateOf(prefs.quickPresetAccountId.takeIf { it > 0 }) }
    var status by remember { mutableStateOf("") }
    val drafts = remember {
        androidx.compose.runtime.mutableStateMapOf<WidgetPreset, String>().apply {
            WidgetPreset.entries.forEach { preset ->
                this[preset] = prefs.presetAmount(preset.name).takeIf { it > 0 }
                    ?.let { java.math.BigDecimal.valueOf(it, 2).toPlainString() }.orEmpty()
            }
        }
    }
    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("اختار حساب للتسجيل بضغطة. سيب المبلغ فاضي لو عايز الزر يفتح خانة المبلغ بدل الحفظ المباشر.")
        AccountChips(liquid, accountId) { accountId = it }
        WidgetPreset.entries.forEach { preset ->
            OutlinedTextField(drafts[preset].orEmpty(), { drafts[preset] = it.take(24) },
                label = { Text("${preset.label} بالجنيه") }, singleLine = true, visualTransformation = arabicNumberField,
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal))
        }
        TextButton(onClick = {
            val parsed = WidgetPreset.entries.associateWith { preset ->
                val value = drafts[preset].orEmpty()
                if (value.isBlank()) 0L else parseQuickAmount(value)
            }
            val selected = liquid.firstOrNull { it.id == accountId }
            when {
                parsed.values.any { it == null } -> status = "راجع المبالغ، لازم تكون أكبر من صفر."
                selected == null && parsed.values.any { (it ?: 0L) > 0L } -> status = "اختار الحساب اللي هيتخصم منه."
                else -> {
                    prefs.quickPresetAccountId = selected?.id ?: 0L
                    parsed.forEach { (preset, amount) -> prefs.setPresetAmount(preset.name, amount ?: 0L) }
                    BalanceWidgetProvider.refresh(context)
                    status = "اتحفظت أزرار الودجت."
                }
            }
        }) { Text("حفظ أزرار الودجت") }
        if (status.isNotBlank()) Text(status)
    }
}

/** The version line in Settings: seven taps open the night-gold secret. */
@Composable
private fun SettingsVersionLine(vm: MainViewModel) {
    var taps by remember { mutableStateOf(0) }
    Text(
        "زاد " + arabicDigits(zadReleases.first().version),
        fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.clickable {
            taps++
            if (taps >= 7) { taps = 0; vm.markSecretFound(39) }
        },
    )
}
