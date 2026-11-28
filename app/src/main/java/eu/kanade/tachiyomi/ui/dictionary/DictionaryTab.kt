package eu.kanade.tachiyomi.ui.dictionary

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.Navigator
import cafe.adriel.voyager.navigator.currentOrThrow
import cafe.adriel.voyager.navigator.tab.TabOptions
import dev.zacsweers.metrox.viewmodel.metroViewModel
import eu.kanade.presentation.dictionary.DictionarySearchScreen
import eu.kanade.presentation.util.Tab
import eu.kanade.tachiyomi.ui.main.MainActivity
import eu.kanade.tachiyomi.ui.setting.SettingsScreen
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.automirroredrounded.LibraryBooks
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource

data object DictionaryTab : Tab {

    override val options: TabOptions
        @Composable
        get() {
            return TabOptions(
                index = 5u,
                title = stringResource(MR.strings.label_dictionary),
                icon = rememberVectorPainter(MaterialSymbols.AutoMirroredRounded.LibraryBooks),
            )
        }

    override suspend fun onReselect(navigator: Navigator) {
        // Could add functionality here if needed
    }

    @Composable
    override fun Content() {
        val context = LocalContext.current
        val viewModel = metroViewModel<DictionarySearchViewModel>()
        val state by viewModel.state.collectAsState()
        val navigator = LocalNavigator.currentOrThrow

        DictionarySearchScreen(
            state = state,
            snackbarHostState = viewModel.snackbarHostState,
            onQueryChange = viewModel::updateQuery,
            onSearch = viewModel::search,
            onTermGroupClick = { terms ->
                viewModel.addGroupToAnki(terms)
            },
            onPlayAudioClick = viewModel::fetchAndPlayAudio,
            onOpenDictionarySettings = {
                navigator.push(SettingsScreen(SettingsScreen.Destination.Dictionary))
            },
        )

        // Refresh dictionaries when the screen resumes (e.g., returning from settings)
        val lifecycleOwner = LocalLifecycleOwner.current
        DisposableEffect(lifecycleOwner) {
            val observer = LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_RESUME) {
                    viewModel.refreshDictionaries()
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose {
                lifecycleOwner.lifecycle.removeObserver(observer)
            }
        }

        LaunchedEffect(Unit) {
            viewModel.events.collectLatest { event ->
                when (event) {
                    is DictionarySearchViewModel.Event.ShowError -> {
                        val message = when (val payload = event.message) {
                            is DictionarySearchViewModel.UiMessage.Resource -> context.getString(
                                payload.value.resourceId,
                            )
                            is DictionarySearchViewModel.UiMessage.Text -> payload.value
                        }
                        viewModel.snackbarHostState.showSnackbar(message)
                    }
                    is DictionarySearchViewModel.Event.ShowMessage -> {
                        val message = when (val payload = event.message) {
                            is DictionarySearchViewModel.UiMessage.Resource -> context.getString(
                                payload.value.resourceId,
                            )
                            is DictionarySearchViewModel.UiMessage.Text -> payload.value
                        }
                        viewModel.snackbarHostState.showSnackbar(message)
                    }
                }
            }
        }

        LaunchedEffect(Unit) {
            (context as? MainActivity)?.ready = true
        }

        val activity = context as? Activity

        DisposableEffect(activity) {
            onDispose {
                if (activity?.isChangingConfigurations != true) {
                    viewModel.clearExternal()
                }
            }
        }

        BackHandler(enabled = state.isFromExternal) {
            viewModel.clearExternal()
            if (activity?.moveTaskToBack(true) != true) {
                activity?.finish()
            }
        }

        LaunchedEffect(Unit) {
            queryEvent.receiveAsFlow().collectLatest { event ->
                // Wait until dictionaries are loaded so the search can find enabled ones
                viewModel.state.first { !it.isLoading }
                if (event.fromExternal) {
                    viewModel.searchFromExternal(event.query)
                } else {
                    viewModel.updateQuery(event.query)
                    viewModel.search(event.query)
                }
            }
        }
    }

    // For invoking search from other screens
    private data class QueryEvent(val query: String, val fromExternal: Boolean)
    private val queryEvent = Channel<QueryEvent>(Channel.CONFLATED)
    suspend fun search(query: String, fromExternal: Boolean = false) =
        queryEvent.send(QueryEvent(query, fromExternal))
}
