package dev.heyshaquib.melodrift.ui.profile

import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import dev.heyshaquib.melodrift.R
import dev.heyshaquib.melodrift.data.profile.LocalProfile
import dev.heyshaquib.melodrift.data.profile.LocalProfileStore
import dev.heyshaquib.melodrift.ui.components.ProfileAvatar
import dev.heyshaquib.melodrift.ui.screens.SettingsPageTitle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun ProfileEditScreen(
    profile: LocalProfile,
    contentPadding: PaddingValues,
    onRegisterCloseHandler: ((() -> Unit)?) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val focusManager = LocalFocusManager.current
    val scope = rememberCoroutineScope()

    var nameText by rememberSaveable(profile.name) { mutableStateOf(profile.name) }
    var pendingPhotoBytes by remember { mutableStateOf<ByteArray?>(null) }
    var previewBitmap by remember { mutableStateOf<ImageBitmap?>(null) }
    var removePhoto by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var showDiscardDialog by remember { mutableStateOf(false) }

    val hasPhoto = pendingPhotoBytes != null || (!removePhoto && profile.photoFile?.exists() == true)
    val hasChanges = nameText.trim() != profile.name.trim() ||
        pendingPhotoBytes != null ||
        (removePhoto && profile.photoFile != null)

    LaunchedEffect(pendingPhotoBytes) {
        val bytes = pendingPhotoBytes
        previewBitmap = if (bytes == null) {
            null
        } else {
            withContext(Dispatchers.Default) {
                runCatching {
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                }.getOrNull()
            }
        }
    }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        errorMessage = null
        busy = true
        scope.launch {
            try {
                val prepared = LocalProfileStore.preparePhotoPngFromUri(context, uri)
                pendingPhotoBytes = prepared
                removePhoto = false
            } catch (_: Throwable) {
                errorMessage = resources.getString(R.string.profile_photo_error)
            } finally {
                busy = false
            }
        }
    }

    fun requestClose() {
        if (busy) return
        if (hasChanges) {
            showDiscardDialog = true
        } else {
            onClose()
        }
    }

    fun saveChanges() {
        if (busy) return
        focusManager.clearFocus()
        errorMessage = null
        busy = true
        scope.launch {
            try {
                LocalProfileStore.save(
                    name = nameText,
                    photoPngBytes = pendingPhotoBytes,
                    removePhoto = removePhoto,
                )
                onClose()
            } catch (_: Throwable) {
                errorMessage = resources.getString(R.string.profile_save_error)
                busy = false
            }
        }
    }

    val latestRequestClose by rememberUpdatedState(::requestClose)
    DisposableEffect(Unit) {
        onRegisterCloseHandler { latestRequestClose() }
        onDispose { onRegisterCloseHandler(null) }
    }

    BackHandler(enabled = hasChanges || busy) {
        requestClose()
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(contentPadding),
    ) {
        SettingsPageTitle(stringResource(R.string.profile_edit_action))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            ProfileAvatar(
                name = nameText,
                photoFile = if (removePhoto) null else profile.photoFile,
                photoBitmap = previewBitmap,
                size = 128.dp,
            )
            Spacer(Modifier.height(18.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedButton(
                    enabled = !busy,
                    onClick = {
                        photoPicker.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                        )
                    },
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PhotoLibrary,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.profile_change_photo))
                }
                if (hasPhoto) {
                    TextButton(
                        enabled = !busy,
                        onClick = {
                            pendingPhotoBytes = null
                            removePhoto = true
                            errorMessage = null
                        },
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.profile_remove_photo))
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
            OutlinedTextField(
                value = nameText,
                onValueChange = { next ->
                    if (next.length <= LocalProfileStore.MAX_NAME_LENGTH) {
                        nameText = next
                    }
                },
                enabled = !busy,
                singleLine = true,
                label = { Text(stringResource(R.string.profile_name)) },
                placeholder = { Text(stringResource(R.string.profile_name_hint)) },
                supportingText = {
                    Text("${nameText.length} / ${LocalProfileStore.MAX_NAME_LENGTH}")
                },
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Words,
                    imeAction = ImeAction.Done,
                ),
                keyboardActions = KeyboardActions(onDone = { saveChanges() }),
                modifier = Modifier.fillMaxWidth(),
            )
            if (errorMessage != null) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = errorMessage.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            Spacer(Modifier.height(20.dp))
            Button(
                enabled = !busy,
                onClick = ::saveChanges,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
            ) {
                if (busy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                } else {
                    Text(stringResource(R.string.profile_save))
                }
            }
        }
    }

    if (showDiscardDialog) {
        AlertDialog(
            onDismissRequest = { showDiscardDialog = false },
            title = { Text(stringResource(R.string.profile_discard_title)) },
            text = { Text(stringResource(R.string.profile_discard_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDiscardDialog = false
                        onClose()
                    },
                ) {
                    Text(
                        text = stringResource(R.string.profile_discard_confirm),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showDiscardDialog = false }) {
                    Text(stringResource(R.string.profile_keep_editing))
                }
            },
        )
    }
}
