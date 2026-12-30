package com.fenrir.manager.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.fenrir.manager.data.model.StoreSortOption
import com.fenrir.manager.data.model.VaultApp
import com.fenrir.manager.ui.components.EmptyVaultView
import com.fenrir.manager.ui.state.FenrirUiState
import com.fenrir.manager.ui.theme.FenrirThemeDefaults

@Composable
fun StoreScreen(
    uiState: FenrirUiState,
    filteredApps: List<VaultApp>,
    onSearchChanged: (String) -> Unit,
    onCategorySelected: (String) -> Unit,
    onSortChanged: (StoreSortOption) -> Unit,
    onOpenApp: (String) -> Unit,
    onOpenAdmin: () -> Unit
) {
    val palette = FenrirThemeDefaults.palette
    var showSortMenu by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
    ) {
        Spacer(Modifier.height(14.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text("APP CATALOGUE", style = MaterialTheme.typography.headlineMedium)
                Text(
                    "${filteredApps.size} application(s) shown",
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            Box {
                IconButton(onClick = { showSortMenu = true }) {
                    Icon(Icons.AutoMirrored.Filled.Sort, contentDescription = "Sort", tint = palette.accent)
                }
                DropdownMenu(
                    expanded = showSortMenu,
                    onDismissRequest = { showSortMenu = false },
                    modifier = Modifier.background(palette.surface)
                ) {
                    StoreSortOption.entries.forEach { option ->
                        DropdownMenuItem(
                            text = {
                                Text(
                                    option.label,
                                    color = if (option == uiState.sortOption) palette.accent else palette.textPrimary
                                )
                            },
                            onClick = {
                                onSortChanged(option)
                                showSortMenu = false
                            }
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = uiState.searchQuery,
            onValueChange = onSearchChanged,
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            placeholder = { Text("Search apps, packages, tags...", color = palette.textMuted) },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = palette.textMuted) },
            trailingIcon = {
                if (uiState.searchQuery.isNotEmpty()) {
                    IconButton(onClick = { onSearchChanged("") }) {
                        Icon(Icons.Default.Close, contentDescription = "Clear", tint = palette.textMuted)
                    }
                }
            },
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = palette.accent,
                unfocusedBorderColor = palette.border,
                focusedContainerColor = palette.card,
                unfocusedContainerColor = palette.card,
                focusedTextColor = palette.textPrimary,
                unfocusedTextColor = palette.textPrimary
            )
        )

        Spacer(Modifier.height(12.dp))
        val allCats = listOf("All") + uiState.catalogue.categories.map { it.name }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(allCats, key = { it }) { cat ->
                val selected = cat.equals(uiState.selectedCategory, ignoreCase = true)
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (selected) palette.accent else palette.card)
                        .border(
                            1.dp,
                            if (selected) palette.accent else palette.border,
                            RoundedCornerShape(999.dp)
                        )
                        .clickable { onCategorySelected(cat) }
                        .padding(horizontal = 14.dp, vertical = 7.dp)
                ) {
                    Text(
                        text = cat,
                        style = MaterialTheme.typography.labelLarge,
                        color = if (selected) palette.background else palette.textPrimary
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        if (filteredApps.isEmpty()) {
            EmptyVaultView(
                title = if (uiState.publishedApps.isEmpty()) "Catalogue is Empty" else "No Matches Found",
                message = if (uiState.publishedApps.isEmpty()) {
                    "Add applications via Admin Panel or sync from a remote catalogue URL."
                } else {
                    "Try a different search term or switch back to the All category."
                },
                primaryActionLabel = if (uiState.publishedApps.isEmpty()) "Open Admin Panel" else "Reset Filters",
                onPrimaryAction = {
                    if (uiState.publishedApps.isEmpty()) {
                        onOpenAdmin()
                    } else {
                        onSearchChanged("")
                        onCategorySelected("All")
                    }
                }
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(filteredApps, key = { it.id }) { app ->
                    AppListCard(app = app, uiState = uiState, onClick = { onOpenApp(app.id) })
                }
            }
        }
    }
}
