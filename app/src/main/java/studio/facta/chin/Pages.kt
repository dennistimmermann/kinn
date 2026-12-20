package studio.facta.chin

import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Composable

// Sub-pages opened from Settings: A8 Apps, A9 Radius, A11 Margins, and A12–A14 as one page per permission Step.
// Apps, Radius, Margins and PermissionPage are placeholders until they are built; each is a Screen, so back works
// through LocalNav.

@Composable
fun AppsPage() = Screen("Hide in selected apps") {}

@Composable
fun RadiusPage() = Screen("Corner radius") {}

@Composable
fun MarginsPage() = Screen("Side margins") {}

@Composable
fun PermissionPage(step:Step) = Screen(permissions.getValue(step).title) {
    item { Uses(step) }
}

@Composable
fun PressPage() {
    val prefs = context().prefs
    val direct = prefs.getBoolean("direct",false)
    val choose = { v:Boolean -> prefs.edit().putBoolean("direct",v).apply() }
    Screen("When you press a button") {
        item {
            Section(null,
                { RadioItem(it,presses[0],!direct) { choose(false) } },
                { RadioItem(it,presses[1],direct) { choose(true) } },
            )
        }
        item { Note("Straight to Android: everything Android’s buttons do works, like holding Home for Circle to Search without window list access. Chin shows no press.") }
    }
}

@Composable
fun AboutPage() {
    val c = context()
    Screen("About") {
        item {
            Section(null,
                { Item(it,R.drawable.ic_info,c.version) },
                { Item(it,R.drawable.ic_coffee,"Chin is free — buy me a coffee",onClick={
                    c.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse("https://ko-fi.com/tmrmn")))
                }) },
            )
        }
    }
}
