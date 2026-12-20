package studio.facta.chin

import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable

// Onboarding (designs A1–A6), shown as Page.Welcome. Placeholder until it is built; it ends with
// LocalNav.current.reset(Page.Settings).
@Composable
fun Onboarding() {
    val nav = LocalNav.current
    Screen("Give your Pixel a chin") {
        item { Button({ nav.reset(Page.Settings) }) { Text("Get started") } }
    }
}
