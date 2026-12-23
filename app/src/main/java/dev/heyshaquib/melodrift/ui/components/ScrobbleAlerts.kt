package dev.heyshaquib.melodrift.ui.components

import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.chrisbanes.haze.HazeState
import dev.heyshaquib.melodrift.R
import dev.heyshaquib.melodrift.data.scrobbling.LibreFM
import dev.heyshaquib.melodrift.data.settings.AppSettings
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

private const val LIBREFM_POLL_INTERVAL_MS = 2_500L
private const val LIBREFM_TOKEN_TIMEOUT_MS = 10 * 60_000L

@Composable
fun ListenBrainzTokenAlert(
    hazeState: HazeState,
    tokenInput: String,
    onTokenInputChange: (String) -> Unit,
    hasSavedToken: Boolean,
    onSave: () -> Unit,
    onRemove: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertScaffold(hazeState = hazeState, onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 19.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = stringResource(R.string.listenbrainz_token),
                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 17.sp, fontWeight = FontWeight.W600),
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )
            Text(
                text = stringResource(R.string.listenbrainz_token_description),
                modifier = Modifier.padding(top = 4.dp, bottom = 14.dp),
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp, lineHeight = 17.sp),
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )
            ScrobblePillTextField(
                value = tokenInput,
                onValueChange = onTokenInputChange,
                placeholder = stringResource(R.string.api_token),
                isPassword = false,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { onSave() }),
            )
        }
        AlertRule()
        AlertAction(label = stringResource(R.string.save), emphasised = true, onClick = onSave)
        if (hasSavedToken) {
            AlertRule()
            AlertAction(
                label = stringResource(R.string.remove),
                emphasised = false,
                destructive = true,
                onClick = onRemove,
            )
        }
        AlertRule()
        AlertAction(label = stringResource(R.string.cancel), emphasised = false, onClick = onDismiss)
    }
}

@Composable
fun LibrefmEndpointAlert(
    hazeState: HazeState,
    serverInput: String,
    onServerInputChange: (String) -> Unit,
    error: String?,
    onSave: () -> Unit,
    onResetDefault: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertScaffold(hazeState = hazeState, onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 19.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = stringResource(R.string.librefm_server),
                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 17.sp, fontWeight = FontWeight.W600),
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )
            Text(
                text = error ?: stringResource(R.string.librefm_server_description),
                modifier = Modifier.padding(top = 4.dp, bottom = 14.dp),
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp, lineHeight = 17.sp),
                color = if (error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )
            ScrobblePillTextField(
                value = serverInput,
                onValueChange = onServerInputChange,
                placeholder = LibreFM.DEFAULT_API_ENDPOINT,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { onSave() }),
            )
        }
        AlertRule()
        AlertAction(label = stringResource(R.string.save), emphasised = true, onClick = onSave)
        AlertRule()
        AlertAction(label = stringResource(R.string.reset_to_default), emphasised = false, onClick = onResetDefault)
        AlertRule()
        AlertAction(label = stringResource(R.string.cancel), emphasised = false, onClick = onDismiss)
    }
}

@Composable
fun LibrefmLoginAlert(
    hazeState: HazeState,
    waiting: Boolean,
    error: String?,
    onSignIn: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertScaffold(hazeState = hazeState, onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 19.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = stringResource(R.string.librefm_login),
                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 17.sp, fontWeight = FontWeight.W600),
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )
            Text(
                text = error ?: stringResource(
                    if (waiting) R.string.librefm_waiting_for_approval else R.string.librefm_login_description,
                ),
                modifier = Modifier.padding(top = 4.dp),
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp, lineHeight = 17.sp),
                color = if (error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )
        }
        AlertRule()
        AlertAction(
            label = stringResource(if (waiting) R.string.librefm_open_again else R.string.librefm_continue_in_browser),
            emphasised = true,
            onClick = onSignIn,
        )
        AlertRule()
        AlertAction(
            label = stringResource(R.string.cancel),
            emphasised = false,
            onClick = onDismiss,
        )
    }
}

/**
 * Self-contained Libre.fm / GNU FM browser OAuth host with immediate polling upon `ON_RESUME`.
 */
@Composable
fun LibrefmSignInHost(hazeState: HazeState, onClose: () -> Unit) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val loginScope = rememberCoroutineScope()
    var activeToken by remember { mutableStateOf<String?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var starting by remember { mutableStateOf(false) }
    val resumeSignals = remember { Channel<Unit>(Channel.CONFLATED) }

    DisposableEffect(lifecycleOwner, activeToken) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && activeToken != null) {
                resumeSignals.trySend(Unit)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(activeToken) {
        val token = activeToken ?: return@LaunchedEffect
        val deadline = System.currentTimeMillis() + LIBREFM_TOKEN_TIMEOUT_MS
        while (true) {
            val result = LibreFM.getSession(token)
            if (!LibreFM.isAwaitingApproval(result)) {
                result
                    .onSuccess { auth ->
                        AppSettings.setLibrefmSessionKey(auth.session.key)
                        AppSettings.setLibrefmUsername(auth.session.name)
                        AppSettings.setLibrefmEnabled(true)
                        AppSettings.setLibrefmScrobbleEnabled(true)
                        onClose()
                    }
                    .onFailure { failure ->
                        activeToken = null
                        errorMessage =
                            if ((failure as? LibreFM.LibreFmException)?.code == LibreFM.ERROR_TOKEN_EXPIRED) {
                                resources.getString(R.string.librefm_sign_in_expired)
                            } else {
                                failure.message ?: resources.getString(R.string.login_failed)
                            }
                    }
                break
            }
            if (System.currentTimeMillis() + LIBREFM_POLL_INTERVAL_MS > deadline) {
                activeToken = null
                errorMessage = resources.getString(R.string.librefm_sign_in_expired)
                break
            }
            withTimeoutOrNull(LIBREFM_POLL_INTERVAL_MS) { resumeSignals.receive() }
        }
    }

    fun openAuthPage(token: String) {
        try {
            val intent = Intent(Intent.ACTION_VIEW, LibreFM.getAuthUrl(token).toUri())
            context.startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            errorMessage = resources.getString(R.string.login_failed)
        } catch (ex: Exception) {
            errorMessage = ex.message ?: resources.getString(R.string.login_failed)
        }
    }

    LibrefmLoginAlert(
        hazeState = hazeState,
        waiting = activeToken != null,
        error = errorMessage,
        onSignIn = {
            errorMessage = null
            activeToken?.let {
                openAuthPage(it)
                return@LibrefmLoginAlert
            }
            if (starting) return@LibrefmLoginAlert
            starting = true
            loginScope.launch {
                val token = runCatching {
                    LibreFM.configure(
                        endpoint = AppSettings.librefmEndpoint.value.ifBlank { LibreFM.DEFAULT_API_ENDPOINT },
                        apiKey = AppSettings.librefmApiKey.value.ifBlank { LibreFM.DEFAULT_CLIENT_KEY },
                        secret = AppSettings.librefmSecret.value.ifBlank { LibreFM.DEFAULT_CLIENT_SECRET },
                        sessionKey = AppSettings.librefmSessionKey.value.ifBlank { null },
                    )
                    LibreFM.getToken().getOrThrow().token
                }.getOrElse { failure ->
                    errorMessage = failure.message ?: resources.getString(R.string.login_failed)
                    starting = false
                    return@launch
                }
                starting = false
                activeToken = token
                openAuthPage(token)
            }
        },
        onDismiss = onClose,
    )
}

@Composable
fun LibrefmEndpointHost(hazeState: HazeState, onClose: () -> Unit) {
    val resources = LocalResources.current
    val currentEndpoint by AppSettings.librefmEndpoint.collectAsStateWithLifecycle()
    var serverInput by remember(currentEndpoint) { mutableStateOf(currentEndpoint) }
    var endpointError by remember { mutableStateOf<String?>(null) }

    fun applyEndpoint(normalized: String) {
        if (normalized != currentEndpoint && AppSettings.librefmSessionKey.value.isNotBlank()) {
            AppSettings.setLibrefmSessionKey("")
            AppSettings.setLibrefmUsername("")
            AppSettings.setLibrefmEnabled(false)
            AppSettings.setLibrefmScrobbleEnabled(false)
            AppSettings.setLibrefmNowPlaying(false)
        }
        AppSettings.setLibrefmEndpoint(normalized)
        onClose()
    }

    LibrefmEndpointAlert(
        hazeState = hazeState,
        serverInput = serverInput,
        onServerInputChange = {
            serverInput = it
            endpointError = null
        },
        error = endpointError,
        onSave = {
            val trimmed = serverInput.trim()
            if (trimmed.isEmpty()) {
                applyEndpoint("")
            } else {
                val normalized = runCatching { LibreFM.normalizeEndpoint(trimmed) }.getOrNull()
                if (normalized == null) {
                    endpointError = resources.getString(R.string.librefm_server_invalid)
                } else {
                    applyEndpoint(normalized)
                }
            }
        },
        onResetDefault = { applyEndpoint("") },
        onDismiss = onClose,
    )
}

@Composable
fun ListenBrainzTokenHost(hazeState: HazeState, onClose: () -> Unit) {
    val currentToken by AppSettings.listenBrainzToken.collectAsStateWithLifecycle()
    var tokenInput by remember(currentToken) { mutableStateOf(currentToken) }

    ListenBrainzTokenAlert(
        hazeState = hazeState,
        tokenInput = tokenInput,
        onTokenInputChange = { tokenInput = it },
        hasSavedToken = currentToken.isNotBlank(),
        onSave = {
            val trimmed = tokenInput.trim()
            AppSettings.setListenBrainzToken(trimmed)
            AppSettings.setListenBrainzEnabled(trimmed.isNotEmpty())
            onClose()
        },
        onRemove = {
            AppSettings.setListenBrainzToken("")
            AppSettings.setListenBrainzEnabled(false)
            onClose()
        },
        onDismiss = onClose,
    )
}

@Composable
private fun ScrobblePillTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    isPassword: Boolean = false,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(40.dp)
            .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(11.dp))
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        if (value.isEmpty()) {
            Text(
                text = placeholder,
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyMedium.copy(
                fontSize = 15.sp,
                color = MaterialTheme.colorScheme.onBackground,
            ),
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            visualTransformation = if (isPassword) PasswordVisualTransformation() else VisualTransformation.None,
            keyboardOptions = keyboardOptions,
            keyboardActions = keyboardActions,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
