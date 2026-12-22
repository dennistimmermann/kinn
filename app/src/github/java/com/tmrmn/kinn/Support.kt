@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.tmrmn.kinn

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ListItemShapes
import androidx.compose.runtime.Composable

// Nothing to settle without Play Billing.
fun settle(c:Context) {}

// GitHub build: the Settings row links to Ko-fi.
@Composable
fun Support(shapes:ListItemShapes) {
    val c = context()
    Item(shapes,R.drawable.ic_coffee,string(R.string.coffee),string(R.string.coffee_summary),{ c.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse("https://ko-fi.com/tmrmn"))) },Out)
}
