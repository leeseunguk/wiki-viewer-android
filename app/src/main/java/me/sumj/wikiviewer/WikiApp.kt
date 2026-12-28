package me.sumj.wikiviewer

import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.runtime.Composable
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import me.sumj.wikiviewer.ui.*

@Composable
fun WikiApp(model: WikiViewModel = viewModel()) {
    val nav = rememberNavController()
    val backDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
    val open: (String) -> Unit = { path -> nav.navigate(wikiRoute(path)) }
    val tree: () -> Unit = { nav.navigate("tree") { launchSingleTop = true } }
    NavHost(nav, startDestination = if (model.settings.hasToken()) "browser" else "settings") {
        composable("settings") {
            SettingsScreen(model, onBack = { backDispatcher?.onBackPressed() }) {
                nav.navigate("browser") { popUpTo(nav.graph.id) { inclusive = true }; launchSingleTop = true }
            }
        }
        composable("browser") {
            BrowserScreen(model, open, { nav.navigate("search") }, { nav.navigate("settings") },
                { nav.navigate("recent") }, tree)
        }
        composable("search") { SearchScreen(model, { nav.popBackStack() }, open) }
        composable("recent") { RecentDocumentsScreen(model, { nav.popBackStack() }, open) }
        composable("tree") { FolderTreeScreen(model, { nav.popBackStack() }, open) }
        composable("note/{path}", arguments = listOf(navArgument("path") { type = NavType.StringType })) { entry ->
            NoteScreen(entry.arguments?.getString("path").orEmpty(), model, { nav.popBackStack() }, open, tree)
        }
        composable("image/{path}", arguments = listOf(navArgument("path") { type = NavType.StringType })) { entry ->
            ImageScreen(entry.arguments?.getString("path").orEmpty(), model) { nav.popBackStack() }
        }
    }
}
