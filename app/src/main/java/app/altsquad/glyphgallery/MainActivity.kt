package app.altsquad.glyphgallery

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddCircle
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PersonOutline
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import app.altsquad.glyphgallery.ui.screens.CreateScreen
import app.altsquad.glyphgallery.ui.screens.AuthorProfileDialog
import app.altsquad.glyphgallery.ui.screens.DesignDetailSheet
import app.altsquad.glyphgallery.ui.screens.ExploreScreen
import app.altsquad.glyphgallery.ui.screens.MatrixScreen
import app.altsquad.glyphgallery.ui.screens.ProfileScreen
import app.altsquad.glyphgallery.ui.theme.GlyphGalleryTheme
import app.altsquad.glyphgallery.viewmodel.GlyphViewModel
import app.altsquad.glyphgallery.viewmodel.MainTab

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        app.altsquad.glyphgallery.hardware.GlyphBackgroundService.start(this)
        setContent {
            val vm: GlyphViewModel = viewModel()
            val state by vm.uiState.collectAsState()

            GlyphGalleryTheme(
                themeMode = state.settings.themeMode,
                dynamicColors = state.settings.dynamicColors,
                amoledDark = state.settings.amoledDark,
                useNdotFont = state.settings.useNdotFont,
                useNothingSwitches = state.settings.useNothingSwitches
            ) {
                GlyphGalleryRoot(state = state, vm = vm)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun GlyphGalleryRoot(
    state: app.altsquad.glyphgallery.viewmodel.GlyphUiState,
    vm: GlyphViewModel
) {
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(state.toastMessage) {
        val msg = state.toastMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        vm.clearToast()
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            NavigationBar {
                MainTab.entries.forEach { tab ->
                    val selected = state.activeTab == tab
                    val icon = when (tab) {
                        MainTab.EXPLORE -> Icons.Rounded.Explore
                        MainTab.MATRIX -> Icons.Rounded.GridView
                        MainTab.CREATE -> if (selected) Icons.Rounded.AddCircle else Icons.Rounded.AddCircleOutline
                        MainTab.PROFILE -> if (selected) Icons.Rounded.Person else Icons.Rounded.PersonOutline
                    }
                    NavigationBarItem(
                        selected = selected,
                        onClick = { vm.selectTab(tab) },
                        icon = { Icon(icon, contentDescription = tab.label) },
                        label = { Text(tab.label) }
                    )
                }
            }
        }
    ) { innerPadding ->
        if (state.isLoading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                LoadingIndicator()
            }
        } else {
            Crossfade(targetState = state.activeTab, label = "mainTab") { tab ->
                when (tab) {
                    MainTab.EXPLORE -> ExploreScreen(state, vm, innerPadding)
                    MainTab.MATRIX -> MatrixScreen(state, vm, innerPadding)
                    MainTab.CREATE -> CreateScreen(state, vm, innerPadding)
                    MainTab.PROFILE -> ProfileScreen(state, vm, innerPadding)
                }
            }
        }
    }

    val detail = state.findDesign(state.detailDesignId)
    if (detail != null) {
        DesignDetailSheet(
            design = detail,
            state = state,
            vm = vm,
            onDismiss = { vm.openDetail(null) }
        )
    }
    val selectedAuthor = state.selectedAuthor
    if (selectedAuthor != null) {
        AuthorProfileDialog(
            author = selectedAuthor,
            state = state,
            vm = vm,
            onDismiss = { vm.openAuthor(null) }
        )
    }
}
