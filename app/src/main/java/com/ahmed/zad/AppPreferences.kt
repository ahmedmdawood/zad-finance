package com.ahmed.zad

import android.content.Context
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

class ZadPrefs(context: Context) {

    private val prefs = context.getSharedPreferences("zad_prefs", Context.MODE_PRIVATE)

    var seenReleaseVersionCode: Long
        get() = prefs.getLong("seen_release_version_code", 0L)
        set(value) = prefs.edit().putLong("seen_release_version_code", value).apply()

    var userName: String
        get() = prefs.getString("user_name", "") ?: ""
        set(v) = prefs.edit().putString("user_name", v).apply()

    var isSpecialIdentity: Boolean
        get() = prefs.getBoolean("special_identity", false)
        set(v) = prefs.edit().putBoolean("special_identity", v).apply()

    var themeId: String
        get() = prefs.getString("theme_id", "gold") ?: "gold"
        set(v) = prefs.edit().putString("theme_id", v).apply()

    var privacyHidden: Boolean
        get() = prefs.getBoolean("privacy_hidden", false)
        set(v) = prefs.edit().putBoolean("privacy_hidden", v).apply()

    /** -1 = theme default, 0 = light, 1 = dark. */
    var darkOverride: Int
        get() = prefs.getInt("dark_override", -1)
        set(v) = prefs.edit().putInt("dark_override", v).apply()

    var voiceEntryEnabled: Boolean
        get() = prefs.getBoolean("voice_entry", false)
        set(v) = prefs.edit().putBoolean("voice_entry", v).apply()

    var appLockEnabled: Boolean
        get() = prefs.getBoolean("app_lock", false)
        set(v) = prefs.edit().putBoolean("app_lock", v).apply()

    var quickAddEnabled: Boolean
        get() = prefs.getBoolean("quick_add", false)
        set(v) = prefs.edit().putBoolean("quick_add", v).apply()

    /** Secrets stay locked until the gate phrase is typed in the log search. */
    /** SAF folder the scheduled backups are written to; null means scheduling is off. */
    var backupTreeUri: String?
        get() = prefs.getString("backup_tree_uri", null)
        set(v) = prefs.edit().putString("backup_tree_uri", v).apply()

    /** True when the user wants the receipt images inside the scheduled backups. */
    var backupIncludeReceipts: Boolean
        get() = prefs.getBoolean("backup_include_receipts", true)
        set(v) = prefs.edit().putBoolean("backup_include_receipts", v).apply()

    /** The backup password, encrypted with a Keystore key. Never plain text. */
    var backupPasswordWrapped: String?
        get() = prefs.getString("backup_password_wrapped", null)
        set(v) = prefs.edit().putString("backup_password_wrapped", v).apply()

    /** Last successful scheduled backup, so the user can see it is really running. */
    var lastScheduledBackupAt: Long
        get() = prefs.getLong("last_scheduled_backup_at", 0L)
        set(v) = prefs.edit().putLong("last_scheduled_backup_at", v).apply()

    /** When the reminder alarm last fired; shown in the battery guide. */
    var lastReminderRunAt: Long
        get() = prefs.getLong("last_reminder_run_at", 0L)
        set(v) = prefs.edit().putLong("last_reminder_run_at", v).apply()

    /** When the widgets were last refreshed; shown in the battery guide. */
    var lastWidgetRefreshAt: Long
        get() = prefs.getLong("last_widget_refresh_at", 0L)
        set(v) = prefs.edit().putLong("last_widget_refresh_at", v).apply()

    /** Hide the app from screenshots and the recent-apps thumbnail. */
    var secureScreen: Boolean
        get() = prefs.getBoolean("secure_screen", false)
        set(v) = prefs.edit().putBoolean("secure_screen", v).apply()

    var secretsUnlocked: Boolean
        get() = prefs.getBoolean("secrets_unlocked", false)
        set(v) = prefs.edit().putBoolean("secrets_unlocked", v).apply()

    /** Ids of the secrets already found, stored as CSV so they survive updates and reinstalls. */
    var foundSecretsCsv: String
        get() = prefs.getString("found_secrets", "") ?: ""
        set(v) = prefs.edit().putString("found_secrets", v).apply()

    /** Widget taps per secret, stored as "45:2,47:1" so a tap survives the widget rebuilding itself. */
    var widgetSecretTaps: String
        get() = prefs.getString("widget_secret_taps", "") ?: ""
        set(v) = prefs.edit().putString("widget_secret_taps", v).apply()

    /** Lifetime hint budget: it only ever goes down, and ten is the hard ceiling. */
    var secretHintsUsed: Int
        get() = prefs.getInt("secret_hints_used", 0).coerceIn(0, SECRET_HINTS_TOTAL)
        set(v) = prefs.edit().putInt("secret_hints_used", v.coerceIn(0, SECRET_HINTS_TOTAL)).apply()

    /** Saved window for the home card's expenses face; 0 means "the default last 30 days". */
    var expenseRangeStart: Long
        get() = prefs.getLong("expense_range_start", 0L)
        set(v) = prefs.edit().putLong("expense_range_start", v).apply()

    var expenseRangeEnd: Long
        get() = prefs.getLong("expense_range_end", 0L)
        set(v) = prefs.edit().putLong("expense_range_end", v).apply()

    /** Start of the current spending cycle after a manual month close; 0 means the plain calendar month. */
    var cycleStartMillis: Long
        get() = prefs.getLong("cycle_start", 0L)
        set(v) = prefs.edit().putLong("cycle_start", v).apply()

    /** Secret 12: how many «قهوة» searches today, and which day they belong to. */
    var coffeeSearchDay: String
        get() = prefs.getString("coffee_day", "") ?: ""
        set(v) = prefs.edit().putString("coffee_day", v).apply()

    var coffeeSearchCount: Int
        get() = prefs.getInt("coffee_count", 0)
        set(v) = prefs.edit().putInt("coffee_count", v).apply()

    /** Secret 8: pull-downs at the top of the home list today, and which day they belong to. */
    var pullDownDay: String
        get() = prefs.getString("pulldown_day", "") ?: ""
        set(v) = prefs.edit().putString("pulldown_day", v).apply()

    var pullDownCount: Int
        get() = prefs.getInt("pulldown_count", 0)
        set(v) = prefs.edit().putInt("pulldown_count", v).apply()

    /** Secret 21: fast swipes counted inside the reports screen. */
    var reportsSwipeCount: Int
        get() = prefs.getInt("reports_swipe_count", 0)
        set(v) = prefs.edit().putInt("reports_swipe_count", v).apply()

    var budgetAlertsEnabled: Boolean
        get() = prefs.getBoolean("budget_alerts", true)
        set(v) = prefs.edit().putBoolean("budget_alerts", v).apply()

    /** Month key and highest threshold already announced, so each threshold fires once a month. */
    var budgetAlertMonth: String
        get() = prefs.getString("budget_alert_month", "") ?: ""
        set(v) = prefs.edit().putString("budget_alert_month", v).apply()

    var budgetAlertThreshold: Int
        get() = prefs.getInt("budget_alert_threshold", 0)
        set(v) = prefs.edit().putInt("budget_alert_threshold", v).apply()

    var weeklyDigestEnabled: Boolean
        get() = prefs.getBoolean("weekly_digest", false)
        set(v) = prefs.edit().putBoolean("weekly_digest", v).apply()

    /** User-defined account type names, one per line. */
    var customAccountTypes: List<String>
        get() = (prefs.getString("custom_account_types", "") ?: "").split("\n").filter { it.isNotBlank() }
        set(v) = prefs.edit().putString("custom_account_types", v.joinToString("\n")).apply()

    var dailyReminderEnabled: Boolean
        get() = prefs.getBoolean("daily_reminder", false)
        set(v) = prefs.edit().putBoolean("daily_reminder", v).apply()

    var dailyReminderMinutes: Int
        get() = prefs.getInt("daily_reminder_minutes", 20 * 60)
        set(v) = prefs.edit().putInt("daily_reminder_minutes", v).apply()

    var reminderIntervalHours: Int
        get() = prefs.getInt("reminder_interval_hours", 24).takeIf { it in ReminderTiming.hours } ?: 24
        set(v) = prefs.edit().putInt("reminder_interval_hours", v).apply()

    var reminderLastNotificationDate: String?
        get() = prefs.getString("reminder_last_date", null)
        set(v) = prefs.edit().putString("reminder_last_date", v).apply()

    var quickPresetAccountId: Long
        get() = prefs.getLong("quick_preset_account", 0L)
        set(v) = prefs.edit().putLong("quick_preset_account", v).apply()

    fun presetAmount(key: String): Long = prefs.getLong("quick_preset_$key", 0L)

    fun setPresetAmount(key: String, piasters: Long) {
        prefs.edit().putLong("quick_preset_$key", piasters).apply()
    }

    var reminderLastHabitDate: String?
        get() = prefs.getString("reminder_last_habit", null)
        set(v) = prefs.edit().putString("reminder_last_habit", v).apply()

    var smsParsingEnabled: Boolean
        get() = prefs.getBoolean("sms_parsing", false)
        set(v) = prefs.edit().putBoolean("sms_parsing", v).apply()

    var smsDefaultAccountId: Long
        get() = prefs.getLong("sms_default_account", 0L)
        set(v) = prefs.edit().putLong("sms_default_account", v).apply()

    var projectionDismissed: Boolean
        get() = prefs.getBoolean("projection_dismissed", false)
        set(v) = prefs.edit().putBoolean("projection_dismissed", v).apply()

    var userPhotoSet: Boolean
        get() = prefs.getBoolean("user_photo_set", false)
        set(v) = prefs.edit().putBoolean("user_photo_set", v).apply()

    var expectedSalaryExpression: String
        get() = prefs.getString("expected_salary_expression", "") ?: ""
        set(v) = prefs.edit().putString("expected_salary_expression", v).apply()

    var passwordSalt: String?
        get() = prefs.getString("pw_salt", null)
        set(v) = prefs.edit().putString("pw_salt", v).apply()

    var passwordVerifier: String?
        get() = prefs.getString("pw_verifier", null)
        set(v) = prefs.edit().putString("pw_verifier", v).apply()

    val hasPassword: Boolean
        get() = passwordSalt != null && passwordVerifier != null

    var failedAttempts: Int
        get() = prefs.getInt("pw_fails", 0)
        set(v) = prefs.edit().putInt("pw_fails", v).apply()

    var lockoutUntil: Long
        get() = prefs.getLong("lockout_until", 0L)
        set(v) = prefs.edit().putLong("lockout_until", v).apply()

    fun clearPassword() {
        prefs.edit().remove("pw_salt").remove("pw_verifier")
            .remove("pw_fails").remove("lockout_until").apply()
    }
}

// ---------- Privacy password (PBKDF2, never stored in plain text) ----------

object PrivacySecurity {

    private const val ITERATIONS = 120_000
    private const val KEY_BITS = 256

    fun newSalt(): ByteArray = ByteArray(16).also { SecureRandom().nextBytes(it) }

    fun hash(password: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(password.toCharArray(), salt, ITERATIONS, KEY_BITS)
        return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
    }

    fun verify(password: String, salt: ByteArray, expected: ByteArray): Boolean =
        MessageDigest.isEqual(hash(password, salt), expected)

    fun encode(data: ByteArray): String =
        android.util.Base64.encodeToString(data, android.util.Base64.NO_WRAP)

    fun decode(data: String): ByteArray =
        android.util.Base64.decode(data, android.util.Base64.NO_WRAP)
}
