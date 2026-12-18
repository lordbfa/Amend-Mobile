package app.amend.wear

import androidx.compose.runtime.Composable
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Renders the real watch screens (454 x 454, 1:1) for the Google Play Wear OS listing.
 * Run: ./gradlew :wear:recordRoborazziDebug  → wear/screenshots/
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = RobolectricDeviceQualifiers.WearOSLargeRound)
class StoreScreenshots {
    private val now = 1_765_000_000L

    private val sample = WatchState(
        chats = listOf(
            WatchChat(
                "a", "Nadia", 2, "Planting one more this weekend 🌱", false, now,
                listOf(
                    WatchMessage("1", false, "Did you see my forest? 12 trees!", now - 300),
                    WatchMessage("2", true, "Amazing! I'm at 9 🌳", now - 240),
                    WatchMessage("3", false, "Planting one more this weekend 🌱", now - 60),
                ),
            ),
            WatchChat("b", "Rafi", 0, "On my way", true, now - 900, null),
            WatchChat("c", "Mum", 1, "Call me when you're home 💚", false, now - 3600, null),
            WatchChat("d", "Eco club", 0, "Beach clean-up on Sunday", false, now - 7200, null),
        ),
        trees = 9, points = 968, growing = 68, perTree = 100, streak = 6,
        seeds = listOf("00a73e", "08a73e", "09a73e", "02a73e", "0aa73e", "05a73e", "0ca73e", "06a73e"), growSeed = "11a73e",
        stepsToday = 6_240, stepsGoal = 8_000, km = 4.6, stepsEnabled = true,
    )

    private fun shot(name: String, content: @Composable () -> Unit) =
        captureRoboImage("screenshots/$name.png") { AmendWatchTheme { content() } }

    @Test fun home() = shot("1_home") { HomeScreen(sample, {}, {}, {}, {}) }

    @Test fun forest() = shot("2_forest") { ForestScreen(sample) }

    @Test fun steps() = shot("3_steps") { StepsScreen(sample) }

    @Test fun chats() = shot("4_chats") { ChatListScreen(sample) {} }

    @Test fun thread() = shot("5_thread") { ThreadScreen(sample, "a") }

    @Test fun link() = shot("0_link") {
        PairScreen(WatchPairing.qrBitmap("amend-watch:1:4f2a9c1e:Q2xhdWRlLWRvZXMtbm90LWtlZXAta2V5cy1oZXJlLW9r", 480))
    }
}
