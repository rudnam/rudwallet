package com.rudnam.wallet

import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.core.content.IntentCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.rudnam.wallet.core.data.ic.IcCardException
import com.rudnam.wallet.core.data.ic.IcCardReader
import com.rudnam.wallet.core.data.ic.IcCardTap
import com.rudnam.wallet.core.data.ic.IcCards
import com.rudnam.wallet.core.data.repository.GoogleReturn
import com.rudnam.wallet.core.data.repository.GoogleReturns
import com.rudnam.wallet.core.data.repository.ImportRepository
import com.rudnam.wallet.core.data.repository.PlayStoreUpdates
import com.rudnam.wallet.core.datastore.Appearance
import com.rudnam.wallet.core.designsystem.theme.WalletTheme
import com.rudnam.wallet.core.ui.LocalHideAmounts
import com.rudnam.wallet.core.ui.LocalToggleHideAmounts
import com.rudnam.wallet.ui.RudWalletApp
import com.rudnam.wallet.widget.WidgetUpdater
import dagger.hilt.android.AndroidEntryPoint
import java.net.URLEncoder
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The app's one activity. It draws edge to edge, keeps the splash screen
 * until the session is known, and routes what opens the app: pages from
 * the widgets, transit IC cards tapped to the phone and files shared to
 * the app to the app's navigation, and Google sign-in coming back to the
 * sign-in page.
 */
@AndroidEntryPoint
class MainActivity : AppCompatActivity() {
    private val viewModel: MainActivityViewModel by viewModels()

    @Inject lateinit var icCards: IcCards

    @Inject lateinit var googleReturns: GoogleReturns

    @Inject lateinit var widgets: WidgetUpdater

    @Inject lateinit var playUpdates: PlayStoreUpdates

    @Inject lateinit var imports: ImportRepository

    // Leaving the app: the home screen widgets show what changed in it.
    override fun onStop() {
        super.onStop()
        widgets.refresh()
    }

    /** Pages asked for by links (the widgets), for the app's navigation. */
    private val links = Channel<String>(Channel.BUFFERED)

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        val start = SystemClock.uptimeMillis()
        // Until the session is known; signed out, until the sign-in page has drawn. Never more than 3 s.
        splash.setKeepOnScreenCondition {
            viewModel.uiState.value == MainUiState.Loading && SystemClock.uptimeMillis() - start < 3_000
        }
        enableEdgeToEdge()
        if (savedInstanceState == null) route(intent)

        setContent {
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            val ready = state as? MainUiState.Ready ?: return@setContent
            val dark = when (ready.appearance) {
                Appearance.System -> isSystemInDarkTheme()
                Appearance.Light -> false
                Appearance.Dark -> true
            }
            // The status and navigation bars' icons follow the app's appearance, not only the phone's.
            DisposableEffect(dark) {
                val style = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark }
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                onDispose {}
            }
            val reviewCount by viewModel.reviewCount.collectAsStateWithLifecycle()
            WalletTheme(darkTheme = dark) {
                val wallet by viewModel.current.collectAsStateWithLifecycle()
                CompositionLocalProvider(
                    LocalHideAmounts provides ready.hideAmounts,
                    LocalToggleHideAmounts provides viewModel::toggleHideAmounts,
                ) {
                    RudWalletApp(
                        signedIn = ready.signedIn,
                        gate = ready.gate,
                        reviewCount = reviewCount,
                        links = links.receiveAsFlow(),
                        recordEvents = viewModel.recordEvents,
                        wallet = wallet,
                        onUndo = viewModel::undo,
                        signOuts = viewModel.signOuts,
                        onPlayUpdate = ::updateFromPlay,
                    )
                }
            }
        }
    }

    /** Play's update screen; if Play has nothing to install after all, the app's Play Store page. */
    private fun updateFromPlay() {
        lifecycleScope.launch {
            if (playUpdates.start(this@MainActivity)) return@launch
            try {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$packageName")))
            } catch (e: ActivityNotFoundException) {
                // Neither the Play Store nor a browser: nothing more to offer.
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        route(intent)
    }

    /**
     * <package>://open/<page> (the widgets) opens that page; a transit IC
     * card tapped to the phone is read at once, while it's still there, and
     * opens the card page; a file shared to the app opens its import; the web view handles <package>://auth (Google
     * sign-in) itself. At launch it reads them from the activity's own intent.
     */
    private fun route(intent: Intent) {
        val data = intent.data
        if (data?.scheme == packageName && data.host == "open") {
            links.trySend(data.path.orEmpty().trimStart('/') + (data.query?.let { "?$it" } ?: ""))
            return
        }
        if (intent.action == NfcAdapter.ACTION_TECH_DISCOVERED) {
            val tag = IntentCompat.getParcelableExtra(intent, NfcAdapter.EXTRA_TAG, Tag::class.java)
            intent.action = Intent.ACTION_MAIN // handled: not again if the activity is remade
            if (tag != null) {
                lifecycleScope.launch {
                    val tap = withContext(Dispatchers.IO) {
                        try {
                            IcCardTap.Read(IcCardReader.read(tag))
                        } catch (e: IcCardException) {
                            IcCardTap.Failed(e.problem)
                        }
                    }
                    icCards.tap(tap)
                    links.trySend("card")
                }
            }
            return
        }
        // A statement shared to the app or opened with it (a file, or its rows as text):
        // kept while the app may still read it, then read by whichever import's it is.
        if (intent.action == Intent.ACTION_SEND || intent.action == Intent.ACTION_VIEW && data?.scheme in setOf("content", "file")) {
            val stream = if (intent.action == Intent.ACTION_SEND) IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java) else data
            val text = intent.getStringExtra(Intent.EXTRA_TEXT)
            intent.action = Intent.ACTION_MAIN // handled: not again if the activity is remade
            lifecycleScope.launch {
                val kept = stream?.let { imports.keepFile(it.toString()) } ?: text?.takeIf { it.isNotBlank() }?.let { imports.keepText(it) }
                if (kept != null) links.trySend("import-file?uri=" + URLEncoder.encode(kept, "UTF-8"))
            }
            return
        }
        // Google sign-in coming back from the browser: the sign-in page finishes it. (<package>://auth)
        if (data?.scheme == packageName && data.host == "auth") {
            googleReturns.send(GoogleReturn(data.getQueryParameter("code"), data.getQueryParameter("signin_error")))
            intent.data = null // handled: not again if the activity is remade
        }
    }
}
