package com.tmrmn.kinn

import org.junit.Assert.assertEquals
import org.junit.Test

// taskId() on AccessibilityWindowInfo.toString() as Android 17 prints it.
class TaskTest {
    private fun window(title:String, task:String) =
        "AccessibilityWindowInfo[title=$title, displayId=0, id=12, taskId=$task, type=TYPE_APPLICATION, layer=3, bounds=Rect(0, 0 - 1280, 2856)]"

    @Test fun reads() = assertEquals(497,taskId(window("Calculator","497")))
    @Test fun none() = assertEquals(-1,taskId(window("Status bar","-1")))
    @Test fun missing() = assertEquals(-1,taskId("AccessibilityWindowInfo[title=Calculator, id=12]"))
    // A title can't pass for the field: it comes first.
    @Test fun title() = assertEquals(497,taskId(window("x, taskId=5, y","497")))
}
