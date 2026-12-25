package app.pwhs.updater.presentation.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.pwhs.core.R
import app.pwhs.core.ui.theme.Spacing
import app.pwhs.updater.presentation.UpdatesUiState

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun UpdatesFilterBar(
    uiState: UpdatesUiState,
    onCategorySelected: (String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        if (uiState.trackedApps.isNotEmpty()) {
            LazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Spacing.L, vertical = Spacing.XS),
                horizontalArrangement = Arrangement.spacedBy(Spacing.S),
            ) {
                item {
                    FilterChip(
                        selected = uiState.selectedCategory == null,
                        onClick = { onCategorySelected(null) },
                        label = { Text(stringResource(R.string.updates_filter_all)) },
                    )
                }

                item {
                    FilterChip(
                        selected = uiState.selectedCategory == UpdatesUiState.CATEGORY_INSTALLED,
                        onClick = {
                            if (uiState.selectedCategory == UpdatesUiState.CATEGORY_INSTALLED) {
                                onCategorySelected(null)
                            } else {
                                onCategorySelected(UpdatesUiState.CATEGORY_INSTALLED)
                            }
                        },
                        label = {
                            Text(
                                if (uiState.installedCount > 0) {
                                    "${stringResource(R.string.updates_filter_installed)} (${uiState.installedCount})"
                                } else {
                                    stringResource(R.string.updates_filter_installed)
                                }
                            )
                        },
                    )
                }

                item {
                    FilterChip(
                        selected = uiState.selectedCategory == UpdatesUiState.CATEGORY_UPDATES,
                        onClick = {
                            if (uiState.selectedCategory == UpdatesUiState.CATEGORY_UPDATES) {
                                onCategorySelected(null)
                            } else {
                                onCategorySelected(UpdatesUiState.CATEGORY_UPDATES)
                            }
                        },
                        label = {
                            Text(
                                if (uiState.updateCount > 0) {
                                    "${stringResource(R.string.updates_filter_updates)} (${uiState.updateCount})"
                                } else {
                                    stringResource(R.string.updates_filter_updates)
                                }
                            )
                        },
                    )
                }

                items(uiState.categories) { category ->
                    FilterChip(
                        selected = uiState.selectedCategory == category,
                        onClick = {
                            if (uiState.selectedCategory == category) {
                                onCategorySelected(null)
                            } else {
                                onCategorySelected(category)
                            }
                        },
                        label = { Text(category) },
                    )
                }
            }
        }

        if (uiState.isChecking && uiState.checkingProgress != null) {
            val (current, total) = uiState.checkingProgress
            val progress = if (total > 0) current.toFloat() / total.toFloat() else 0f
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Spacing.L, vertical = Spacing.XS),
            ) {
                Text(
                    text = stringResource(R.string.updates_checking_progress, current, total),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                Spacer(modifier = Modifier.height(Spacing.XS))
                LinearWavyProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}
