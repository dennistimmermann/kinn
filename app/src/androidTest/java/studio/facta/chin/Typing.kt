package studio.facta.chin

import android.app.Activity
import android.os.Bundle
import android.widget.EditText

// A focused text field, so the probe can open the keyboard.
class Typing: Activity() {
    override fun onCreate(state:Bundle?) {
        super.onCreate(state)
        setContentView(EditText(this).apply { requestFocus() })
    }
}
