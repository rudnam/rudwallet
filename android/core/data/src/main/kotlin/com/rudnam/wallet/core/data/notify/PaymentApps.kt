package com.rudnam.wallet.core.data.notify

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import androidx.core.content.edit
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.Collator
import java.util.Currency
import javax.inject.Inject
import javax.inject.Singleton

/** An app on the phone, by its package and the name the phone shows. */
data class PhoneApp(val packageName: String, val label: String)

/**
 * The apps whose payment notifications are read besides the built-in ones
 * ([PAYMENT_APPS]): the user's bank or e-wallet, or the messaging app their
 * bank texts them in, picked in Settings › Payment notifications › Other
 * apps. Their notifications leave the phone only when they show an amount
 * with a currency ([mayBePayment]); the server reads them (internal/notify,
 * ParseAny) and keeps none that aren't payments.
 */
interface PaymentApps {
    /** The picked apps, by name. */
    val picked: StateFlow<List<PhoneApp>>

    /** The phone's apps that could be picked (those with an icon in the launcher, but RudWallet and the built-in ones), by name. */
    fun installed(): List<PhoneApp>

    fun pick(app: PhoneApp)

    fun unpick(packageName: String)

    /** The apps switched off, built-in or picked: theirs aren't read. */
    val off: StateFlow<Set<String>>

    fun setOn(packageName: String, on: Boolean)

    /** The app's icon, if the phone still has it. */
    fun icon(packageName: String): Drawable?

    /** The app's name if it's picked, else null: what the listener asks of each notification. */
    fun pickedName(packageName: String): String? = picked.value.firstOrNull { it.packageName == packageName }?.label
}

@Singleton
class PhonePaymentApps @Inject constructor(@ApplicationContext private val context: Context) : PaymentApps {
    // Beside the queue of notifications (PaymentNotificationOutbox), which the listener reads too.
    private val prefs = context.getSharedPreferences("payment-notifications", Context.MODE_PRIVATE)
    private val pm: PackageManager = context.packageManager

    private val _picked = MutableStateFlow(load())
    override val picked: StateFlow<List<PhoneApp>> = _picked.asStateFlow()

    /** Kept as "package\tlabel", so the name shows even for an app removed since. */
    private fun load(): List<PhoneApp> = prefs.getStringSet(PICKED, emptySet()).orEmpty()
        .map { it.substringBefore('\t').let { pkg -> PhoneApp(pkg, it.substringAfter('\t', pkg)) } }
        .sortedWith(compareBy(Collator.getInstance()) { it.label })

    private fun save(apps: List<PhoneApp>) {
        prefs.edit(commit = true) { putStringSet(PICKED, apps.map { "${it.packageName}\t${it.label}" }.toSet()) }
        _picked.value = load()
    }

    private val _off = MutableStateFlow(prefs.getStringSet(OFF, emptySet()).orEmpty().toSet())
    override val off: StateFlow<Set<String>> = _off.asStateFlow()

    override fun setOn(packageName: String, on: Boolean) {
        val off = if (on) _off.value - packageName else _off.value + packageName
        prefs.edit(commit = true) { putStringSet(OFF, off) }
        _off.value = off
    }

    override fun installed(): List<PhoneApp> {
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(launcher, 0)
            .map { it.activityInfo.packageName }
            .distinct()
            .filter { it != context.packageName && it !in PAYMENT_APPS }
            .map { PhoneApp(it, label(it)) }
            .sortedWith(compareBy(Collator.getInstance()) { it.label })
    }

    private fun label(packageName: String): String =
        runCatching { pm.getApplicationLabel(pm.getApplicationInfo(packageName, 0)).toString() }.getOrDefault(packageName)

    override fun pick(app: PhoneApp) {
        save(_picked.value.filterNot { it.packageName == app.packageName } + app)
        setOn(app.packageName, true)
    }

    override fun unpick(packageName: String) = save(_picked.value.filterNot { it.packageName == packageName })

    override fun icon(packageName: String): Drawable? = runCatching { pm.getApplicationIcon(packageName) }.getOrNull()

    private companion object {
        const val PICKED = "apps"
        const val OFF = "apps-off"
    }
}

/**
 * Whether a notification may be about a payment: it shows an amount with a
 * currency ("₱250.00", "PHP 250.00", "12,50 €", "Rs.500"). Only those leave the
 * phone from a picked app, so a messaging app's chats without one stay
 * here. The server decides the rest.
 */
fun mayBePayment(title: String, text: String): Boolean {
    val all = "$title\n$text"
    return amountWithSign.containsMatchIn(all) ||
        amountWithCode.findAll(all).any { m -> (m.groupValues[1].ifEmpty { m.groupValues[2] }) in currencyCodes }
}

private const val NUMBER = """\d[\d,.'  ]*"""

// The signs internal/notify reads (amount.go, symbols), touching the number or a space from it.
private const val SIGNS = """US\$|C\$|CA\$|A\$|AU\$|NZ\$|S\$|HK\$|NT\$|MX\$|R\$|CN¥|Rs\.?|Rp|RM|zł|Kč|Ft|lei|kr\.?|Fr\.|KSh|TSh|USh|S/|""" +
    """[$€£¥￥₩₱₹฿₫₺₪₦₴₸₡₲₵₭৳₮₽₼₾円元원đ]"""
private val amountWithSign = Regex("""(?:$SIGNS)\s?$NUMBER|$NUMBER\s?(?:$SIGNS)""")
private val amountWithCode = Regex("""\b([A-Z]{3})\s?$NUMBER|$NUMBER\s?([A-Z]{3})\b""")
private val currencyCodes: Set<String> by lazy { Currency.getAvailableCurrencies().mapTo(HashSet()) { it.currencyCode } }

/**
 * Where the first amount with a currency is in [s] (as for [mayBePayment]),
 * or null: what Teach RudWallet this offers as the amount at first.
 */
fun amountIn(s: String): IntRange? {
    val m = amountWithSign.find(s) ?: amountWithCode.findAll(s).firstOrNull { m -> (m.groupValues[1].ifEmpty { m.groupValues[2] }) in currencyCodes }
    return m?.range?.let { r ->
        // The match may end in the grouping it allows ("250.00 " or "1,280,"): not part of the amount.
        var last = r.last
        while (last > r.first && !s[last].isLetterOrDigit() && s[last] !in "$€£¥￥₩₱₹฿₫₺₪₦₴₸₡₲₵₭৳₮₽₼₾円元원") last--
        r.first..last
    }
}
