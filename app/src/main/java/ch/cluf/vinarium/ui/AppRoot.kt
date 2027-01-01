package ch.cluf.vinarium.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import ch.cluf.vinarium.AppContainer
import ch.cluf.vinarium.R
import ch.cluf.vinarium.ui.components.LoadingState
import ch.cluf.vinarium.ui.screens.AddWizardScreen
import ch.cluf.vinarium.ui.screens.BottleDetailScreen
import ch.cluf.vinarium.ui.screens.CatalogScreen
import ch.cluf.vinarium.ui.screens.CellarScreen
import ch.cluf.vinarium.ui.screens.EditProducerScreen
import ch.cluf.vinarium.ui.screens.EditVintageScreen
import ch.cluf.vinarium.ui.screens.EditWineScreen
import ch.cluf.vinarium.ui.screens.InventoryScreen
import ch.cluf.vinarium.ui.screens.ScanScreen
import ch.cluf.vinarium.ui.screens.SettingsScreen
import ch.cluf.vinarium.ui.screens.SlotPickerScreen
import ch.cluf.vinarium.ui.screens.SwapPickerScreen
import ch.cluf.vinarium.ui.screens.TastingDetailScreen
import ch.cluf.vinarium.ui.screens.TastingEditScreen
import ch.cluf.vinarium.ui.screens.TastingsScreen
import ch.cluf.vinarium.ui.screens.WineDetailScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun VinariumAppRoot(container: AppContainer) {
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val showMessage: (String) -> Unit = { message ->
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(message, withDismissAction = true)
        }
    }

    var ready by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            runCatching {
                if (container.repository.getCellar() == null && !container.prefs.linked) {
                    container.repository.seedDefaultCellar()
                }
            }
        }
        ready = true
    }

    if (!ready) {
        LoadingState()
        return
    }

    var tab by remember { mutableStateOf(MainTab.INVENTORY) }
    val stack = remember { mutableStateListOf<Dest>() }
    var catalogShowProducers by remember { mutableStateOf(false) }

    val nav = remember {
        AppNav(
            push = { dest -> stack.add(dest) },
            pop = { if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex) },
            replaceTop = { dest ->
                if (stack.isNotEmpty()) stack[stack.lastIndex] = dest else stack.add(dest)
            },
            backToInventory = {
                stack.clear()
                tab = MainTab.INVENTORY
            },
            switchTab = { target ->
                stack.clear()
                tab = target
            },
            showMessage = showMessage,
        )
    }
    BackHandler(enabled = stack.isNotEmpty()) {
        stack.removeAt(stack.lastIndex)
    }
    BackHandler(enabled = stack.isEmpty() && tab != MainTab.INVENTORY) {
        tab = MainTab.INVENTORY
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            if (stack.isEmpty()) {
                NavigationBar {
                    NavigationBarItem(
                        selected = tab == MainTab.INVENTORY,
                        onClick = { tab = MainTab.INVENTORY },
                        icon = {
                            Icon(
                                painter = painterResource(R.drawable.ic_inventory),
                                contentDescription = null,
                            )
                        },
                        label = { Text(stringResource(R.string.nav_inventory)) },
                    )
                    NavigationBarItem(
                        selected = tab == MainTab.CELLAR,
                        onClick = { tab = MainTab.CELLAR },
                        icon = {
                            Icon(
                                painter = painterResource(R.drawable.ic_cellar),
                                contentDescription = null,
                            )
                        },
                        label = { Text(stringResource(R.string.nav_cellar)) },
                    )
                    NavigationBarItem(
                        selected = tab == MainTab.TASTINGS,
                        onClick = { tab = MainTab.TASTINGS },
                        icon = {
                            Icon(
                                painter = painterResource(R.drawable.ic_tasting),
                                contentDescription = null,
                            )
                        },
                        label = { Text(stringResource(R.string.nav_tastings)) },
                    )
                    NavigationBarItem(
                        selected = tab == MainTab.SETTINGS,
                        onClick = { tab = MainTab.SETTINGS },
                        icon = {
                            Icon(
                                painter = painterResource(R.drawable.ic_settings),
                                contentDescription = null,
                            )
                        },
                        label = { Text(stringResource(R.string.nav_settings)) },
                    )
                }
            }
        },
    ) { innerPadding ->
        Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            key(container.dataRevision) {
                if (stack.isEmpty()) {
                    when (tab) {
                        MainTab.INVENTORY -> InventoryScreen(container = container, nav = nav)
                        MainTab.CELLAR -> CellarScreen(container = container, nav = nav)
                        MainTab.TASTINGS -> TastingsScreen(container = container, nav = nav)
                        MainTab.SETTINGS -> SettingsScreen(container = container, nav = nav)
                    }
                } else {
                    when (val dest = stack.last()) {
                        is Dest.BottleDetail -> BottleDetailScreen(
                            container = container,
                            nav = nav,
                            bottleId = dest.bottleId,
                        )
                        is Dest.AddWizard -> AddWizardScreen(
                            container = container,
                            nav = nav,
                            presetBarcode = dest.barcode,
                            presetVintageId = dest.vintageId,
                            presetWineId = dest.wineId,
                            presetLookup = dest.lookup,
                        )
                        Dest.Scan -> ScanScreen(container = container, nav = nav)
                        is Dest.SlotPicker -> SlotPickerScreen(
                            container = container,
                            nav = nav,
                            bottleId = dest.bottleId,
                        )
                        is Dest.SwapPicker -> SwapPickerScreen(
                            container = container,
                            nav = nav,
                            bottleId = dest.bottleId,
                        )
                        Dest.Catalog -> CatalogScreen(
                            container = container,
                            nav = nav,
                            showProducers = catalogShowProducers,
                            onShowProducersChange = { catalogShowProducers = it },
                        )
                        is Dest.WineDetail -> WineDetailScreen(
                            container = container,
                            nav = nav,
                            wineId = dest.wineId,
                        )
                        is Dest.EditProducer -> EditProducerScreen(
                            container = container,
                            nav = nav,
                            producerId = dest.producerId,
                        )
                        is Dest.EditWine -> EditWineScreen(
                            container = container,
                            nav = nav,
                            wineId = dest.wineId,
                        )
                        is Dest.EditVintage -> EditVintageScreen(
                            container = container,
                            nav = nav,
                            vintageId = dest.vintageId,
                        )
                        is Dest.TastingDetail -> TastingDetailScreen(
                            container = container,
                            nav = nav,
                            tastingId = dest.tastingId,
                        )
                        is Dest.TastingEdit -> TastingEditScreen(
                            container = container,
                            nav = nav,
                            tastingId = dest.tastingId,
                            bottleId = dest.bottleId,
                        )
                    }
                }
            }
        }
    }
}
