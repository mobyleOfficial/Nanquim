package com.mobyle.nanquim.presentation.common

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.window.DialogProperties
import com.mobyle.nanquim.R

@Composable
fun RequiredUpdateDialog(
    onUpdate: () -> Unit,
    onExit: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = {},
        properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false),
        title = { Text(stringResource(R.string.update_required_title)) },
        text = { Text(stringResource(R.string.update_required_body)) },
        confirmButton = { TextButton(onClick = onUpdate) { Text(stringResource(R.string.update_required_update)) } },
        dismissButton = { TextButton(onClick = onExit) { Text(stringResource(R.string.update_required_exit)) } },
    )
}

@Composable
fun UpdateReadyDialog(
    onRestart: () -> Unit,
    onLater: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onLater,
        title = { Text(stringResource(R.string.update_ready_title)) },
        text = { Text(stringResource(R.string.update_ready_body)) },
        confirmButton = { TextButton(onClick = onRestart) { Text(stringResource(R.string.update_ready_restart)) } },
        dismissButton = { TextButton(onClick = onLater) { Text(stringResource(R.string.update_ready_later)) } },
    )
}
