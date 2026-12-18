package org.njarasoa.fijerena.feature.provider.components

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import org.njarasoa.fijerena.core.network.local.localUriDisplayName
import org.njarasoa.fijerena.core.player.domain.ProviderType
import org.njarasoa.fijerena.core.ui.R
import org.njarasoa.fijerena.core.ui.components.CinemaText
import org.njarasoa.fijerena.core.ui.components.CinemaTextField
import org.njarasoa.fijerena.core.ui.components.FieldKeyboards
import org.njarasoa.fijerena.core.ui.components.GroupHeading
import org.njarasoa.fijerena.core.ui.components.TextRole
import org.njarasoa.fijerena.core.ui.components.TextTone
import org.njarasoa.fijerena.core.ui.theme.CinemaIcons
import org.njarasoa.fijerena.core.ui.theme.CinemaSpacing
import org.njarasoa.fijerena.core.ui.viewmodels.parseUrlCredentials
import org.njarasoa.fijerena.ui.components.CinemaRow
import org.njarasoa.fijerena.ui.components.CinemaRowDefaults
import org.njarasoa.fijerena.ui.components.buttons.CinemaOutlinedButton
import org.njarasoa.fijerena.ui.components.buttons.IconAction

@Composable
fun ColumnScope.ProviderFormSection(
    selectedType: ProviderType,
    url: String,
    onUrlChange: (String) -> Unit,
    username: String,
    onUsernameChange: (String) -> Unit,
    password: String,
    onPasswordChange: (String) -> Unit,
    passwordVisible: Boolean,
    onPasswordVisibleChange: (Boolean) -> Unit,
    host: String,
    onHostChange: (String) -> Unit,
    shareName: String,
    onShareNameChange: (String) -> Unit,
    domain: String = "",
    onDomainChange: (String) -> Unit = {},
    isEditMode: Boolean,
    isBusy: Boolean,
    onErrorChange: (String?) -> Unit,
    onShowQuickConnectDialogChange: (Boolean) -> Unit,
    onStreamOutputFormatChange: (String) -> Unit,
    onPlaylistTypeChange: (String) -> Unit,
    onQcCodeChange: (String) -> Unit,
    onQcSecretChange: (String) -> Unit,
    onQcErrorChange: (String?) -> Unit,
    passwordFocusRequester: FocusRequester? = null,
    localFolders: List<String> = emptyList(),
    onAddLocalFolderClick: () -> Unit = {},
    onRemoveLocalFolder: (String) -> Unit = {},
    localM3uPath: String = "",
    onPickLocalM3uClick: () -> Unit = {},
    onClearLocalM3uClick: () -> Unit = {},
) {
    val context = LocalContext.current
    val resources = androidx.compose.ui.platform.LocalResources.current
    when (selectedType) {
        ProviderType.XTREAM -> {
            Spacer(modifier = Modifier.height(CinemaSpacing.sm))

            CinemaTextField(
                value = url,
                onValueChange = { newValue ->
                    val parsed = parseUrlCredentials(newValue)
                    if (parsed != null) {
                        onUrlChange(parsed.baseUrl)
                        parsed.username?.let { onUsernameChange(it) }
                        parsed.password?.let { onPasswordChange(it) }
                        parsed.streamOutputFormat?.let { onStreamOutputFormatChange(it) }
                        parsed.playlistType?.let { onPlaylistTypeChange(it) }
                    } else {
                        onUrlChange(newValue)
                    }
                    onErrorChange(null)
                },
                label = stringResource(R.string.provider_url_label),
                placeholder = stringResource(R.string.provider_url_placeholder_xtream),
                singleLine = true,
                keyboardOptions = FieldKeyboards.Url,
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(modifier = Modifier.height(CinemaSpacing.sm))

            CinemaTextField(
                value = username,
                onValueChange = {
                    onUsernameChange(it)
                    onErrorChange(null)
                },
                label = stringResource(R.string.provider_username_label),
                keyboardOptions = FieldKeyboards.Username,
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(modifier = Modifier.height(CinemaSpacing.sm))

            CinemaTextField(
                value = password,
                onValueChange = {
                    onPasswordChange(it)
                    onErrorChange(null)
                },
                label = stringResource(R.string.provider_password_label),
                singleLine = true,
                visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    val image = if (passwordVisible) CinemaIcons.VisibilityOff else CinemaIcons.Visibility
                    val description =
                        if (passwordVisible) {
                            stringResource(
                                R.string.provider_hide_password,
                            )
                        } else {
                            stringResource(R.string.provider_show_password)
                        }
                    IconAction(onClick = { onPasswordVisibleChange(!passwordVisible) }, icon = image, label = description)
                },
                keyboardOptions = FieldKeyboards.Password,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        ProviderType.JELLYFIN -> {
            Spacer(modifier = Modifier.height(CinemaSpacing.sm))

            CinemaText(
                stringResource(R.string.provider_jellyfin_household_login),
                role = TextRole.BodySmall,
                tone = TextTone.Secondary,
            )

            Spacer(modifier = Modifier.height(CinemaSpacing.sm))

            CinemaTextField(
                value = url,
                onValueChange = { newValue ->
                    val parsed = parseUrlCredentials(newValue)
                    if (parsed != null) {
                        onUrlChange(parsed.baseUrl)
                        parsed.username?.let { onUsernameChange(it) }
                        parsed.password?.let { onPasswordChange(it) }
                    } else {
                        onUrlChange(newValue)
                    }
                    onErrorChange(null)
                },
                label = stringResource(R.string.provider_url_label),
                placeholder = stringResource(R.string.provider_url_placeholder_jellyfin),
                singleLine = true,
                keyboardOptions = FieldKeyboards.Url,
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(modifier = Modifier.height(CinemaSpacing.sm))

            CinemaTextField(
                value = username,
                onValueChange = {
                    onUsernameChange(it)
                    onErrorChange(null)
                },
                label = stringResource(R.string.provider_username_label),
                keyboardOptions = FieldKeyboards.Username,
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(modifier = Modifier.height(CinemaSpacing.sm))

            CinemaTextField(
                value = password,
                onValueChange = {
                    onPasswordChange(it)
                    onErrorChange(null)
                },
                label = stringResource(R.string.provider_password_label),
                singleLine = true,
                visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    val image = if (passwordVisible) CinemaIcons.VisibilityOff else CinemaIcons.Visibility
                    val description =
                        if (passwordVisible) {
                            stringResource(
                                R.string.provider_hide_password,
                            )
                        } else {
                            stringResource(R.string.provider_show_password)
                        }
                    IconAction(onClick = { onPasswordVisibleChange(!passwordVisible) }, icon = image, label = description)
                },
                keyboardOptions = FieldKeyboards.Password,
                modifier = Modifier.fillMaxWidth().then(passwordFocusRequester?.let { Modifier.focusRequester(it) } ?: Modifier),
            )

            if (!isEditMode) {
                Spacer(modifier = Modifier.height(CinemaSpacing.sm))
                CinemaText(
                    stringResource(R.string.provider_or_separator),
                    role = TextRole.BodySmall,
                    tone = TextTone.Secondary,
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                )
                Spacer(modifier = Modifier.height(CinemaSpacing.xs))
                CinemaOutlinedButton(
                    onClick = {
                        if (url.isBlank()) {
                            onErrorChange(resources.getString(R.string.provider_enter_jellyfin_url_first))
                        } else {
                            onQcCodeChange("")
                            onQcSecretChange("")
                            onQcErrorChange(null)
                            onShowQuickConnectDialogChange(true)
                        }
                    },
                    enabled = !isBusy,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    CinemaText(stringResource(R.string.provider_use_quick_connect), role = TextRole.Label, tone = TextTone.Inherit)
                }
            }
        }

        ProviderType.SMB -> {
            Spacer(modifier = Modifier.height(CinemaSpacing.sm))

            CinemaTextField(
                value = host,
                onValueChange = {
                    onHostChange(it)
                    onErrorChange(null)
                },
                label = stringResource(R.string.provider_host_label),
                keyboardOptions = FieldKeyboards.Url,
                placeholder = stringResource(R.string.provider_host_placeholder),
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(modifier = Modifier.height(CinemaSpacing.sm))

            CinemaTextField(
                value = shareName,
                onValueChange = {
                    onShareNameChange(it)
                    onErrorChange(null)
                },
                label = stringResource(R.string.provider_share_label),
                keyboardOptions = FieldKeyboards.Url,
                placeholder = stringResource(R.string.provider_share_placeholder),
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(modifier = Modifier.height(CinemaSpacing.sm))

            CinemaTextField(
                value = domain,
                onValueChange = {
                    onDomainChange(it)
                    onErrorChange(null)
                },
                label = stringResource(R.string.provider_domain_optional_label),
                keyboardOptions = FieldKeyboards.Username,
                placeholder = stringResource(R.string.provider_domain_placeholder),
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(modifier = Modifier.height(CinemaSpacing.sm))

            CinemaTextField(
                value = username,
                onValueChange = {
                    onUsernameChange(it)
                    onErrorChange(null)
                },
                label = stringResource(R.string.provider_username_optional_label),
                keyboardOptions = FieldKeyboards.Username,
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(modifier = Modifier.height(CinemaSpacing.sm))

            CinemaTextField(
                value = password,
                onValueChange = {
                    onPasswordChange(it)
                    onErrorChange(null)
                },
                label = stringResource(R.string.provider_password_optional_label),
                singleLine = true,
                visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    val image = if (passwordVisible) CinemaIcons.VisibilityOff else CinemaIcons.Visibility
                    val description =
                        if (passwordVisible) {
                            stringResource(
                                R.string.provider_hide_password,
                            )
                        } else {
                            stringResource(R.string.provider_show_password)
                        }
                    IconAction(onClick = { onPasswordVisibleChange(!passwordVisible) }, icon = image, label = description)
                },
                keyboardOptions = FieldKeyboards.Password,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        ProviderType.LOCAL -> {
            Spacer(modifier = Modifier.height(CinemaSpacing.sm))

            CinemaText(
                text = stringResource(R.string.provider_local_notice),
                role = TextRole.BodySmall,
                tone = TextTone.Secondary,
            )

            Spacer(modifier = Modifier.height(CinemaSpacing.md))

            GroupHeading(text = stringResource(R.string.provider_local_folders_heading))

            Spacer(modifier = Modifier.height(CinemaSpacing.xs))

            localFolders.forEach { folderUri ->
                CinemaRow(
                    onClick = null,
                    contentPadding = CinemaRowDefaults.inPanel(),
                ) {
                    CinemaText(
                        text = localUriDisplayName(context, folderUri, isTree = true),
                        role = TextRole.Body,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    IconAction(
                        onClick = { onRemoveLocalFolder(folderUri) },
                        icon = CinemaIcons.Delete,
                        label = stringResource(R.string.provider_local_remove_folder),
                        enabled = !isBusy,
                        tone = TextTone.Danger,
                    )
                }
            }

            Spacer(modifier = Modifier.height(CinemaSpacing.xs))

            CinemaOutlinedButton(
                onClick = onAddLocalFolderClick,
                enabled = !isBusy,
                modifier = Modifier.fillMaxWidth(),
            ) {
                CinemaText(
                    text = stringResource(R.string.provider_local_add_folder),
                    role = TextRole.Label,
                    tone = TextTone.Inherit,
                )
            }

            Spacer(modifier = Modifier.height(CinemaSpacing.md))

            GroupHeading(text = stringResource(R.string.provider_local_m3u_heading))

            Spacer(modifier = Modifier.height(CinemaSpacing.xs))

            if (localM3uPath.isNotBlank()) {
                CinemaRow(
                    onClick = null,
                    contentPadding = CinemaRowDefaults.inPanel(),
                ) {
                    CinemaText(
                        text = localUriDisplayName(context, localM3uPath, isTree = false),
                        role = TextRole.Body,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    IconAction(
                        onClick = onClearLocalM3uClick,
                        icon = CinemaIcons.Delete,
                        label = stringResource(R.string.provider_local_clear_m3u),
                        enabled = !isBusy,
                        tone = TextTone.Danger,
                    )
                }
                Spacer(modifier = Modifier.height(CinemaSpacing.xs))
            }

            CinemaOutlinedButton(
                onClick = onPickLocalM3uClick,
                enabled = !isBusy,
                modifier = Modifier.fillMaxWidth(),
            ) {
                CinemaText(
                    text =
                        stringResource(
                            if (localM3uPath.isNotBlank()) R.string.provider_local_change_m3u else R.string.provider_local_pick_m3u,
                        ),
                    role = TextRole.Label,
                    tone = TextTone.Inherit,
                )
            }
        }

        ProviderType.REMOTE_M3U -> {
            Spacer(modifier = Modifier.height(CinemaSpacing.sm))

            CinemaTextField(
                value = url,
                onValueChange = {
                    onUrlChange(it)
                    onErrorChange(null)
                },
                label = stringResource(R.string.provider_m3u_url_label),
                placeholder = stringResource(R.string.provider_m3u_url_placeholder),
                singleLine = true,
                keyboardOptions = FieldKeyboards.Url,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
