package app.amend.wear

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.lifecycleScope
import androidx.wear.compose.navigation.SwipeDismissableNavHost
import androidx.wear.compose.navigation.composable
import androidx.wear.compose.navigation.rememberSwipeDismissableNavController
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // what an older, unlinked version cached is dropped; a linked watch opens with its last state
        if (WatchPairing.load(this)) WatchStore.load(this) else WatchStore.clear(this)
        setContent { AmendWatch() }
    }

    override fun onResume() {
        super.onResume()
        if (WatchPairing.load(this)) lifecycleScope.launch {
            runCatching { WatchStore.fetch(this@MainActivity) }
            runCatching { PhoneLink.refresh(this@MainActivity) }
        }
    }
}

@Composable
internal fun AmendWatch() {
    val nav = rememberSwipeDismissableNavController()
    val state by WatchStore.state.collectAsState()
    val linked by WatchPairing.linked.collectAsState()
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    AmendWatchTheme {
        if (linked == false) {
            PairScreen()
            return@AmendWatchTheme
        }
        SwipeDismissableNavHost(navController = nav, startDestination = "home") {
            composable("home") {
                HomeScreen(
                    state = state,
                    onForest = { nav.navigate("forest") },
                    onSteps = { nav.navigate("steps") },
                    onChats = { nav.navigate("chats") },
                    onOpenChat = { nav.navigate("chat/$it") },
                    onUnlink = { scope.launch { PhoneLink.unlink(context) } },
                )
            }
            composable("forest") { ForestScreen(state) }
            composable("steps") { StepsScreen(state) }
            composable("chats") { ChatListScreen(state, onOpen = { nav.navigate("chat/$it") }) }
            composable("chat/{peer}") { entry -> ThreadScreen(state, entry.arguments?.getString("peer").orEmpty()) }
        }
    }
}
