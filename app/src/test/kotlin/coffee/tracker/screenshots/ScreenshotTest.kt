package coffee.tracker.screenshots

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import coffee.tracker.AppContainer
import coffee.tracker.core.model.User
import coffee.tracker.kiosk.ExitKioskDialog
import coffee.tracker.ui.CoffeeTheme
import coffee.tracker.ui.WithCreditFooter
import coffee.tracker.ui.admin.AdminRoot
import coffee.tracker.ui.admin.SetupScreen
import coffee.tracker.ui.user.CoffeeScreen
import coffee.tracker.ui.user.PinScreen
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Renders every screen on a phone (portrait and landscape) and a tablet (landscape and portrait).
 * `./gradlew :app:recordRoborazziDebug` writes the PNGs to app/build/outputs/roborazzi/;
 * CI uploads them as the artifact "screenshots" for review.
 * Application = plain Application so CoffeeApp does not schedule WorkManager in tests.
 */
abstract class ScreenshotTest(private val device: String) {
    @get:Rule
    val compose = createComposeRule()

    private lateinit var container: AppContainer
    private lateinit var user: User

    @Before
    fun seed() = runBlocking {
        container = AppContainer(ApplicationProvider.getApplicationContext())
        val admin = container.adminService
        admin.setAdminPin("123456")
        admin.setPaypalMeUrl("https://paypal.me/kaffeekasse")
        listOf(
            "Cappuccino" to 50L, "Espresso" to 40L, "Kaffee" to 40L,
            "Espresso 2x" to 80L, "Kaffee 2x" to 80L,
        ).forEachIndexed { i, (name, price) -> admin.upsertProduct(null, name, price, true, i) }
        user = (admin.createUser("Julian", "1234") as coffee.tracker.core.admin.AdminResult.Ok).value
        admin.createUser("Anna Beispiel", "2345")
        // Inactive users are listed after all active ones (Nutzer and Guthaben tabs).
        val bernd = (admin.createUser("Bernd", "3456") as coffee.tracker.core.admin.AdminResult.Ok).value
        admin.setActive(bernd.id, false)
        admin.createUser("Zoe", "4567")
        container.bookingService.credit(user.id, 420, "5 € per PayPal")
        Unit
    }

    /** Room loads on a background thread; give it time before capturing. */
    private fun settle() = repeat(3) {
        Thread.sleep(200)
        compose.waitForIdle()
    }

    private fun shot(name: String, content: @Composable () -> Unit) {
        compose.setContent { CoffeeTheme { WithCreditFooter(content) } }
        settle()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/${device}_$name.png")
    }

    @Test fun setup() = shot("01_setup") { SetupScreen(container, onDone = {}) }

    @Test fun pin() = shot("02_pin") { PinScreen(container, onUser = {}, onAdmin = {}) }

    @Test fun coffee() = shot("03_coffee") { CoffeeScreen(container, user, onDone = {}) }

    @Test fun admin() {
        shot("04_admin_nutzer") { AdminRoot(container, onExit = {}) }
        for ((i, tab) in listOf("Guthaben", "Produkte", "Einstellungen", "Export", "Gerät").withIndex()) {
            compose.onNodeWithText(tab).performClick()
            settle()
            compose.onRoot().captureRoboImage("build/outputs/roborazzi/${device}_0${5 + i}_admin_$tab.png")
        }
    }

    @Test fun coffeeHistory() {
        compose.setContent { CoffeeTheme { WithCreditFooter { CoffeeScreen(container, user, onDone = {}) } } }
        settle()
        compose.onNodeWithText("Verlauf").performClick()
        settle()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/${device}_11_coffee_verlauf.png")
    }

    @Test fun coffeeBooked() {
        compose.setContent { CoffeeTheme { WithCreditFooter { CoffeeScreen(container, user, onDone = {}) } } }
        settle()
        compose.onNodeWithText("Cappuccino").performClick()
        settle()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/${device}_13_coffee_gebucht.png")
    }

    /** 20 products, most without pictogram: tiles stay at least 80 dp high and the tile area scrolls. */
    @Test fun coffeeManyProducts() {
        runBlocking {
            listOf("Heiße Schokolade", "Chai Latte", "Wasser", "Tee", "Latte Macchiato", "Kakao", "Milch", "Matcha",
                "Eistee", "Saft", "Limo", "Cola", "Mate", "Flat White", "Ristretto")
                .forEachIndexed { i, name -> container.adminService.upsertProduct(null, name, 20L + 10 * i, true, 5 + i) }
        }
        shot("14_coffee_viele_produkte") { CoffeeScreen(container, user, onDone = {}) }
    }

    /** Launcher icon foreground on its background colour, as a launcher would show it (square crop). */
    @Test fun appIcon() = shot("12_app_icon") {
        androidx.compose.foundation.layout.Box(
            androidx.compose.ui.Modifier.size(216.dp).background(androidx.compose.ui.graphics.Color(0xFF003963)),
        ) {
            androidx.compose.foundation.Image(
                androidx.compose.ui.res.painterResource(coffee.tracker.R.drawable.ic_launcher_foreground),
                contentDescription = null,
                modifier = androidx.compose.ui.Modifier.fillMaxSize(),
            )
        }
    }

    @Test fun exitDialog() = shot("10_kiosk_verlassen") { ExitKioskDialog(container, onExit = {}, onDismiss = {}) }
}

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = Application::class, qualifiers = RobolectricDeviceQualifiers.Pixel5)
class PhoneScreenshotTest : ScreenshotTest("phone")

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = Application::class, qualifiers = RobolectricDeviceQualifiers.MediumTablet)
class TabletScreenshotTest : ScreenshotTest("tablet")

/** Pixel 5 turned sideways (851x393dp): the PIN keypad keys must stay round. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = Application::class, qualifiers = "w851dp-h393dp-normal-long-notround-land-xxhdpi")
class PhoneLandscapeScreenshotTest : ScreenshotTest("phone_land")

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = Application::class, qualifiers = "w800dp-h1280dp-large-notlong-notround-port-xhdpi")
class TabletPortraitScreenshotTest : ScreenshotTest("tablet_port")
