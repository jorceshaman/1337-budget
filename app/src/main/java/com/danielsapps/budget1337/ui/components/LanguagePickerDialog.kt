package com.danielsapps.budget1337.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.danielsapps.budget1337.R
import com.danielsapps.budget1337.ui.i18n.AppLocaleManager
import com.danielsapps.budget1337.ui.i18n.SupportedAppLanguage
import com.danielsapps.budget1337.ui.theme.AppIcons
import java.util.Locale

@Composable
fun LanguagePickerDialog(
    currentTag: String,
    onSelectLanguage: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val displayLocale: Locale = LocalConfiguration.current.locales[0] ?: Locale.ROOT
    var searchQuery by remember { mutableStateOf("") }
    val normalizedCurrent = remember(currentTag) {
        AppLocaleManager.normalizeToSupportedTag(currentTag)
    }
    val sortedLanguages = remember(displayLocale) {
        AppLocaleManager.sortedLanguagesForDisplay(displayLocale)
    }
    val filteredLanguages = remember(sortedLanguages, searchQuery, displayLocale) {
        if (searchQuery.isBlank()) {
            sortedLanguages
        } else {
            sortedLanguages.filter { AppLocaleManager.matchesQuery(it, searchQuery, displayLocale) }
        }
    }
    val systemDefaultLabel = stringResource(R.string.language_system_default)
    val showSystemDefault = remember(searchQuery, systemDefaultLabel) {
        searchQuery.isBlank() ||
            AppLocaleManager.normalizeSearchText(systemDefaultLabel)
                .contains(AppLocaleManager.normalizeSearchText(searchQuery)) ||
            AppLocaleManager.normalizeSearchText(AppLocaleManager.SYSTEM_DEFAULT_TAG)
                .contains(AppLocaleManager.normalizeSearchText(searchQuery))
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = AppIcons.Language,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = stringResource(R.string.language_picker_title),
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = {
                        Text(
                            text = stringResource(R.string.language_search_placeholder),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    leadingIcon = {
                        Icon(AppIcons.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                    },
                    trailingIcon = {
                        if (searchQuery.isNotBlank()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(
                                    AppIcons.Close,
                                    contentDescription = stringResource(R.string.cd_clear_search),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(340.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (showSystemDefault) {
                        item(key = AppLocaleManager.SYSTEM_DEFAULT_TAG) {
                            LanguageOptionRow(
                                label = systemDefaultLabel,
                                subtitle = stringResource(R.string.language_system_default_subtitle),
                                selected = normalizedCurrent == AppLocaleManager.SYSTEM_DEFAULT_TAG,
                                onClick = {
                                    onSelectLanguage(AppLocaleManager.SYSTEM_DEFAULT_TAG)
                                    onDismiss()
                                }
                            )
                        }
                        item(key = "divider_system") {
                            HorizontalDivider(
                                modifier = Modifier.padding(vertical = 2.dp),
                                color = MaterialTheme.colorScheme.outlineVariant
                            )
                        }
                    }

                    if (filteredLanguages.isEmpty() && !showSystemDefault) {
                        item(key = "no_matches") {
                            Text(
                                text = stringResource(R.string.language_no_matches),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(vertical = 16.dp, horizontal = 8.dp)
                            )
                        }
                    } else {
                        items(
                            items = filteredLanguages,
                            key = { it.tag }
                        ) { lang: SupportedAppLanguage ->
                            val label = remember(lang.tag, displayLocale) {
                                AppLocaleManager.formatPickerDisplayName(lang, displayLocale)
                            }
                            LanguageOptionRow(
                                label = label,
                                subtitle = lang.tag,
                                selected = normalizedCurrent == lang.tag,
                                onClick = {
                                    onSelectLanguage(lang.tag)
                                    onDismiss()
                                }
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(
                    text = stringResource(R.string.action_close),
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    )
}

@Composable
private fun LanguageOptionRow(
    label: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(10.dp),
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            RadioButton(selected = selected, onClick = onClick)
            Spacer(modifier = Modifier.width(4.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
