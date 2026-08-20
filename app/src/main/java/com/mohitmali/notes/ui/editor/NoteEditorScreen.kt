package com.mohitmali.notes.ui.editor

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.selection.selectable
import androidx.hilt.navigation.compose.hiltViewModel
import com.mohitmali.notes.R
import com.mohitmali.notes.ui.theme.NoteColorNameRes
import com.mohitmali.notes.ui.theme.NoteColorPalette
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NoteEditorScreen(
    onBack: () -> Unit,
    viewModel: NoteEditorViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsState()
    val scope = rememberCoroutineScope()

    // Only navigates away once the trash write actually succeeds, so a failure leaves the
    // note visible (restored by the ViewModel) instead of silently disappearing.
    fun requestDelete() {
        scope.launch {
            try {
                viewModel.deleteNote()
                onBack()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Stay on screen; uiState.deleteError now reflects the failure.
            }
        }
    }

    // Only navigates away once the final flush actually succeeds, so a save failure keeps
    // the user on screen (with uiState.saveError driving a retry) instead of losing the
    // edit behind a navigation that already happened. Shared by the system back
    // gesture/button (BackHandler) and the top-bar back icon below.
    fun requestBack() {
        scope.launch {
            try {
                viewModel.flushPendingSave()
                onBack()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Stay on screen; uiState.saveError now reflects the failure.
            }
        }
    }

    BackHandler { requestBack() }

    DisposableEffect(Unit) {
        // Best-effort only: BackHandler and the icons below already await their save/delete
        // before navigating, so this only catches the composable being torn down some other
        // way (see NoteEditorViewModel.flushPendingSaveBestEffort).
        onDispose { viewModel.flushPendingSaveBestEffort() }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {},
                navigationIcon = {
                    IconButton(onClick = ::requestBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
                    }
                },
                actions = {
                    IconButton(onClick = viewModel::onTogglePin, enabled = !uiState.loadError) {
                        Icon(
                            imageVector = if (uiState.isPinned) Icons.Filled.PushPin else Icons.Outlined.PushPin,
                            contentDescription = stringResource(if (uiState.isPinned) R.string.action_unpin else R.string.action_pin),
                        )
                    }
                    IconButton(onClick = viewModel::onToggleFavorite, enabled = !uiState.loadError) {
                        Icon(
                            imageVector = if (uiState.isFavorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                            contentDescription = stringResource(if (uiState.isFavorite) R.string.action_unfavorite else R.string.action_favorite),
                        )
                    }
                    IconButton(onClick = ::requestDelete) {
                        Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.action_delete))
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp),
        ) {
            ColorPickerRow(
                selectedColorHex = uiState.colorHex,
                onColorSelected = viewModel::onColorSelected,
                enabled = !uiState.loadError,
            )
            if (uiState.saveError) {
                TextButton(onClick = viewModel::retrySave) {
                    Text(stringResource(R.string.save_error))
                }
            }
            if (uiState.deleteError) {
                TextButton(onClick = ::requestDelete) {
                    Text(stringResource(R.string.delete_error))
                }
            }
            if (uiState.loadError) {
                // Editing is disabled below while this is showing (see the `enabled` params
                // throughout this screen), so retrying the load is the only way to make
                // further edits stick — there's nothing else for this button to race with.
                TextButton(onClick = viewModel::retryLoad) {
                    Text(stringResource(R.string.load_error))
                }
            }
            TextField(
                value = uiState.title,
                onValueChange = viewModel::onTitleChange,
                enabled = !uiState.loadError,
                placeholder = { Text(stringResource(R.string.new_note_title_hint)) },
                textStyle = MaterialTheme.typography.titleLarge,
                colors = TextFieldDefaults.colors(
                    unfocusedContainerColor = Color.Transparent,
                    focusedContainerColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
            TextField(
                value = uiState.content,
                onValueChange = viewModel::onContentChange,
                enabled = !uiState.loadError,
                placeholder = { Text(stringResource(R.string.new_note_body_hint)) },
                textStyle = MaterialTheme.typography.bodyLarge,
                colors = TextFieldDefaults.colors(
                    unfocusedContainerColor = Color.Transparent,
                    focusedContainerColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent,
                ),
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = 4.dp),
            )
        }
    }
}

@Composable
private fun ColorPickerRow(
    selectedColorHex: String?,
    onColorSelected: (String?) -> Unit,
    enabled: Boolean,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        NoteColorPalette.forEachIndexed { index, hex ->
            val isNone = hex == NoteColorPalette.first()
            val color = Color(android.graphics.Color.parseColor(hex))
            val isSelected = selectedColorHex == hex || (selectedColorHex == null && isNone)
            val name = stringResource(NoteColorNameRes[index])
            Surface(
                color = color,
                shape = CircleShape,
                border = if (isSelected) {
                    androidx.compose.foundation.BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
                } else {
                    androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                },
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .selectable(
                        selected = isSelected,
                        enabled = enabled,
                        role = Role.RadioButton,
                        onClick = { onColorSelected(if (isNone) null else hex) },
                    )
                    .semantics { contentDescription = name },
            ) {}
        }
    }
}
