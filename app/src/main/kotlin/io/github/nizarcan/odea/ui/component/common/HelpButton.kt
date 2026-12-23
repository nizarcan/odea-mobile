package io.github.nizarcan.odea.ui.component.common

import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import io.github.nizarcan.odea.R
import io.github.nizarcan.odea.icons.Icons
import io.github.nizarcan.odea.icons.outlined.Help
import io.github.nizarcan.odea.ui.component.dialog.AlertDialog

@Composable
fun HelpButton(
	modifier: Modifier = Modifier,
	helpDescription: @Composable () -> Unit
) {
	var dialogIsOpen by rememberSaveable { mutableStateOf(false) }
	val onDismissRequest = { dialogIsOpen = false }

	IconButton(
		modifier = modifier,
		onClick = { dialogIsOpen = true }
	) {
		Icon(
			imageVector = Icons.Outlined.Help,
			contentDescription = stringResource(R.string.action_help)
		)
	}

	if (dialogIsOpen) {
		AlertDialog(
			onDismissRequest = onDismissRequest,
			text = helpDescription,
			confirmButton = {
				Button(onClick = onDismissRequest) {
					Text(stringResource(R.string.action_ok))
				}
			}
		)
	}
}
