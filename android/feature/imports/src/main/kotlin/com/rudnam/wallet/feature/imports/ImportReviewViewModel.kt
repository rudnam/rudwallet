package com.rudnam.wallet.feature.imports

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.rudnam.wallet.core.data.ic.IcCards
import com.rudnam.wallet.core.data.repository.Fetched
import com.rudnam.wallet.core.data.repository.ImportRepository
import com.rudnam.wallet.core.data.repository.WalletRepository
import com.rudnam.wallet.core.model.AccountPick
import com.rudnam.wallet.core.model.BankFormat
import com.rudnam.wallet.core.model.CategoryPick
import com.rudnam.wallet.core.model.IcCardRead
import com.rudnam.wallet.core.model.ImportCategoryGroup
import com.rudnam.wallet.core.model.ImportChoices
import com.rudnam.wallet.core.model.ImportPreview
import com.rudnam.wallet.core.model.ImportResult
import com.rudnam.wallet.core.model.ImportSource
import com.rudnam.wallet.core.model.Wallet
import com.rudnam.wallet.feature.imports.navigation.ImportReviewRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Where a category group's records go. */
sealed interface CategoryValue {
    data class Existing(val id: Long) : CategoryValue

    /** A category made on import, by this name. */
    data class New(val name: String) : CategoryValue

    data object None : CategoryValue
}

/** A category group's key: its kind and name. */
val ImportCategoryGroup.key: String get() = "${kind.apiName}:$name"

/** The user's choices for a preview: each group's account (or a new one's name), each category group's category. */
data class Choices(
    val accounts: Map<String, Long>,
    val newNames: Map<String, String>,
    val categories: Map<String, CategoryValue>,
    val matchBalance: Boolean,
) {
    /** As the import takes them. */
    fun asImport(preview: ImportPreview) = ImportChoices(
        accounts = preview.accounts.map { g ->
            val id = accounts[g.key] ?: AccountPick.NEW
            AccountPick(g.key, id, if (id == AccountPick.NEW) newNames[g.key]?.trim()?.ifEmpty { null } ?: g.newName else null)
        },
        categories = preview.categories.map { g ->
            when (val v = categories[g.key] ?: CategoryValue.None) {
                is CategoryValue.Existing -> CategoryPick(g.name, g.kind, v.id, null)
                is CategoryValue.New -> CategoryPick(g.name, g.kind, null, v.name)
                CategoryValue.None -> CategoryPick(g.name, g.kind, null, null)
            }
        },
        matchBalance = matchBalance,
        // A bank's file is imported as it was read for the preview.
        format = preview.format,
    )

    companion object {
        /** What the server suggests: each group's account, or a new one; each category group's category, a new one, or none. */
        fun suggested(preview: ImportPreview) = Choices(
            accounts = preview.accounts.associate { it.key to if (it.skip) AccountPick.SKIP else (it.accountId ?: AccountPick.NEW) },
            newNames = preview.accounts.associate { it.key to it.newName },
            categories = preview.categories.associate { g ->
                g.key to when {
                    g.categoryId != null -> CategoryValue.Existing(g.categoryId!!)
                    g.newName.isNotEmpty() -> CategoryValue.New(g.newName)
                    else -> CategoryValue.None
                }
            },
            // Matching the balance is what's wanted, unless entries are lost in between.
            matchBalance = !preview.gap,
        )
    }
}

sealed interface ReviewStage {
    data object Loading : ReviewStage

    /** The file couldn't be read (gone, or not text). */
    data object Unreadable : ReviewStage

    /** The server couldn't read it, or can't be reached ([message] empty). */
    data class Failed(val message: String, val offline: Boolean) : ReviewStage

    data class Ready(
        val preview: ImportPreview,
        val choices: Choices,
        /** Category groups ticked, to set several at once. */
        val picked: Set<String> = emptySet(),
        val busy: Boolean = false,
        /** Why the import didn't happen: the server's reason, or empty for offline. */
        val error: String? = null,
        /** The counts and rows are being worked out again for changed choices. */
        val checking: Boolean = false,
    ) : ReviewStage

    /**
     * Does RudWallet read a bank's file right: its first records as read,
     * and what the file can't say by itself (which comes first in its dates,
     * whether its amounts are payments).
     */
    data class Check(val preview: ImportPreview, val busy: Boolean = false, val error: String? = null) : ReviewStage {
        val format get() = preview.format!!
    }

    /** Showing RudWallet where things are in a bank's file, one column at a time. */
    data class Setup(val preview: ImportPreview, val format: BankFormat, val step: SetupStep, val busy: Boolean = false, val error: String? = null) : ReviewStage

    data class Done(
        val preview: ImportPreview,
        val result: ImportResult,
        val matchBalance: Boolean,
        val undo: UndoState = UndoState.Idle,
    ) : ReviewStage
}

/** A question of a bank file's set-up: which column holds what. */
enum class SetupStep { Date, Amount, Out, In, Description }

/** Undoing an import just made, from its summary. */
sealed interface UndoState {
    data object Idle : UndoState

    data object Busy : UndoState

    /** Its records are in the trash; [ids] bring them back. */
    data class Undone(val ids: List<Long>) : UndoState

    /** The server's reason, or empty for offline. */
    data class Failed(val message: String) : UndoState
}

/** What the review's controls do. */
interface ReviewActions {
    fun setAccount(key: String, accountId: Long)
    fun setNewName(key: String, name: String)
    fun setCategory(groupKey: String, value: CategoryValue)
    fun toggle(groupKey: String)
    fun toggleAll()
    /** Sets every ticked group of [kind] (all ticked groups, for none) to [value]. */
    fun setPicked(kind: String?, value: CategoryValue)
    fun setMatchBalance(on: Boolean)
    fun submit()
    fun retry()
    /** After the import: moves what it added to the trash, or ([UndoState.Undone]) brings it back. */
    fun undo()

    // A bank's file: checking how it was read, and showing where things are.

    /** The file is read right: on to where its records go. */
    fun readRight() {}

    /** It isn't: show RudWallet where things are, from the date's column. */
    fun showWhere() {}

    /** The set-up's answer: column [index], or -1 for none. */
    fun pickColumn(index: Int) {}

    /** Money out and money in are in two columns. */
    fun separateColumns() {}

    fun setDateOrder(order: String) {}

    fun setOutPositive(outPositive: Boolean) {}
}

@HiltViewModel
class ImportReviewViewModel @Inject constructor(
    savedState: SavedStateHandle,
    wallet: WalletRepository,
    private val imports: ImportRepository,
    private val cards: IcCards,
) : ViewModel(), ReviewActions {
    private val route = savedState.toRoute<ImportReviewRoute>()
    private val current = MutableStateFlow(ImportSource.fromKey(route.source) ?: ImportSource.PayPay)

    /**
     * Whose file this is. A file opened as any bank's (a file shared to the
     * app, or pasted) that one of RudWallet's own imports reads, which read
     * more from it, becomes that import's.
     */
    val source: StateFlow<ImportSource> = current.asStateFlow()

    val wallet: StateFlow<Wallet?> = wallet.wallet.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _stage = MutableStateFlow<ReviewStage>(ReviewStage.Loading)
    val stage: StateFlow<ReviewStage> = _stage.asStateFlow()

    /** The file's text, or the card read, once there is one. */
    private var csv: String? = null
    private val card: IcCardRead? = if (current.value == ImportSource.IcCard) cards.review else null

    init {
        retry()
    }

    override fun retry() {
        _stage.value = ReviewStage.Loading
        viewModelScope.launch {
            val fetched = if (current.value == ImportSource.IcCard) {
                card?.let { imports.previewCard(it) }
            } else {
                val text = csv ?: route.uri?.let { imports.readFile(it) }
                csv = text
                text?.let { previewFile(it) }
            }
            _stage.value = when (fetched) {
                null -> ReviewStage.Unreadable
                is Fetched.Done -> first(fetched.value)
                Fetched.Offline, Fetched.SignedOut -> ReviewStage.Failed("", offline = true)
                is Fetched.Failed -> ReviewStage.Failed(fetched.message, offline = false)
            }
        }
    }

    /** The file's preview, by the import of its own if it has one. */
    private suspend fun previewFile(text: String): Fetched<ImportPreview> {
        val fetched = imports.preview(current.value, text)
        val own = (fetched as? Fetched.Done)?.value?.builtIn
        if (current.value != ImportSource.Bank || own == null) return fetched
        current.value = own
        return imports.preview(own, text)
    }

    /** Where a preview leads: for a bank's file, its check or set-up unless it was set up before. */
    private fun first(p: ImportPreview): ReviewStage = when {
        current.value != ImportSource.Bank || p.format == null -> ReviewStage.Ready(p, Choices.suggested(p))
        p.records == 0 -> ReviewStage.Setup(p, p.format!!, SetupStep.Date)
        p.file?.saved == true -> ReviewStage.Ready(p, Choices.suggested(p))
        else -> ReviewStage.Check(p)
    }

    override fun readRight() {
        val c = _stage.value as? ReviewStage.Check ?: return
        if (c.busy || c.preview.records == 0) return
        _stage.value = ReviewStage.Ready(c.preview, Choices.suggested(c.preview))
    }

    override fun showWhere() {
        val c = _stage.value as? ReviewStage.Check ?: return
        _stage.value = ReviewStage.Setup(c.preview, c.format, SetupStep.Date)
    }

    override fun separateColumns() = _stage.update { s -> if (s is ReviewStage.Setup && s.step == SetupStep.Amount) s.copy(step = SetupStep.Out) else s }

    override fun pickColumn(index: Int) {
        val s = _stage.value as? ReviewStage.Setup ?: return
        if (s.busy) return
        val f = s.format
        _stage.value = when (s.step) {
            SetupStep.Date -> s.copy(format = f.copy(date = index), step = SetupStep.Amount)
            SetupStep.Amount -> s.copy(format = f.copy(amount = index, out = -1, moneyIn = -1), step = SetupStep.Description)
            SetupStep.Out -> s.copy(format = f.copy(out = index, amount = -1), step = SetupStep.In)
            SetupStep.In -> s.copy(format = f.copy(moneyIn = index), step = SetupStep.Description)
            SetupStep.Description -> return readAs(f.copy(description = index))
        }
    }

    override fun setDateOrder(order: String) = (_stage.value as? ReviewStage.Check)?.let { readAs(it.format.copy(dateOrder = order)) } ?: Unit

    override fun setOutPositive(outPositive: Boolean) = (_stage.value as? ReviewStage.Check)?.let { readAs(it.format.copy(outPositive = outPositive)) } ?: Unit

    /** Reads the file again by [format], then shows what it read to check. */
    private fun readAs(format: BankFormat) {
        val text = csv ?: return
        val before = _stage.value
        _stage.value = when (before) {
            // The answer shows at once; the rows follow.
            is ReviewStage.Check -> before.copy(preview = before.preview.copy(format = format), busy = true, error = null)
            is ReviewStage.Setup -> before.copy(format = format, busy = true, error = null)
            else -> return
        }
        viewModelScope.launch {
            val fetched = imports.previewWith(current.value, text, ImportChoices(emptyList(), emptyList(), matchBalance = false, format = format))
            _stage.update { s ->
                when {
                    fetched is Fetched.Done -> ReviewStage.Check(fetched.value)
                    s is ReviewStage.Check -> s.copy(busy = false, error = (fetched as? Fetched.Failed)?.message.orEmpty())
                    s is ReviewStage.Setup -> s.copy(busy = false, error = (fetched as? Fetched.Failed)?.message.orEmpty())
                    else -> s
                }
            }
        }
    }

    private fun ready(change: (ReviewStage.Ready) -> ReviewStage.Ready) = _stage.update { (it as? ReviewStage.Ready)?.let(change) ?: it }

    private fun choices(change: (Choices) -> Choices) = ready { it.copy(choices = change(it.choices), error = null) }

    override fun setAccount(key: String, accountId: Long) {
        choices { it.copy(accounts = it.accounts + (key to accountId)) }
        recheck()
    }

    override fun setNewName(key: String, name: String) {
        choices { it.copy(newNames = it.newNames + (key to name.take(60))) }
        recheck()
    }

    private var checking: Job? = null

    /**
     * Where a way of paying or an account goes changes what's already
     * recorded there, so a file's counts and rows are asked for again
     * (PayPay and BudgetBakers previews take the choices), shortly after
     * the last change. The choices the user made stay.
     */
    private fun recheck() {
        if (!current.value.previewsChoices) return
        val text = csv ?: return
        checking?.cancel()
        ready { it.copy(checking = true) }
        checking = viewModelScope.launch {
            delay(RECHECK_DELAY_MS)
            val asked = _stage.value as? ReviewStage.Ready ?: return@launch
            val fetched = imports.previewWith(current.value, text, asked.choices.asImport(asked.preview))
            ready { r ->
                if (fetched !is Fetched.Done) return@ready r.copy(checking = false)
                val p = fetched.value
                r.copy(
                    checking = false,
                    preview = r.preview.copy(new = p.new, duplicates = p.duplicates, matched = p.matched, skipped = p.skipped, rows = p.rows),
                )
            }
        }
    }

    override fun undo() {
        val d = _stage.value as? ReviewStage.Done ?: return
        val batch = d.result.batchId ?: return
        val undone = d.undo as? UndoState.Undone
        if (d.undo == UndoState.Busy) return
        _stage.value = d.copy(undo = UndoState.Busy)
        viewModelScope.launch {
            val next = if (undone != null) {
                when (val f = imports.restore(undone.ids)) {
                    is Fetched.Done -> UndoState.Idle
                    is Fetched.Failed -> UndoState.Failed(f.message)
                    else -> UndoState.Failed("")
                }
            } else {
                when (val f = imports.undo(batch)) {
                    is Fetched.Done -> UndoState.Undone(f.value)
                    is Fetched.Failed -> UndoState.Failed(f.message)
                    else -> UndoState.Failed("")
                }
            }
            _stage.update { (it as? ReviewStage.Done)?.copy(undo = next) ?: it }
        }
    }

    override fun setCategory(groupKey: String, value: CategoryValue) = choices { it.copy(categories = it.categories + (groupKey to value)) }

    override fun toggle(groupKey: String) = ready { it.copy(picked = if (groupKey in it.picked) it.picked - groupKey else it.picked + groupKey) }

    override fun toggleAll() = ready { r ->
        val all = r.preview.categories.map { it.key }.toSet()
        r.copy(picked = if (r.picked == all) emptySet() else all)
    }

    override fun setPicked(kind: String?, value: CategoryValue) = ready { r ->
        val keys = r.preview.categories.filter { it.key in r.picked && (kind == null || it.kind.apiName == kind) }.map { it.key }
        r.copy(choices = r.choices.copy(categories = r.choices.categories + keys.associateWith { value }), picked = emptySet())
    }

    override fun setMatchBalance(on: Boolean) = choices { it.copy(matchBalance = on) }

    override fun submit() {
        val r = _stage.value as? ReviewStage.Ready ?: return
        if (r.busy) return
        // The import works out the same counts itself; no need to wait for them.
        checking?.cancel()
        _stage.value = r.copy(busy = true, error = null, checking = false)
        viewModelScope.launch {
            val choices = r.choices.asImport(r.preview)
            val result = if (current.value == ImportSource.IcCard) {
                card?.let { imports.importCard(it, choices) }
            } else {
                csv?.let { imports.import(current.value, it, choices) }
            } ?: return@launch
            _stage.value = when (result) {
                is Fetched.Done -> ReviewStage.Done(r.preview, result.value, r.choices.matchBalance)
                Fetched.Offline, Fetched.SignedOut -> r.copy(busy = false, error = "")
                is Fetched.Failed -> r.copy(busy = false, error = result.message)
            }
        }
    }
}

private const val RECHECK_DELAY_MS = 400L
