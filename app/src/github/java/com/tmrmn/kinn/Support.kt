@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.tmrmn.kinn

import android.content.Context
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ListItemShapes
import androidx.compose.runtime.Composable

// No store to rate Kinn in.
val Rate:(@Composable (ListItemShapes)->Unit)? = null

// Nothing to settle without Play Billing.
fun settle(c:Context) {}

// GitHub build: the Settings row links to Ko-fi.
@Composable
fun Support(shapes:ListItemShapes) {
    val c = context()
    Item(shapes,R.drawable.ic_coffee,string(R.string.coffee),string(R.string.coffee_summary),{ c.browse("https://ko-fi.com/tmrmn") },Out)
}
