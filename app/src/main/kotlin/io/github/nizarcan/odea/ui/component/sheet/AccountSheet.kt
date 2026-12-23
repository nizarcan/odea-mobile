/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.ui.component.sheet

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.SubcomposeAsyncImage
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import io.github.nizarcan.odea.R
import io.github.nizarcan.odea.database.dao.AlbumDao
import io.github.nizarcan.odea.di.LocalAccountSession
import io.github.nizarcan.odea.di.LocalNavStack
import io.github.nizarcan.odea.domain.accounts.Account
import io.github.nizarcan.odea.domain.accounts.AccountLibraryInfo
import io.github.nizarcan.odea.domain.accounts.AccountSessions
import io.github.nizarcan.odea.domain.accounts.AccountManager
import io.github.nizarcan.odea.domain.accounts.AccountStore
import io.github.nizarcan.odea.domain.accounts.ServerTypeLabel
import io.github.nizarcan.odea.domain.manager.playback.SleepTimerManager
import io.github.nizarcan.odea.domain.manager.playback.SleepTimerMode
import io.github.nizarcan.odea.domain.manager.session.LoginManager
import io.github.nizarcan.odea.domain.manager.session.SessionManager
import io.github.nizarcan.odea.domain.manager.session.SyncManager
import io.github.nizarcan.odea.domain.manager.session.SyncState
import io.github.nizarcan.odea.domain.manager.session.canShare
import io.github.nizarcan.odea.domain.manager.session.getUser
import io.github.nizarcan.odea.domain.manager.session.supportsExtension
import io.github.nizarcan.odea.domain.server.ServerExtension
import io.github.nizarcan.odea.icons.Icons
import io.github.nizarcan.odea.icons.filled.Settings
import io.github.nizarcan.odea.icons.outlined.Add
import io.github.nizarcan.odea.icons.outlined.ArrowBack
import io.github.nizarcan.odea.icons.outlined.Bedtime
import io.github.nizarcan.odea.icons.outlined.Check
import io.github.nizarcan.odea.icons.outlined.ChevronForward
import io.github.nizarcan.odea.icons.outlined.Delete
import io.github.nizarcan.odea.icons.outlined.Edit
import io.github.nizarcan.odea.icons.outlined.Forum
import io.github.nizarcan.odea.icons.outlined.LibraryBooks
import io.github.nizarcan.odea.icons.outlined.LibraryMusic
import io.github.nizarcan.odea.icons.outlined.Refresh
import io.github.nizarcan.odea.icons.outlined.Share
import io.github.nizarcan.odea.ui.component.common.Monogram
import io.github.nizarcan.odea.ui.component.common.SegmentedListButton
import io.github.nizarcan.odea.ui.component.common.SegmentedListButtonDefaults
import io.github.nizarcan.odea.ui.component.common.SegmentedListItem
import io.github.nizarcan.odea.ui.component.common.SegmentedListItemDefaults
import io.github.nizarcan.odea.ui.component.dialog.FormDialog
import io.github.nizarcan.odea.ui.component.layout.TopBarButton
import io.github.nizarcan.odea.ui.navigation.Screen
import io.github.nizarcan.odea.designsystem.theme.positive
import io.github.nizarcan.odea.ui.util.label

private enum class AccountSheetView {
	Accounts,
	Manage
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountSheet(
	onDismissRequest: () -> Unit
) {
	val backStack = LocalNavStack.current
	val loginManager = koinInject<LoginManager>()
	val sessionManager = koinInject<SessionManager>()
	val syncManager = koinInject<SyncManager>()
	val syncState by syncManager.syncState.collectAsStateWithLifecycle()
	val accountStore = koinInject<AccountStore>()
	val accountSession = LocalAccountSession.current
	val accountSessions = koinInject<AccountSessions>()
	val switchingAccountId by accountSessions.switching.collectAsStateWithLifecycle()
	val accountManager = koinInject<AccountManager>()
	val albumDao = koinInject<AlbumDao>()
	val context = LocalContext.current

	var view by rememberSaveable { mutableStateOf(AccountSheetView.Accounts) }
	var accounts by remember { mutableStateOf(accountStore.accounts) }
	var librarySizes by remember { mutableStateOf<Map<String, Int?>>(emptyMap()) }
	var removeTarget by remember { mutableStateOf<Account?>(null) }
	var renameTarget by remember { mutableStateOf<Account?>(null) }

	val activeAccountId = accountSession.accountId

	LaunchedEffect(accounts) {
		librarySizes = AccountLibraryInfo.load(
			context = context,
			accounts = accounts,
			activeAccountId = activeAccountId,
			liveAccountIds = accountSessions.openAccountIds(),
			activeAccountCount = { albumDao.getAlbumCount() }
		)
	}

	var sleepTimerSheetOpen by rememberSaveable { mutableStateOf(false) }
	val sleepTimerManager = koinInject<SleepTimerManager>()
	val sleepTimerMode by sleepTimerManager.mode.collectAsStateWithLifecycle()

	val sheetState = rememberBottomSheetState(
		initialValue = SheetValue.Hidden,
		enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
	)
	var profilePictureUrl by remember { mutableStateOf<String?>(null) }

	LaunchedEffect(Unit) {
		try {
			sessionManager.username
				.takeIf { it.isNotBlank() }
				?.let { username ->
					profilePictureUrl = sessionManager.api.getAvatarUrl(username)
				}
		} catch (_: Exception) {
			profilePictureUrl = null
		}
	}

	val scope = rememberCoroutineScope()
	val animateToDismiss = {
		scope
			.launch { sheetState.hide() }
			.invokeOnCompletion {
				if (!sheetState.isVisible) {
					onDismissRequest()
				}
			}
	}

	ModalBottomSheet(
		onDismissRequest = onDismissRequest,
		sheetState = sheetState,
		contentWindowInsets = {
			BottomSheetDefaults.modalWindowInsets.add(
				WindowInsets(
					left = 12.dp,
					right = 12.dp
				)
			)
		},
		dragHandle = {
			Surface(
				modifier = Modifier.padding(vertical = 6.dp),
				color = MaterialTheme.colorScheme.onSurfaceVariant,
				shape = CircleShape,
			) {
				Box(Modifier.size(width = 32.dp, height = 4.dp))
			}
		}
	) {
		when (view) {
			AccountSheetView.Accounts -> AccountsView(
				accounts = accounts,
				activeAccountId = activeAccountId,
				switchingAccountId = switchingAccountId,
				librarySizes = librarySizes,
				profilePictureUrl = profilePictureUrl,
				onAccountClick = { account ->
					if (account.id != activeAccountId && switchingAccountId == null) {
						animateToDismiss()
						accountManager.switchTo(account.id)
					}
				},
				onAddServer = {
					animateToDismiss()
					loginManager.startAddAccount()
					backStack.add(Screen.Login)
				},
				onManage = { view = AccountSheetView.Manage },
				onOpenConnectionOptions = {
					animateToDismiss()
					backStack.add(Screen.Settings.ConnectionOptions)
				},
				onOpenSettings = {
					animateToDismiss()
					backStack.add(Screen.Settings.Root)
				},
				onOpenShares = {
					animateToDismiss()
					backStack.add(Screen.ShareList)
				},
				onOpenChat = {
					animateToDismiss()
					backStack.add(Screen.Chat)
				},
				onOpenSleepTimer = { sleepTimerSheetOpen = true },
				sleepTimerMode = sleepTimerMode,
				syncState = syncState,
				onSyncClick = {
					if (!syncState.isSyncing) {
						syncManager.triggerManualSync()
					} else {
						syncManager.stopPeriodicSync()
					}
				}
			)

			AccountSheetView.Manage -> ManageView(
				accounts = accounts,
				activeAccountId = activeAccountId,
				onBack = { view = AccountSheetView.Accounts },
				onRename = { renameTarget = it },
				onRemove = { removeTarget = it }
			)
		}
	}

	removeTarget?.let { target ->
		RemoveAccountDialog(
			account = target,
			onDismissRequest = { removeTarget = null },
			onConfirm = {
				removeTarget = null
				accounts = accounts.filterNot { it.id == target.id }
				accountManager.removeAccount(target)
			}
		)
	}

	renameTarget?.let { target ->
		RenameAccountDialog(
			account = target,
			onDismissRequest = { renameTarget = null },
			onConfirm = { label ->
				accountManager.rename(target.id, label)
				accounts = accountStore.accounts
				renameTarget = null
			}
		)
	}

	if (sleepTimerSheetOpen) {
		SleepTimerSheet(onDismissRequest = { sleepTimerSheetOpen = false })
	}
}

@Composable
private fun AccountsView(
	accounts: List<Account>,
	activeAccountId: String?,
	switchingAccountId: String?,
	librarySizes: Map<String, Int?>,
	profilePictureUrl: String?,
	onAccountClick: (Account) -> Unit,
	onAddServer: () -> Unit,
	onManage: () -> Unit,
	onOpenConnectionOptions: () -> Unit,
	onOpenSettings: () -> Unit,
	onOpenShares: () -> Unit,
	onOpenChat: () -> Unit,
	onOpenSleepTimer: () -> Unit,
	sleepTimerMode: SleepTimerMode,
	syncState: SyncState,
	onSyncClick: () -> Unit
) {
	val sessionManager = koinInject<SessionManager>()
	val sleepTimerManager = koinInject<SleepTimerManager>()

	Column(
		modifier = Modifier.verticalScroll(rememberScrollState()),
		verticalArrangement = Arrangement.spacedBy(SegmentedListItemDefaults.SegmentedGap)
	) {
		val activeAccount = accounts.firstOrNull { it.id == activeAccountId }

		Surface(
			color = MaterialTheme.colorScheme.surfaceContainer,
			shape = MaterialTheme.shapes.large,
			onClick = onOpenConnectionOptions
		) {
			Row(
				modifier = Modifier
					.padding(12.dp)
					.fillMaxWidth(),
				verticalAlignment = Alignment.CenterVertically,
				horizontalArrangement = Arrangement.spacedBy(12.dp)
			) {
				if (profilePictureUrl != null) {
					SubcomposeAsyncImage(
						model = profilePictureUrl,
						contentDescription = null,
						modifier = Modifier
							.size(56.dp)
							.clip(CircleShape),
						loading = {
							Surface(color = MaterialTheme.colorScheme.secondary) {
								Box(modifier = Modifier.fillMaxSize())
							}
						},
						error = { Monogram(text = activeAccount?.label.orEmpty()) }
					)
				} else {
					Monogram(text = activeAccount?.label.orEmpty())
				}
				Column(
					modifier = Modifier.weight(1f)
				) {
					Text(
						text = activeAccount?.label ?: sessionManager.username,
						style = MaterialTheme.typography.headlineSmall
					)

					Text(
						text = activeAccount?.let { "${it.username} · ${it.host}" }
							?: sessionManager.instanceUrl,
						style = MaterialTheme.typography.labelSmall,
						color = MaterialTheme.colorScheme.onSurfaceVariant
					)
				}
				Icon(
					imageVector = Icons.Outlined.Edit,
					contentDescription = stringResource(R.string.action_edit),
					tint = MaterialTheme.colorScheme.onSurfaceVariant
				)
			}
		}

		Spacer(Modifier.height(8.dp))

		Column(
			verticalArrangement = Arrangement.spacedBy(SegmentedListItemDefaults.SegmentedGap)
		) {
			val count = accounts.size + 1

			accounts.forEachIndexed { index, account ->
				AccountRow(
					account = account,
					librarySize = librarySizes[account.id],
					isActive = account.id == activeAccountId,
					isSwitching = account.id == switchingAccountId,
					shapes = SegmentedListItemDefaults.segmentedShapes(
						index = index,
						count = count
					),
					onClick = { onAccountClick(account) }
				)
			}

			SegmentedListItem(
				shapes = SegmentedListItemDefaults.segmentedShapes(
					index = accounts.size,
					count = count
				),
				onClick = onAddServer,
				leadingContent = { Icon(Icons.Outlined.Add, null) },
				content = { Text(stringResource(R.string.account_add_server)) }
			)
		}

		SegmentedListItem(
			shapes = SegmentedListItemDefaults.segmentedShapes(index = 0, count = 1),
			onClick = onManage,
			leadingContent = { Icon(Icons.Outlined.Edit, null) },
			trailingContent = {
				Icon(
					imageVector = Icons.Outlined.ChevronForward,
					contentDescription = null,
					tint = MaterialTheme.colorScheme.onSurfaceVariant
				)
			},
			content = { Text(stringResource(R.string.account_manage_servers)) }
		)

		Spacer(Modifier.height(4.dp))

		Column(
			verticalArrangement = Arrangement.spacedBy(SegmentedListItemDefaults.SegmentedGap)
		) {
			val isSharingAllowed = sessionManager.getUser()?.canShare() == true
			val supportsChat = sessionManager.supportsExtension(ServerExtension.SUBSONIC_CHAT)

			var count = 1

			if (isSharingAllowed) count++
			if (supportsChat) count++

			if (isSharingAllowed) {
				SegmentedListItem(
					shapes = SegmentedListItemDefaults.segmentedShapes(index = 0, count = count),
					onClick = onOpenShares,
					leadingContent = { Icon(Icons.Outlined.Share, null) },
					content = { Text(stringResource(R.string.action_view_shares)) }
				)
			}

			if (supportsChat) {
				SegmentedListItem(
					shapes = SegmentedListItemDefaults.segmentedShapes(index = 1, count = count),
					onClick = onOpenChat,
					leadingContent = { Icon(Icons.Outlined.Forum, null) },
					content = { Text(stringResource(R.string.title_chat)) }
				)
			}

			SegmentedListItem(
				shapes = SegmentedListItemDefaults.segmentedShapes(
					index = count - 1,
					count = count
				),
				onClick = onOpenSleepTimer,
				leadingContent = {
					val tint = when (sleepTimerMode) {
						!is SleepTimerMode.Disabled -> MaterialTheme.colorScheme.positive
						else -> LocalContentColor.current
					}
					Icon(
						imageVector = Icons.Outlined.Bedtime,
						contentDescription = null,
						tint = tint
					)
				},
				content = {
					val label = when (val mode = sleepTimerMode) {
						is SleepTimerMode.Time -> stringResource(
							R.string.action_sleep_timer_enabled,
							sleepTimerManager.timeLeft?.label() ?: ""
						)

						is SleepTimerMode.Songs -> stringResource(
							R.string.action_sleep_timer_songs_enabled,
							mode.remaining
						)

						is SleepTimerMode.EndOfQueue -> stringResource(
							R.string.action_sleep_timer_queue_enabled
						)

						is SleepTimerMode.EndOfChapter -> stringResource(
							R.string.action_sleep_timer_chapter_enabled
						)

						else -> stringResource(R.string.action_sleep_timer)
					}
					val color = when (sleepTimerMode) {
						!is SleepTimerMode.Disabled -> MaterialTheme.colorScheme.positive
						else -> LocalContentColor.current
					}
					Text(text = label, color = color)
				}
			)
		}

		Spacer(Modifier.height(4.dp))

		Column(
			verticalArrangement = Arrangement.spacedBy(SegmentedListItemDefaults.SegmentedGap)
		) {
			SegmentedListItem(
				shapes = SegmentedListItemDefaults.segmentedShapes(index = 0, count = 2),
				onClick = onSyncClick,
				leadingContent = {
					if (!syncState.isSyncing) {
						Icon(Icons.Outlined.Refresh, null)
					} else {
						CircularProgressIndicator(
							progress = { syncState.progress },
							modifier = Modifier.size(24.dp),
							color = MaterialTheme.colorScheme.secondary,
							trackColor = MaterialTheme.colorScheme.surfaceVariant,
						)
					}
				},
				content = {
					val label = if (syncState.isSyncing) {
						stringResource(syncState.message)
					} else {
						stringResource(R.string.action_trigger_sync)
					}

					Text(label)
				}
			)

			SegmentedListItem(
				shapes = SegmentedListItemDefaults.segmentedShapes(index = 1, count = 2),
				onClick = onOpenSettings,
				leadingContent = { Icon(Icons.Filled.Settings, null) },
				content = { Text(stringResource(R.string.title_settings)) }
			)
		}
	}
}

@Composable
private fun AccountRow(
	account: Account,
	librarySize: Int?,
	isActive: Boolean,
	isSwitching: Boolean,
	shapes: androidx.compose.material3.ListItemShapes,
	onClick: () -> Unit
) {
	SegmentedListItem(
		shapes = shapes,
		onClick = onClick,
		leadingContent = {
			Icon(
				imageVector = if (account.isAudiobook) {
					Icons.Outlined.LibraryBooks
				} else {
					Icons.Outlined.LibraryMusic
				},
				contentDescription = null
			)
		},
		overlineContent = { Text(account.typeLabel.label()) },
		supportingContent = {
			val size = librarySize?.let {
				if (account.isAudiobook) {
					stringResource(R.string.account_books_count, it)
				} else {
					stringResource(R.string.account_albums_count, it)
				}
			}
			Text(
				listOfNotNull(
					"${account.username} · ${account.host}".takeIf { account.username.isNotBlank() },
					size
				).joinToString(" · ")
			)
		},
		trailingContent = {
			when {
				isActive -> Icon(Icons.Outlined.Check, contentDescription = null)
				isSwitching -> CircularProgressIndicator(
					modifier = Modifier.size(20.dp),
					strokeWidth = 2.dp
				)
			}
		},
		content = { Text(account.label) }
	)
}

@Composable
private fun ManageView(
	accounts: List<Account>,
	activeAccountId: String?,
	onBack: () -> Unit,
	onRename: (Account) -> Unit,
	onRemove: (Account) -> Unit
) {
	Column(
		modifier = Modifier.verticalScroll(rememberScrollState()),
		verticalArrangement = Arrangement.spacedBy(SegmentedListItemDefaults.SegmentedGap)
	) {
		Row(
			verticalAlignment = Alignment.CenterVertically,
			horizontalArrangement = Arrangement.spacedBy(12.dp),
			modifier = Modifier.padding(vertical = 4.dp)
		) {
			TopBarButton(onClick = onBack) {
				Icon(
					imageVector = Icons.Outlined.ArrowBack,
					contentDescription = stringResource(R.string.action_navigate_back)
				)
			}
			Text(
				text = stringResource(R.string.account_manage_servers),
				style = MaterialTheme.typography.headlineSmall
			)
		}

		Spacer(Modifier.height(4.dp))

		accounts.forEachIndexed { index, account ->
			SegmentedListItem(
				shapes = SegmentedListItemDefaults.segmentedShapes(
					index = index,
					count = accounts.size
				),
				leadingContent = {
					Icon(
						imageVector = if (account.isAudiobook) {
							Icons.Outlined.LibraryBooks
						} else {
							Icons.Outlined.LibraryMusic
						},
						contentDescription = null
					)
				},
				supportingContent = {
					Text(
						listOfNotNull(
							account.typeLabel.label(),
							"${account.username} · ${account.host}"
						).joinToString(" · ")
					)
				},
				trailingContent = {
					Row {
						IconButton(onClick = { onRename(account) }) {
							Icon(
								imageVector = Icons.Outlined.Edit,
								contentDescription = stringResource(R.string.account_rename)
							)
						}
						IconButton(onClick = { onRemove(account) }) {
							Icon(
								imageVector = Icons.Outlined.Delete,
								contentDescription = stringResource(R.string.account_remove),
								tint = MaterialTheme.colorScheme.error
							)
						}
					}
				},
				content = {
					Row(verticalAlignment = Alignment.CenterVertically) {
						Text(account.label)
						if (account.id == activeAccountId) {
							Text(
								text = " · ${stringResource(R.string.account_active)}",
								style = MaterialTheme.typography.labelSmall,
								color = MaterialTheme.colorScheme.primary
							)
						}
					}
				}
			)
		}
	}
}

@Composable
private fun RemoveAccountDialog(
	account: Account,
	onDismissRequest: () -> Unit,
	onConfirm: () -> Unit
) {
	FormDialog(
		onDismissRequest = onDismissRequest,
		icon = { Icon(Icons.Outlined.Delete, null) },
		title = { Text(stringResource(R.string.account_remove_title, account.label)) },
		content = { Text(stringResource(R.string.account_remove_message)) },
		buttons = {
			SegmentedListButton(
				modifier = Modifier.fillMaxWidth(),
				onClick = onConfirm,
				shapes = SegmentedListButtonDefaults.shapes(index = 0, count = 2),
				colors = SegmentedListButtonDefaults.errorColors()
			) {
				Text(stringResource(R.string.account_remove))
			}
			SegmentedListButton(
				modifier = Modifier.fillMaxWidth(),
				onClick = onDismissRequest,
				shapes = SegmentedListButtonDefaults.shapes(index = 1, count = 2)
			) {
				Text(stringResource(R.string.action_cancel))
			}
		}
	)
}

@Composable
private fun RenameAccountDialog(
	account: Account,
	onDismissRequest: () -> Unit,
	onConfirm: (String) -> Unit
) {
	val name = remember(account.id) { TextFieldState(account.label) }

	FormDialog(
		onDismissRequest = onDismissRequest,
		icon = { Icon(Icons.Outlined.Edit, null) },
		title = { Text(stringResource(R.string.account_rename)) },
		buttons = {
			SegmentedListButton(
				modifier = Modifier.fillMaxWidth(),
				onClick = { onConfirm(name.text.toString()) },
				enabled = name.text.isNotBlank(),
				shapes = SegmentedListButtonDefaults.shapes(index = 0, count = 2),
				colors = SegmentedListButtonDefaults.primaryColors()
			) {
				Text(stringResource(R.string.action_ok))
			}
			SegmentedListButton(
				modifier = Modifier.fillMaxWidth(),
				onClick = onDismissRequest,
				shapes = SegmentedListButtonDefaults.shapes(index = 1, count = 2)
			) {
				Text(stringResource(R.string.action_cancel))
			}
		},
		content = {
			TextField(
				state = name,
				label = { Text(stringResource(R.string.account_name)) },
				lineLimits = TextFieldLineLimits.SingleLine
			)
		}
	)
}

@Composable
private fun ServerTypeLabel.label(): String = stringResource(
	when (this) {
		ServerTypeLabel.Audiobookshelf -> R.string.account_type_audiobookshelf
		ServerTypeLabel.Navidrome -> R.string.account_type_navidrome
		ServerTypeLabel.Subsonic -> R.string.account_type_subsonic
		ServerTypeLabel.Jellyfin -> R.string.account_type_jellyfin
	}
)
