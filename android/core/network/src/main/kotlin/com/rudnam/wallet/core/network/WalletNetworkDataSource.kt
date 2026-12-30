package com.rudnam.wallet.core.network

import com.rudnam.wallet.core.network.model.NetworkAccountInput
import com.rudnam.wallet.core.network.model.NetworkAgainList
import com.rudnam.wallet.core.network.model.NetworkAuthOptions
import com.rudnam.wallet.core.network.model.NetworkBudget
import com.rudnam.wallet.core.network.model.NetworkBudgetInput
import com.rudnam.wallet.core.network.model.NetworkBulkChange
import com.rudnam.wallet.core.network.model.NetworkBulkResult
import com.rudnam.wallet.core.network.model.NetworkCategory
import com.rudnam.wallet.core.network.model.NetworkCategoryInput
import com.rudnam.wallet.core.network.model.NetworkChanged
import com.rudnam.wallet.core.network.model.NetworkDeleteMe
import com.rudnam.wallet.core.network.model.NetworkDownloads
import com.rudnam.wallet.core.network.model.NetworkExtraCategory
import com.rudnam.wallet.core.network.model.NetworkFileImport
import com.rudnam.wallet.core.network.model.NetworkFund
import com.rudnam.wallet.core.network.model.NetworkFundInput
import com.rudnam.wallet.core.network.model.NetworkGoalInput
import com.rudnam.wallet.core.network.model.NetworkICCardImport
import com.rudnam.wallet.core.network.model.NetworkImportBatches
import com.rudnam.wallet.core.network.model.NetworkImportPreview
import com.rudnam.wallet.core.network.model.NetworkImportResult
import com.rudnam.wallet.core.network.model.NetworkIncomingNotification
import com.rudnam.wallet.core.network.model.NetworkInvestments
import com.rudnam.wallet.core.network.model.NetworkMarketFund
import com.rudnam.wallet.core.network.model.NetworkMcpToken
import com.rudnam.wallet.core.network.model.NetworkMe
import com.rudnam.wallet.core.network.model.NetworkMonthClose
import com.rudnam.wallet.core.network.model.NetworkMonthEndAnswer
import com.rudnam.wallet.core.network.model.NetworkNotifications
import com.rudnam.wallet.core.network.model.NetworkPaydayAnswer
import com.rudnam.wallet.core.network.model.NetworkPaydayShare
import com.rudnam.wallet.core.network.model.NetworkPlan
import com.rudnam.wallet.core.network.model.NetworkPlanInput
import com.rudnam.wallet.core.network.model.NetworkReconcileResult
import com.rudnam.wallet.core.network.model.NetworkRecordInput
import com.rudnam.wallet.core.network.model.NetworkRegroupInput
import com.rudnam.wallet.core.network.model.NetworkRules
import com.rudnam.wallet.core.network.model.NetworkSetAsideList
import com.rudnam.wallet.core.network.model.NetworkSettingsInput
import com.rudnam.wallet.core.network.model.NetworkShop
import com.rudnam.wallet.core.network.model.NetworkShopCategory
import com.rudnam.wallet.core.network.model.NetworkStart
import com.rudnam.wallet.core.network.model.NetworkStats
import com.rudnam.wallet.core.network.model.NetworkTag
import com.rudnam.wallet.core.network.model.NetworkTransaction
import com.rudnam.wallet.core.network.model.NetworkUndoneImport
import com.rudnam.wallet.core.network.model.NetworkWallet
import com.rudnam.wallet.core.network.model.NetworkWidgetSummary
import com.rudnam.wallet.core.network.model.NetworkWorth
import java.time.Instant

/**
 * The API, as the data layer sees it. An interface, so tests can answer
 * without a server. Every call throws [java.io.IOException] when the
 * server can't be reached, [SignedOutException] when the session has
 * ended, and [ApiException] for any other refusal.
 */
interface WalletNetworkDataSource {
    suspend fun wallet(): NetworkWallet

    /** Records in [from, to), newest first. */
    suspend fun transactions(from: Instant, to: Instant): List<NetworkTransaction>

    suspend fun budgets(): List<NetworkBudget>

    suspend fun createBudget(input: NetworkBudgetInput): NetworkBudget

    suspend fun updateBudget(id: Long, input: NetworkBudgetInput): NetworkBudget

    suspend fun deleteBudget(id: Long)

    /**
     * Confirmed income and expenses in [from, to), days counted in the IANA
     * time zone [zone]; with [accountId], that account's only.
     */
    suspend fun stats(from: Instant, to: Instant, zone: String, accountId: Long? = null): NetworkStats

    /** Recurring payments, suggestions and the month going on's, dated in the IANA time zone [zone]. */
    suspend fun recurring(zone: String): com.rudnam.wallet.core.network.model.NetworkRecurringOverview

    suspend fun createRecurring(input: com.rudnam.wallet.core.network.model.NetworkRecurringInput)

    suspend fun updateRecurring(id: Long, input: com.rudnam.wallet.core.network.model.NetworkRecurringInput)

    suspend fun deleteRecurring(id: Long)

    /** Stops a suggestion being made again. */
    suspend fun dismissRecurring(key: String)

    /** One-offs and recurring payments by date, with each account's balance after them, dated in [zone]. */
    suspend fun upcoming(zone: String): com.rudnam.wallet.core.network.model.NetworkUpcoming

    suspend fun createOneOff(input: com.rudnam.wallet.core.network.model.NetworkOneOffInput)

    suspend fun updateOneOff(id: Long, input: com.rudnam.wallet.core.network.model.NetworkOneOffInput)

    suspend fun deleteOneOff(id: Long)

    /** Net worth over time, its days in [zone]. */
    suspend fun worth(zone: String): NetworkWorth

    /** The goals and the years ahead, dated in [zone]. */
    suspend fun plan(zone: String): NetworkPlan

    suspend fun setPlan(input: NetworkPlanInput)

    suspend fun createGoal(input: NetworkGoalInput)

    suspend fun updateGoal(id: Long, input: NetworkGoalInput)

    suspend fun deleteGoal(id: Long)

    /** Puts [amount] aside for a goal, now. */
    suspend fun addToGoal(id: Long, amount: Long)

    suspend fun deleteDeposit(goalId: Long, id: Long)

    /** The last pay and how it's shared out, dated in [zone]. */
    suspend fun payday(zone: String): NetworkPaydayAnswer

    /** Shares a pay out between goals; the answer is how it stands after. */
    suspend fun sharePay(zone: String, share: NetworkPaydayShare): NetworkPaydayAnswer

    /** The month that just ended, unless it's been looked at. */
    suspend fun monthEnd(zone: String): NetworkMonthEndAnswer

    /** It's been looked at, with an amount put towards a goal or not. */
    suspend fun closeMonth(zone: String, close: NetworkMonthClose)

    /** Sets a new wallet up from the first screens; one that's in use already stays as it is. */
    suspend fun start(input: NetworkStart)

    /** Payment notifications the phone has sent (for the first-run checklist). */
    suspend fun notifications(): NetworkNotifications

    /** The notification layouts the user taught RudWallet, newest first. */
    suspend fun templates(): com.rudnam.wallet.core.network.model.NetworkTemplates

    /** Teaches RudWallet an app's layout from one of its notifications, and reads that one again by it. */
    suspend fun teach(input: com.rudnam.wallet.core.network.model.NetworkTeach)

    suspend fun deleteTemplate(id: Long)

    /** What the home screen widgets show for [from, to). */
    suspend fun widgetSummary(from: Instant, to: Instant): NetworkWidgetSummary

    /** Sends payment apps' notifications; the server records each payment once, however often it's sent. */
    suspend fun sendNotifications(notifications: List<NetworkIncomingNotification>): NetworkNotifications

    /** The APK the server offers, if any (its changelog left out past [since]). Needs no session. */
    suspend fun downloads(since: Int? = null): NetworkDownloads

    /** Confirmed records since [from], newest first: what the user usually does at each shop. */
    suspend fun confirmedSince(from: Instant): List<NetworkTransaction>

    /** Adds a record. With [NetworkRecordInput.clientId], sending it again answers with the record saved the first time. */
    suspend fun createRecord(input: NetworkRecordInput): NetworkTransaction

    suspend fun updateRecord(id: Long, input: NetworkRecordInput): NetworkTransaction

    /** Confirms a record to review under a category. */
    suspend fun fileRecord(id: Long, categoryId: Long): NetworkTransaction

    /** What the user keeps adding by hand. */
    suspend fun again(): NetworkAgainList

    /** The user's records of a [kind] at a shop, its months in [zone]. */
    suspend fun shop(payee: String, kind: String, zone: String): NetworkShop

    /** Puts every record at a shop, and the ones to come, under a category. */
    suspend fun fileShop(input: NetworkShopCategory): NetworkChanged

    /** Deletes a record; it can be restored for a day. */
    suspend fun deleteRecord(id: Long)

    suspend fun restoreRecords(ids: List<Long>)

    /** Possible duplicates the server set aside, kept 60 days; [restoreRecords] brings one back. */
    suspend fun setAside(): NetworkSetAsideList

    /** The tags on the user's records, the most used first. */
    suspend fun tags(): List<NetworkTag>

    /**
     * Records matching a search: in [from, to) if given, else every month;
     * with [status] "review", the ones waiting for a check. At most 2000,
     * the newest first.
     */
    suspend fun search(
        from: Instant? = null, to: Instant? = null, accountId: Long? = null, categoryId: String? = null,
        query: String? = null, tag: String? = null, status: String? = null,
        /** [categoryId]'s subcategories' records too. */
        withSubcategories: Boolean = false,
    ): List<NetworkTransaction>

    suspend fun bulk(change: NetworkBulkChange): NetworkBulkResult

    /** What an investment account is worth, and was, by day in [zone]. */
    suspend fun investments(accountId: Long, zone: String): NetworkInvestments

    /** Funds whose price can be looked up, by words of their name. */
    suspend fun searchFunds(query: String): List<NetworkMarketFund>

    suspend fun createFund(accountId: Long, input: NetworkFundInput): NetworkFund

    suspend fun updateFund(id: Long, input: NetworkFundInput)

    /** What a fund without a price to look up is worth now. */
    suspend fun setFundValue(id: Long, value: Long)

    /** Only one no record names. */
    suspend fun deleteFund(id: Long)

    /** What an account really holds (cash counted): the difference becomes one record, or none if it matches. */
    suspend fun reconcile(accountId: Long, balance: Long): NetworkReconcileResult

    /** The accounts in a new order, the first first. */
    suspend fun setAccountOrder(ids: List<Long>)

    /** Who is signed in. */
    suspend fun me(): NetworkMe

    /** The ways this server offers to sign in. Needs no session. */
    suspend fun authOptions(): NetworkAuthOptions

    /** Signs in; the answer has the session's token. A wrong password is an [ApiException] (401). */
    suspend fun login(email: String, password: String): NetworkMe

    suspend fun signup(email: String, password: String): NetworkMe

    /** Emails a link to choose a new password, if an account uses [email]; answers the same either way. */
    suspend fun forgotPassword(email: String)

    /** Trades Google sign-in's one-time code, and the secret its challenge was made from, for a session. */
    suspend fun appToken(code: String, verifier: String): NetworkMe

    /** Emails the link to confirm the address again. */
    suspend fun resendConfirmation()

    /** Ends the session on the server. */
    suspend fun logout()

    /** Deletes the account and everything in it, confirmed with the password or (Google-only) the email. */
    suspend fun deleteMe(confirm: NetworkDeleteMe)

    suspend fun updateSettings(input: NetworkSettingsInput)

    suspend fun createAccount(input: NetworkAccountInput)

    suspend fun updateAccount(id: Long, input: NetworkAccountInput)

    /** Deletes an account and every record in it. */
    suspend fun deleteAccount(id: Long)

    /** The default categories the user doesn't have (yet, or any more). */
    suspend fun missingCategories(): List<NetworkCategory>

    /** The user's categories that new wallets have under a main category, each with the parentId it would get. */
    suspend fun regroupOffer(): List<NetworkCategory>

    /** Puts the offered categories among [input]'s ids under their main category. */
    suspend fun regroup(input: NetworkRegroupInput)

    /** The user's default categories whose name or icon isn't what new wallets have, each with the name and icon it would get. */
    suspend fun refreshOffer(): List<NetworkCategory>

    /** Gives the offered categories among [input]'s ids the name and icon new wallets have. */
    suspend fun refresh(input: NetworkRegroupInput)

    /** The user's categories that aren't current defaults, with each one's record count. */
    suspend fun extraCategories(): List<NetworkExtraCategory>

    suspend fun createCategory(input: NetworkCategoryInput)

    suspend fun updateCategory(id: Long, input: NetworkCategoryInput)

    /** Deletes a category: its records become uncategorised, and its budgets go. */
    suspend fun deleteCategory(id: Long)

    suspend fun rules(): NetworkRules

    /** Files a shop (by its name or matching key) under a category. */
    suspend fun setPayeeRule(payee: String, categoryId: Long)

    suspend fun deletePayeeRule(payee: String)

    /** Sends a card's payments to an account. */
    suspend fun setCardRule(source: String, accountId: Long)

    suspend fun deleteCardRule(source: String)

    suspend fun mcpTokens(): List<NetworkMcpToken>

    /** A new connection; the answer has the token, which is never shown again. */
    suspend fun createMcpToken(name: String): NetworkMcpToken

    suspend fun deleteMcpToken(id: Long)

    /**
     * What an import file holds, and where each part is suggested to go
     * ([source]: paypay, mufg, paypaybank or budgetbakers). [tzOffset]: the phone's
     * offset from UTC in minutes, west positive (BudgetBakers' times have none).
     */
    suspend fun previewImport(source: String, csv: String, tzOffset: Int): NetworkImportPreview

    /** The preview for these choices: what importing [body] would do, row by row (PayPay, BudgetBakers). */
    suspend fun previewImport(source: String, body: NetworkFileImport, tzOffset: Int): NetworkImportPreview

    suspend fun import(source: String, body: NetworkFileImport, tzOffset: Int): NetworkImportResult

    /** The latest imports that added records. */
    suspend fun imports(): NetworkImportBatches

    /** Moves an import's records to the trash ([restoreRecords] brings them back). */
    suspend fun undoImport(id: Long): NetworkUndoneImport

    /** How a transit IC card's entries would be recorded ([body] without choices), or recording them. */
    suspend fun previewICCard(body: NetworkICCardImport): NetworkImportPreview

    suspend fun importICCard(body: NetworkICCardImport): NetworkImportResult
}

/** The server ended the session (401), or nobody is signed in. */
class SignedOutException : java.io.IOException("Not signed in")

/** The server refused a request: [status], and [message], which is meant for the user. */
class ApiException(val status: Int, override val message: String) : Exception(message)
