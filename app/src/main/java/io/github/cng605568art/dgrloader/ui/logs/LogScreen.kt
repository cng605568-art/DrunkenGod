package io.github.cng605568art.dgrloader.ui.logs

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.cng605568art.dgrloader.appContainer
import io.github.cng605568art.dgrloader.runtime.RuntimeBridgeManager
import io.github.cng605568art.dgrloader.ui.icons.DgrIcons
import io.github.cng605568art.dgrloader.ui.theme.DgrColors
import io.github.cng605568art.dgrloader.ui.theme.MonoStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class LogViewModel(private val bridge: RuntimeBridgeManager) : ViewModel() {
    private val savedLines = MutableStateFlow<List<String>>(emptyList())

    /** Live lines from the running session, or the saved log from the previous session. */
    val lines: StateFlow<List<String>> = combine(bridge.sessionLog, savedLines) { live, saved ->
        live.ifEmpty { saved }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _fullText = MutableStateFlow("")
    val fullText: StateFlow<String> = _fullText.asStateFlow()

    init {
        viewModelScope.launch {
            val text = withContext(Dispatchers.IO) {
                runCatching { bridge.sessionLogFile.takeIf { it.isFile }?.readText().orEmpty() }.getOrDefault("")
            }
            _fullText.value = text
            savedLines.value = text.lines().takeLast(500).filter { it.isNotEmpty() }
        }
    }

    fun textForCopy(): String = lines.value.joinToString("\n").ifEmpty { _fullText.value }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LogScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val container = context.appContainer
    val vm: LogViewModel = viewModel { LogViewModel(container.runtimeBridge) }
    val lines by vm.lines.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    LaunchedEffect(lines.size) {
        if (lines.isNotEmpty()) listState.scrollToItem(lines.lastIndex)
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text("Session log") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(DgrIcons.Back, contentDescription = "Back") } },
                actions = {
                    IconButton(onClick = {
                        copyToClipboard(context, vm.textForCopy())
                        scope.launch { snackbar.showSnackbar("Log copied to clipboard") }
                    }) { Icon(DgrIcons.Copy, contentDescription = "Copy log") }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        if (lines.isEmpty()) {
            Box(
                Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentAlignment = Alignment.Center,
            ) {
                Text("No session yet. Launch the game to see runtime output here.", color = DgrColors.Muted)
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .background(Color(0xFF05060A)),
                contentPadding = PaddingValues(12.dp),
            ) {
                items(lines) { line ->
                    Text(
                        line,
                        style = MonoStyle,
                        color = when {
                            line.contains("ERROR", ignoreCase = true) || line.contains("err:") -> DgrColors.Error
                            line.startsWith("[dgr]") -> DgrColors.Secondary
                            line.contains("warn", ignoreCase = true) -> DgrColors.Warning
                            else -> Color(0xFFCFD6E6)
                        },
                    )
                }
            }
        }
    }
}

private fun copyToClipboard(context: Context, text: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText("DGR session log", text))
}
