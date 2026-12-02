package dev.metzook.teleprompter

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import dev.metzook.teleprompter.asr.ModelDownloads
import dev.metzook.teleprompter.settings.SettingsRepository
import dev.metzook.teleprompter.ui.edit.EditScreen
import dev.metzook.teleprompter.ui.importing.ImportedScriptsEffect
import dev.metzook.teleprompter.ui.library.LibraryScreen
import dev.metzook.teleprompter.ui.onboarding.OnboardingScreen
import dev.metzook.teleprompter.ui.onboarding.SetupExit
import dev.metzook.teleprompter.ui.prompter.PrompterScreen
import dev.metzook.teleprompter.ui.settings.SettingsScreen
import dev.metzook.teleprompter.ui.theme.TeleprompterTheme
import dev.metzook.teleprompter.vault.DemoScripts
import dev.metzook.teleprompter.vault.ScriptRepository
import dev.metzook.teleprompter.vault.ScriptStore
import dev.metzook.teleprompter.vault.VaultStore
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

@Composable
fun TeleprompterApp() {
    val context = LocalContext.current.applicationContext
    val repo = remember {
        ScriptRepository(
            local = ScriptStore(File(context.filesDir, "scripts")),
            vault = VaultStore(context),
        )
    }
    val settingsRepo = remember { SettingsRepository(context) }
    val downloads = remember { ModelDownloads.get(context) }
    val nav = rememberNavController()

    // First run opens setup. Installs that predate it (a model, a vault or a
    // script of their own) are marked done without being shown it.
    val start by produceState<String?>(null) {
        val s = settingsRepo.settings.first()
        val existing = !s.setupDone && withContext(Dispatchers.IO) {
            downloads.manager.installedIds().isNotEmpty() ||
                s.vaultUri != null ||
                repo.local.list().any { it.id !in DEMO_FILES }
        }
        if (existing) settingsRepo.setSetupDone(true)
        value = if (s.setupDone || existing) "library" else "onboarding?first=true"
    }
    val startRoute = start

    // Leaving setup lands on the library, then optionally on [next] above it.
    fun leaveSetup(next: String?) {
        if (!nav.popBackStack("library", inclusive = false)) {
            nav.navigate("library") { popUpTo(nav.graph.id) { inclusive = true } }
        }
        next?.let { nav.navigate(it) }
    }

    TeleprompterTheme {
        if (startRoute == null) {
            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background))
            return@TeleprompterTheme
        }
        NavHost(navController = nav, startDestination = startRoute) {
            composable(
                route = "onboarding?first={first}",
                arguments = listOf(
                    navArgument("first") {
                        type = NavType.BoolType
                        defaultValue = false
                    },
                ),
            ) { entry ->
                val firstRun = entry.arguments?.getBoolean("first") == true
                OnboardingScreen(
                    settingsRepo = settingsRepo,
                    downloads = downloads,
                    store = repo.local,
                    firstRun = firstRun,
                    onOpenScript = { file -> nav.navigate("prompter/${Uri.encode(repo.localId(file))}") },
                    onExit = { exit ->
                        when {
                            exit == SetupExit.NewScript -> leaveSetup("edit")
                            exit == SetupExit.Close && !firstRun -> nav.popBackStack()
                            else -> leaveSetup(null)
                        }
                    },
                )
            }
            composable("library") {
                LibraryScreen(
                    repo = repo,
                    settingsRepo = settingsRepo,
                    onOpen = { id -> nav.navigate("prompter/${Uri.encode(id)}") },
                    onEditLocal = { name ->
                        nav.navigate(if (name == null) "edit" else "edit?id=${Uri.encode(name)}")
                    },
                    onSettings = { nav.navigate("settings") },
                )
            }
            composable(
                route = "edit?id={id}",
                arguments = listOf(
                    navArgument("id") {
                        type = NavType.StringType
                        nullable = true
                        defaultValue = null
                    },
                ),
            ) { entry ->
                EditScreen(
                    store = repo.local,
                    scriptId = entry.arguments?.getString("id"),
                    onDone = { nav.popBackStack() },
                )
            }
            composable("prompter/{id}") { entry ->
                PrompterScreen(
                    repo = repo,
                    settingsRepo = settingsRepo,
                    downloads = downloads,
                    scriptId = entry.arguments?.getString("id").orEmpty(),
                    onExit = { nav.popBackStack() },
                )
            }
            composable("settings") {
                SettingsScreen(
                    settingsRepo = settingsRepo,
                    downloads = downloads,
                    onSetupGuide = { nav.navigate("onboarding") },
                    onBack = { nav.popBackStack() },
                )
            }
        }
        // Pasted, shared or picked: an import ends setup and opens in the prompter.
        ImportedScriptsEffect { file ->
            settingsRepo.setSetupDone(true)
            leaveSetup("prompter/${Uri.encode(repo.localId(file))}")
        }
    }
}

private val DEMO_FILES = setOf(DemoScripts.fileName("en"), DemoScripts.fileName("fr"))
