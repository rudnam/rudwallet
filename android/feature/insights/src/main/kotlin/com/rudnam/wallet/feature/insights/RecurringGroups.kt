package com.rudnam.wallet.feature.insights

import androidx.annotation.StringRes
import com.rudnam.wallet.core.model.Recurring
import com.rudnam.wallet.core.model.RecurringKind
import com.rudnam.wallet.core.model.RecurringOverview
import com.rudnam.wallet.core.model.RecurringSuggestion
import kotlin.math.roundToLong

/** The kinds of recurring payment, each with a page of its own; [kind] null is a transfer between the user's own accounts. */
enum class Repeating(val key: String, val kind: RecurringKind?, @param:StringRes val heading: Int) {
    Subscriptions("subscription", RecurringKind.Subscription, R.string.feature_insights_subscriptions),
    Bills("bill", RecurringKind.Bill, R.string.feature_insights_bills),
    Income("income", RecurringKind.Income, R.string.feature_insights_income),
    Transfers("transfer", null, R.string.feature_insights_transfers),
    ;

    companion object {
        fun fromKey(key: String): Repeating = entries.firstOrNull { it.key == key } ?: Subscriptions
    }
}

/** The recurring payments of one kind, as Insights and their own page show them. */
data class RecurringGroup(
    val of: Repeating,
    val active: List<Recurring>,
    val stopped: List<Recurring>,
    /** Found in the records, not added yet. */
    val found: List<RecurringSuggestion>,
) {
    /** What the active ones come to in a month; a yearly one counts a twelfth. */
    val monthly: Long get() = active.sumOf { (it.estimate.toDouble() / it.input.months).roundToLong() }
    val yearly: Long get() = active.sumOf { (it.estimate * 12.0 / it.input.months).roundToLong() }
    val empty: Boolean get() = active.isEmpty() && stopped.isEmpty() && found.isEmpty()
}

fun RecurringOverview.group(of: Repeating) = RecurringGroup(
    of,
    active = recurring.filter { it.active && it.repeating == of },
    stopped = recurring.filter { !it.active && it.repeating == of },
    found = suggestions.filter { (if (it.input.toAccountId != null) null else it.input.kind) == of.kind },
)

/** Subscriptions and bills always; income and transfers once there are any. */
val RecurringOverview.groups: List<RecurringGroup>
    get() = Repeating.entries.map(::group).filter { it.of == Repeating.Subscriptions || it.of == Repeating.Bills || !it.empty }

private val Recurring.repeating: Repeating get() = Repeating.entries.first { it.kind == if (transfer) null else kind }
