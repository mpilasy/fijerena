package org.njarasoa.fijerena.feature.provider

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.njarasoa.fijerena.core.network.AccountManager
import org.njarasoa.fijerena.core.network.MediaProviderFactory
import org.njarasoa.fijerena.core.network.XtreamRepository
import org.njarasoa.fijerena.core.network.jellyfin.JellyfinApiService
import org.njarasoa.fijerena.core.network.local.localSourceConfig
import org.njarasoa.fijerena.core.network.local.parseLocalSourceConfig
import org.njarasoa.fijerena.core.network.provider.ProviderRepository
import org.njarasoa.fijerena.core.network.provider.ProviderSettings
import org.njarasoa.fijerena.core.network.smb.DEFAULT_SMB_DOMAIN
import org.njarasoa.fijerena.core.network.smb.parseSmbSourceConfig
import org.njarasoa.fijerena.core.network.smb.smbSourceConfig
import org.njarasoa.fijerena.core.network.smb.smbSourceUrl
import org.njarasoa.fijerena.core.network.smb.splitSmbSharePath
import org.njarasoa.fijerena.core.player.domain.ContentType
import org.njarasoa.fijerena.core.player.domain.ProviderType
import org.njarasoa.fijerena.core.ui.R
import org.njarasoa.fijerena.core.ui.components.CinemaText
import org.njarasoa.fijerena.core.ui.components.CinemaTextField
import org.njarasoa.fijerena.core.ui.components.DialogAction
import org.njarasoa.fijerena.core.ui.components.FieldKeyboards
import org.njarasoa.fijerena.core.ui.components.GlassPanel
import org.njarasoa.fijerena.core.ui.components.TextRole
import org.njarasoa.fijerena.core.ui.components.TextTone
import org.njarasoa.fijerena.core.ui.di.AppContainer
import org.njarasoa.fijerena.core.ui.model.addSourceTypes
import org.njarasoa.fijerena.core.ui.theme.ButtonKind
import org.njarasoa.fijerena.core.ui.theme.CinemaIcons
import org.njarasoa.fijerena.core.ui.theme.CinemaSpacing
import org.njarasoa.fijerena.core.ui.utils.NumberUtils
import org.njarasoa.fijerena.core.ui.utils.nameRes
import org.njarasoa.fijerena.core.ui.viewmodels.ProviderViewModel
import org.njarasoa.fijerena.core.ui.viewmodels.ProviderViewModelFactory
import org.njarasoa.fijerena.core.ui.viewmodels.SaveState
import org.njarasoa.fijerena.core.ui.viewmodels.SyncState
import org.njarasoa.fijerena.core.ui.viewmodels.parseUrlCredentials
import org.njarasoa.fijerena.feature.provider.components.DataManagementSection
import org.njarasoa.fijerena.feature.provider.components.ProviderDangerZoneSection
import org.njarasoa.fijerena.feature.provider.components.ProviderFormSection
import org.njarasoa.fijerena.feature.provider.components.ProviderGuideSection
import org.njarasoa.fijerena.feature.provider.components.ProviderLoginsSection
import org.njarasoa.fijerena.feature.provider.components.ProviderSectionTitle
import org.njarasoa.fijerena.feature.provider.components.QuickConnectDialog
import org.njarasoa.fijerena.feature.provider.components.SourceAdvancedSection
import org.njarasoa.fijerena.feature.provider.components.SourceBadgeSection
import org.njarasoa.fijerena.feature.settings.components.SettingsListRow
import org.njarasoa.fijerena.feature.settings.components.SettingsPickerDialog
import org.njarasoa.fijerena.navigation.LocalDockInset
import org.njarasoa.fijerena.ui.components.CinemaAlertDialog
import org.njarasoa.fijerena.ui.components.MobileScreenHeader
import org.njarasoa.fijerena.ui.components.buttons.CinemaButton
import org.njarasoa.fijerena.ui.components.buttons.CinemaDialogActionButton
import org.njarasoa.fijerena.ui.components.buttons.CinemaOutlinedButton
import org.njarasoa.fijerena.ui.theme.*

/** Saves a list of Strings (the Local folder URIs) in the instance state. */
private val StringListSaver = listSaver<List<String>, String>(save = { it }, restore = { it })

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MobileAddProviderScreen(
    editId: Long = -1L,
    focusPassword: Boolean = false,
    onBack: () -> Unit,
    onSuccess: () -> Unit,
    onGuideSources: (providerId: Long) -> Unit = {},
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val viewModel: ProviderViewModel =
        viewModel(
            factory = ProviderViewModelFactory(context),
        )
    val isEditMode = editId > 0L

    // Saved with the instance state: the Local pickers below open other apps, and this screen can be recreated meanwhile.
    var selectedType by rememberSaveable { mutableStateOf(ProviderType.XTREAM) }
    // The type of the source being edited: always kept on the type list, whatever the build.
    var editedType by remember { mutableStateOf<ProviderType?>(null) }
    var name by rememberSaveable { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var streamOutputFormat by remember { mutableStateOf("m3u8") }
    var playlistType by remember { mutableStateOf("m3u_plus") }
    var passwordVisible by remember { mutableStateOf(false) }
    // From the refused password pop-up ([focusPassword]): a Jellyfin source's password loads empty
    // and takes focus, with the keyboard.
    val passwordFocusRequester = remember { FocusRequester() }
    var passwordFocusPending by remember { mutableStateOf(false) }
    var host by remember { mutableStateOf("") }
    var shareName by remember { mutableStateOf("") }
    var domain by remember { mutableStateOf("") }
    // SMB: no login. The username and password fields are hidden and saved blank, which connects as a guest.
    var smbAnonymous by remember { mutableStateOf(false) }
    // Saved with the instance state: the pickers open other apps, so the process can die while they are open.
    var localFolders by rememberSaveable(stateSaver = StringListSaver) { mutableStateOf<List<String>>(emptyList()) }
    var localM3uPath by rememberSaveable { mutableStateOf("") }
    // The saved source is loaded once: a restored name, type and Local config must not be overwritten by it.
    var localFormLoaded by rememberSaveable { mutableStateOf(false) }
    // The connection as loaded (edit mode): Back with anything different asks before dropping it.
    // Behaviour settings save as they change, so they never count as unsaved.
    var loadedConnection by remember { mutableStateOf(listOf("", "", "", "", "", "", "", "", "")) }
    val hasUnsavedConnectionEdits =
        isEditMode &&
            listOf(name, url, username, password, host, shareName, domain, localFolders.joinToString("\u0000"), localM3uPath) !=
            loadedConnection
    var showDiscardDialog by remember { mutableStateOf(false) }
    // Leaving for the guide sources with unsaved connection edits asks first, as Back does.
    var discardThen by remember { mutableStateOf<(() -> Unit)?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val saveState by viewModel.saveState.collectAsStateWithLifecycle()
    val syncState by viewModel.syncState.collectAsStateWithLifecycle()
    val providers by viewModel.providers.collectAsStateWithLifecycle()
    // A background data sync never blocks saving or leaving: it runs in ProviderSyncManager's own
    // scope, apart from the form.
    val isBusy = saveState is SaveState.Validating || saveState is SaveState.Saving

    var showQuickConnectDialog by remember { mutableStateOf(false) }
    var qcCode by remember { mutableStateOf("") }
    var qcSecret by remember { mutableStateOf("") }
    var qcError by remember { mutableStateOf<String?>(null) }

    val providerRepo = remember { ProviderRepository(context.applicationContext) }
    val coroutineScope = rememberCoroutineScope()
    val localFolderPicker =
        rememberLauncherForActivityResult(
            contract = ActivityResultContracts.OpenDocumentTree(),
        ) { uri ->
            if (uri != null) {
                if (viewModel.takeLocalGrant(uri)) {
                    val uriText = uri.toString()
                    if (uriText !in localFolders) {
                        localFolders = localFolders + uriText
                    }
                    error = null
                } else {
                    error = resources.getString(R.string.provider_local_error_keep_folder_access)
                }
            }
        }
    val localM3uPicker =
        rememberLauncherForActivityResult(
            contract = ActivityResultContracts.OpenDocument(),
        ) { uri ->
            if (uri != null) {
                if (viewModel.takeLocalGrant(uri)) {
                    localM3uPath = uri.toString()
                    error = null
                } else {
                    error = resources.getString(R.string.provider_local_error_keep_file_access)
                }
            }
        }
    var cacheStats by remember { mutableStateOf<XtreamRepository.CacheStats?>(null) }
    var currentProvider by remember { mutableStateOf<org.njarasoa.fijerena.core.network.provider.ProviderEntity?>(null) }

    LaunchedEffect(providers, editId) {
        if (isEditMode) {
            currentProvider = providers.find { it.id == editId }
        }
    }

    var cacheRefreshTrigger by remember { mutableIntStateOf(0) }
    var showClearCacheDialog by remember { mutableStateOf(false) }
    var showClearLiveTvCacheDialog by remember { mutableStateOf(false) }
    var showClearMoviesCacheDialog by remember { mutableStateOf(false) }
    var showClearTvShowsCacheDialog by remember { mutableStateOf(false) }

    var providerSettings by remember { mutableStateOf(ProviderSettings.DEFAULT) }
    var showClearFavoritesDialog by remember { mutableStateOf(false) }
    var showClearProgressDialog by remember { mutableStateOf(false) }

    val repository =
        remember {
            val accountManager = AccountManager(context.applicationContext)
            XtreamRepository(accountManager, context.applicationContext)
        }

    LaunchedEffect(editId, cacheRefreshTrigger) {
        if (isEditMode) {
            cacheStats = providerRepo.getCacheStatsForProvider(editId)
            val ps = providerRepo.getProviderSettings(editId)
            providerSettings = ps
            streamOutputFormat = ps.streamOutputFormat
            playlistType = ps.playlistType
        }
    }

    // A sync started here outlives this screen, so pick it up again on return.
    LaunchedEffect(editId) {
        if (isEditMode) viewModel.observeRunningSync(editId)
    }

    // Refresh the UI data when a sync completes.
    LaunchedEffect(syncState) {
        if (syncState is SyncState.Success || syncState is SyncState.Error) {
            cacheRefreshTrigger++
        }
    }

    // Edit mode: load the provider's data from the repository.
    LaunchedEffect(editId) {
        if (isEditMode) {
            val provider = providerRepo.getProviderById(editId)
            if (provider != null) {
                val restored = localFormLoaded
                if (!restored) name = provider.name
                url = provider.url
                // The source's login, the same for every profile.
                val login = withContext(Dispatchers.IO) { providerRepo.getLogin(provider) }
                username = login.username
                smbAnonymous = provider.type == "SMB" && login.username.isBlank()
                // From the refused password pop-up: the saved one is wrong, so the field starts empty.
                passwordFocusPending = focusPassword && provider.type == "JELLYFIN"
                password = if (passwordFocusPending) "" else login.password
                val savedType =
                    try {
                        ProviderType.valueOf(provider.type)
                    } catch (_: Exception) {
                        // cancellation-ok: no suspension point in the try
                        ProviderType.XTREAM
                    }
                if (!restored) selectedType = savedType
                editedType = savedType
                if (provider.type == "SMB" && provider.config.isNotBlank()) {
                    val smbConfig = parseSmbSourceConfig(provider.config)
                    host = smbConfig.host
                    shareName = smbConfig.share
                    domain = smbConfig.domain.takeUnless { it.equals(DEFAULT_SMB_DOMAIN, ignoreCase = true) }.orEmpty()
                }
                val savedLocal = parseLocalSourceConfig(if (provider.type == "LOCAL") provider.config else "")
                if (provider.type == "LOCAL" && !restored) {
                    localFolders = savedLocal.rootPaths
                    localM3uPath = savedLocal.m3uPath.orEmpty()
                }
                localFormLoaded = true
                loadedConnection =
                    listOf(
                        provider.name,
                        url,
                        username,
                        password,
                        host,
                        shareName,
                        domain,
                        savedLocal.rootPaths.joinToString("\u0000"),
                        savedLocal.m3uPath.orEmpty(),
                    )
            }
        }
    }

    LaunchedEffect(passwordFocusPending) {
        if (passwordFocusPending) {
            passwordFocusRequester.requestFocus()
            passwordFocusPending = false
        }
    }

    // Make main / Remove in Logins changed the main login: reload the fields so Save doesn't put
    // the old one back. Other unsaved edits (name, URL) stay.
    val reloadMainLogin: () -> Unit = {
        coroutineScope.launch {
            providerRepo.getProviderById(editId)?.let { provider ->
                val login = withContext(Dispatchers.IO) { providerRepo.getLogin(provider) }
                username = login.username
                password = login.password
                loadedConnection =
                    loadedConnection.toMutableList().also {
                        it[2] = login.username
                        it[3] = login.password
                    }
            }
        }
    }

    val requestBack: () -> Unit = {
        if (hasUnsavedConnectionEdits) showDiscardDialog = true else onBack()
    }
    BackHandler(enabled = hasUnsavedConnectionEdits) { showDiscardDialog = true }

    // Validate the connection fields for the selected type, then save through the ViewModel.
    val submitConnection: () -> Unit = {
        val validationError =
            when (selectedType) {
                ProviderType.XTREAM -> {
                    when {
                        name.isBlank() -> resources.getString(R.string.provider_error_name_required)
                        url.isBlank() -> resources.getString(R.string.provider_error_url_required)
                        username.isBlank() -> resources.getString(R.string.provider_error_username_required)
                        password.isBlank() -> resources.getString(R.string.provider_error_password_required)
                        else -> null
                    }
                }

                ProviderType.JELLYFIN -> {
                    when {
                        name.isBlank() -> resources.getString(R.string.provider_error_name_required)
                        url.isBlank() -> resources.getString(R.string.provider_error_url_required)
                        username.isBlank() -> resources.getString(R.string.provider_error_username_required)
                        password.isBlank() -> resources.getString(R.string.provider_error_password_required)
                        else -> null
                    }
                }

                ProviderType.SMB -> {
                    when {
                        name.isBlank() -> resources.getString(R.string.provider_error_name_required)
                        host.isBlank() -> resources.getString(R.string.provider_error_host_required)
                        splitSmbSharePath(shareName).first.isBlank() -> resources.getString(R.string.provider_error_share_required)
                        else -> null
                    }
                }

                ProviderType.LOCAL -> {
                    when {
                        name.isBlank() -> {
                            resources.getString(R.string.provider_error_name_required)
                        }

                        localFolders.isEmpty() && localM3uPath.isBlank() -> {
                            resources.getString(R.string.provider_error_local_source_required)
                        }

                        else -> {
                            null
                        }
                    }
                }

                ProviderType.REMOTE_M3U -> {
                    when {
                        name.isBlank() -> resources.getString(R.string.provider_error_name_required)
                        url.isBlank() -> resources.getString(R.string.provider_error_m3u_url_required)
                        else -> null
                    }
                }
            }

        if (validationError != null) {
            error = validationError
        } else {
            val saveUrl =
                when (selectedType) {
                    ProviderType.SMB -> smbSourceUrl(host, shareName)
                    ProviderType.LOCAL -> ""
                    else -> url.trim()
                }
            val saveConfig =
                when (selectedType) {
                    ProviderType.SMB -> smbSourceConfig(host, shareName, domain)
                    ProviderType.LOCAL -> localSourceConfig(localFolders, localM3uPath.ifBlank { null })
                    else -> ""
                }

            viewModel.validateAndSave(
                id = if (isEditMode) editId else null,
                name = name.trim(),
                url = saveUrl,
                username = username.trim(),
                password = password.trim(),
                type = selectedType.name,
                config = saveConfig,
                onComplete = onSuccess,
                initialSettings = ProviderSettings(streamOutputFormat = streamOutputFormat, playlistType = playlistType),
            )
        }
    }
    val submitLabel =
        when (saveState) {
            is SaveState.Validating -> {
                stringResource(R.string.provider_connecting)
            }

            is SaveState.Saving -> {
                stringResource(R.string.provider_saving)
            }

            else -> {
                if (isEditMode) {
                    stringResource(R.string.provider_save_connection_button)
                } else {
                    stringResource(R.string.provider_add_title)
                }
            }
        }

    Scaffold(
        topBar = {
            MobileScreenHeader(
                title = if (isEditMode) stringResource(R.string.provider_edit_title) else stringResource(R.string.provider_add_title),
                onBack = requestBack,
            )
        },
    ) { paddingValues ->
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
                    .padding(CinemaSpacing.md)
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = LocalDockInset.current),
        ) {
            // Provider type: the same row when adding and editing; disabled when editing (the type
            // of an existing source cannot change).
            if (isEditMode) {
                ProviderSectionTitle(title = stringResource(R.string.provider_section_connection))
                SettingsListRow(
                    title = stringResource(R.string.provider_type_label),
                    summary = stringResource(selectedType.nameRes),
                    enabled = false,
                )
            } else {
                // A row like Settings' (as on TV); the types open in a picker.
                var typePickerOpen by remember { mutableStateOf(false) }
                SettingsListRow(
                    title = stringResource(R.string.provider_type_label),
                    summary = stringResource(selectedType.nameRes),
                    onClick = { typePickerOpen = true },
                )
                if (typePickerOpen) {
                    SettingsPickerDialog(
                        title = stringResource(R.string.provider_type_label),
                        options =
                            addSourceTypes(isTv = false, editedType = editedType)
                                .map { stringResource(it.nameRes) to it },
                        selected = selectedType,
                        onSelect = { type ->
                            selectedType = type
                            error = null
                            typePickerOpen = false
                        },
                        onDismiss = { typePickerOpen = false },
                    )
                }
            }

            Spacer(modifier = Modifier.height(CinemaSpacing.md))

            CinemaTextField(
                value = name,
                onValueChange = {
                    name = it
                    error = null
                },
                label = stringResource(R.string.provider_name_label),
                keyboardOptions = FieldKeyboards.Name,
                placeholder =
                    when (selectedType) {
                        ProviderType.XTREAM -> stringResource(R.string.provider_name_placeholder_xtream)
                        ProviderType.JELLYFIN -> stringResource(R.string.provider_name_placeholder_jellyfin)
                        ProviderType.SMB -> stringResource(R.string.provider_name_placeholder_smb)
                        ProviderType.LOCAL -> stringResource(R.string.provider_name_placeholder_local)
                        ProviderType.REMOTE_M3U -> stringResource(R.string.provider_name_placeholder_remote_m3u)
                    },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            ProviderFormSection(
                selectedType = selectedType,
                url = url,
                onUrlChange = { url = it },
                username = username,
                onUsernameChange = { username = it },
                password = password,
                onPasswordChange = { password = it },
                passwordVisible = passwordVisible,
                onPasswordVisibleChange = { passwordVisible = it },
                host = host,
                onHostChange = { host = it },
                shareName = shareName,
                onShareNameChange = { shareName = it },
                domain = domain,
                onDomainChange = { domain = it },
                anonymous = smbAnonymous,
                onAnonymousChange = {
                    smbAnonymous = it
                    if (it) {
                        username = ""
                        password = ""
                    }
                },
                isEditMode = isEditMode,
                isBusy = isBusy,
                onErrorChange = { error = it },
                onShowQuickConnectDialogChange = { showQuickConnectDialog = it },
                onStreamOutputFormatChange = { streamOutputFormat = it },
                onPlaylistTypeChange = { playlistType = it },
                onQcCodeChange = { qcCode = it },
                onQcSecretChange = { qcSecret = it },
                onQcErrorChange = { qcError = it },
                passwordFocusRequester = passwordFocusRequester,
                localFolders = localFolders,
                onAddLocalFolderClick = { localFolderPicker.launch(null) },
                onRemoveLocalFolder = { folder ->
                    localFolders = localFolders.filterNot { it == folder }
                    error = null
                },
                localM3uPath = localM3uPath,
                onPickLocalM3uClick = {
                    localM3uPicker.launch(arrayOf("audio/x-mpegurl", "application/vnd.apple.mpegurl", "text/plain", "*/*"))
                },
                onClearLocalM3uClick = {
                    localM3uPath = ""
                    error = null
                },
            )

            if (isEditMode) {
                // Save sits right under the login it saves; the rest of the screen applies on its own.
                FormErrorText(error)
                Spacer(modifier = Modifier.height(CinemaSpacing.md))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(CinemaSpacing.sm),
                ) {
                    CinemaOutlinedButton(
                        onClick = onBack,
                        enabled = !isBusy,
                        modifier = Modifier.weight(1f),
                    ) { CinemaText(stringResource(R.string.common_cancel), role = TextRole.Label, tone = TextTone.Inherit) }
                    CinemaButton(
                        onClick = submitConnection,
                        enabled = !isBusy,
                        modifier = Modifier.weight(1f),
                    ) { CinemaText(submitLabel, role = TextRole.Label, tone = TextTone.Inherit) }
                }
            }

            SourceBadgeSection(
                isEditMode = isEditMode,
                editId = editId,
                providerSettings = providerSettings,
                coroutineScope = coroutineScope,
                providerRepo = providerRepo,
                onProviderSettingsChange = { providerSettings = it },
            )
            if (isEditMode && editedType == ProviderType.XTREAM) {
                ProviderLoginsSection(
                    providerId = editId,
                    onMainLoginChanged = reloadMainLogin,
                )
            }

            if (isEditMode && currentProvider?.let { MediaProviderFactory.hasLiveTv(it) } == true) {
                ProviderGuideSection(
                    providerId = editId,
                    showProvidesGuide = selectedType == ProviderType.XTREAM,
                    providerSettings = providerSettings,
                    onProvidesGuideChange = { enabled ->
                        providerSettings = providerSettings.copy(providesGuide = enabled, providesGuideSetByUser = true)
                        viewModel.setProvidesGuide(editId, enabled)
                    },
                    onGuideSourcesClick = {
                        val open = { onGuideSources(editId) }
                        if (hasUnsavedConnectionEdits) discardThen = open else open()
                    },
                )
            }
            SourceAdvancedSection(
                isEditMode = isEditMode,
                editId = editId,
                selectedType = selectedType,
                providerSettings = providerSettings,
                playlistType = playlistType,
                coroutineScope = coroutineScope,
                providerRepo = providerRepo,
                onProviderSettingsChange = { providerSettings = it },
                onStreamOutputFormatChange = { streamOutputFormat = it },
                onPlaylistTypeChange = { playlistType = it },
            )
            DataManagementSection(
                isEditMode = isEditMode,
                editId = editId,
                cacheStats = cacheStats,
                selectedType = selectedType,
                viewModel = viewModel,
                isBusy = isBusy,
                syncState = syncState,
                currentProvider = currentProvider,
            )
            ProviderDangerZoneSection(
                isEditMode = isEditMode,
                cacheStats = cacheStats,
                onClearFavorites = { showClearFavoritesDialog = true },
                onClearProgress = { showClearProgressDialog = true },
                onClearAllCache = { showClearCacheDialog = true },
                onClearLiveTvCache = { showClearLiveTvCacheDialog = true },
                onClearMoviesCache = { showClearMoviesCacheDialog = true },
                onClearTvShowsCache = { showClearTvShowsCacheDialog = true },
            )

            if (!isEditMode) {
                FormErrorText(error)

                Spacer(modifier = Modifier.height(CinemaSpacing.lg))

                CinemaButton(
                    onClick = submitConnection,
                    enabled = !isBusy,
                    modifier = Modifier.fillMaxWidth(),
                ) { CinemaText(submitLabel, role = TextRole.Label, tone = TextTone.Inherit) }

                // The user, not the app, answers for what a source holds (Terms of use).
                Spacer(modifier = Modifier.height(CinemaSpacing.sm))
                CinemaText(
                    stringResource(R.string.provider_add_terms_notice),
                    role = TextRole.BodySmall,
                    tone = TextTone.Secondary,
                )
            }

            if (showDiscardDialog || discardThen != null) {
                CinemaAlertDialog(
                    onDismissRequest = {
                        showDiscardDialog = false
                        discardThen = null
                    },
                    title = stringResource(R.string.provider_discard_changes_title),
                    text = { CinemaText(stringResource(R.string.provider_discard_changes_message), tone = TextTone.Secondary) },
                    danger =
                        DialogAction(stringResource(R.string.provider_discard_button)) {
                            val then = discardThen
                            showDiscardDialog = false
                            discardThen = null
                            if (then != null) then() else onBack()
                        },
                    cancel =
                        DialogAction(stringResource(R.string.provider_keep_editing_button)) {
                            showDiscardDialog = false
                            discardThen = null
                        },
                )
            }

            val failedState = saveState as? SaveState.ValidationFailed
            if (failedState != null) {
                val saveUrl =
                    when (selectedType) {
                        ProviderType.SMB -> smbSourceUrl(host, shareName)
                        ProviderType.LOCAL -> ""
                        else -> url.trim()
                    }
                val saveConfig =
                    when (selectedType) {
                        ProviderType.SMB -> smbSourceConfig(host, shareName, domain)
                        ProviderType.LOCAL -> localSourceConfig(localFolders, localM3uPath.ifBlank { null })
                        else -> ""
                    }

                CinemaAlertDialog(
                    onDismissRequest = { viewModel.resetSaveState() },
                    title = stringResource(R.string.provider_connection_failed),
                    text = { CinemaText(failedState.errorMessage, tone = TextTone.Secondary) },
                    // Going back to fix the login is the main action; saving anyway stays secondary.
                    main = DialogAction(stringResource(R.string.provider_go_back)) { viewModel.resetSaveState() },
                    others =
                        listOf(
                            DialogAction(stringResource(R.string.provider_save_anyway)) {
                                viewModel.forceSave(
                                    id = if (isEditMode) editId else null,
                                    name = name.trim(),
                                    url = saveUrl,
                                    username = username.trim(),
                                    password = password.trim(),
                                    type = selectedType.name,
                                    config = saveConfig,
                                    onComplete = onSuccess,
                                    initialSettings =
                                        ProviderSettings(
                                            streamOutputFormat = streamOutputFormat,
                                            playlistType = playlistType,
                                        ),
                                )
                            },
                        ),
                )
            }

            if (showClearCacheDialog) {
                CinemaAlertDialog(
                    onDismissRequest = { showClearCacheDialog = false },
                    title = stringResource(R.string.provider_clear_cache_all_title),
                    text = {
                        CinemaText(stringResource(R.string.provider_clear_cache_all_message), tone = TextTone.Secondary)
                    },
                    danger =
                        DialogAction(stringResource(R.string.provider_clear_all_button)) {
                            coroutineScope.launch {
                                providerRepo.clearAllCacheForProvider(editId)
                                cacheRefreshTrigger++
                                showClearCacheDialog = false
                            }
                        },
                    cancel = DialogAction(stringResource(R.string.common_cancel)) { showClearCacheDialog = false },
                )
            }

            if (showClearLiveTvCacheDialog) {
                CinemaAlertDialog(
                    onDismissRequest = { showClearLiveTvCacheDialog = false },
                    title = stringResource(R.string.provider_clear_cache_live_title),
                    text = { CinemaText(stringResource(R.string.provider_clear_cache_live_message), tone = TextTone.Secondary) },
                    danger =
                        DialogAction(stringResource(R.string.provider_clear_button)) {
                            coroutineScope.launch {
                                providerRepo.clearCacheForProviderContentType(editId, ContentType.LIVE_TV)
                                cacheRefreshTrigger++
                                showClearLiveTvCacheDialog = false
                            }
                        },
                    cancel = DialogAction(stringResource(R.string.common_cancel)) { showClearLiveTvCacheDialog = false },
                )
            }

            if (showClearMoviesCacheDialog) {
                CinemaAlertDialog(
                    onDismissRequest = { showClearMoviesCacheDialog = false },
                    title = stringResource(R.string.provider_clear_cache_movies_title),
                    text = { CinemaText(stringResource(R.string.provider_clear_cache_movies_message), tone = TextTone.Secondary) },
                    danger =
                        DialogAction(stringResource(R.string.provider_clear_button)) {
                            coroutineScope.launch {
                                providerRepo.clearCacheForProviderContentType(editId, ContentType.MOVIES)
                                cacheRefreshTrigger++
                                showClearMoviesCacheDialog = false
                            }
                        },
                    cancel = DialogAction(stringResource(R.string.common_cancel)) { showClearMoviesCacheDialog = false },
                )
            }

            if (showClearTvShowsCacheDialog) {
                CinemaAlertDialog(
                    onDismissRequest = { showClearTvShowsCacheDialog = false },
                    title = stringResource(R.string.provider_clear_cache_tvshows_title),
                    text = { CinemaText(stringResource(R.string.provider_clear_cache_tvshows_message), tone = TextTone.Secondary) },
                    danger =
                        DialogAction(stringResource(R.string.provider_clear_button)) {
                            coroutineScope.launch {
                                providerRepo.clearCacheForProviderContentType(editId, ContentType.TV_SHOWS)
                                cacheRefreshTrigger++
                                showClearTvShowsCacheDialog = false
                            }
                        },
                    cancel = DialogAction(stringResource(R.string.common_cancel)) { showClearTvShowsCacheDialog = false },
                )
            }
            if (showClearFavoritesDialog) {
                CinemaAlertDialog(
                    onDismissRequest = { showClearFavoritesDialog = false },
                    title = stringResource(R.string.provider_clear_favorites_title),
                    text = {
                        CinemaText(stringResource(R.string.provider_clear_favorites_message), tone = TextTone.Secondary)
                    },
                    danger =
                        DialogAction(stringResource(R.string.common_ok)) {
                            coroutineScope.launch {
                                // The live per-provider store via AppContainer, not a fresh
                                // XtreamRepository on provider 0, so the cached instance's
                                // in-memory favourites match what was just removed from disk.
                                AppContainer.getInstance(context).getMediaRepository(editId).clearFavorites()
                            }
                            showClearFavoritesDialog = false
                        },
                    cancel = DialogAction(stringResource(R.string.common_cancel)) { showClearFavoritesDialog = false },
                )
            }

            if (showClearProgressDialog) {
                CinemaAlertDialog(
                    onDismissRequest = { showClearProgressDialog = false },
                    title = stringResource(R.string.provider_clear_progress_title),
                    text = {
                        CinemaText(stringResource(R.string.provider_clear_progress_message), tone = TextTone.Secondary)
                    },
                    danger =
                        DialogAction(stringResource(R.string.common_ok)) {
                            coroutineScope.launch {
                                AppContainer.getInstance(context).getMediaRepository(editId).clearWatchHistory()
                            }
                            showClearProgressDialog = false
                        },
                    cancel = DialogAction(stringResource(R.string.common_cancel)) { showClearProgressDialog = false },
                )
            }

            QuickConnectDialog(
                showQuickConnectDialog = showQuickConnectDialog,
                editId = if (isEditMode) editId else null,
                qcCode = qcCode,
                qcSecret = qcSecret,
                qcError = qcError,
                url = url,
                name = name,
                username = username,
                context = context,
                viewModel = viewModel,
                onQcCodeChange = { qcCode = it },
                onQcSecretChange = { qcSecret = it },
                onQcErrorChange = { qcError = it },
                onShowQuickConnectDialogChange = { showQuickConnectDialog = it },
                onSuccess = onSuccess,
            )
        }
    }
}

@Composable
private fun FormErrorText(message: String?) {
    message?.let {
        Spacer(modifier = Modifier.height(CinemaSpacing.sm))
        CinemaText(it, tone = TextTone.Danger)
    }
}
