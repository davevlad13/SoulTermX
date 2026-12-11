package com.soultechnologies.soultermx.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * One shape for every page that has nothing to show yet: what the page is for, and the one thing
 * that fills it. A blank list under a title reads as a broken app, and on a phone held one-handed
 * there is no room for a paragraph that explains nothing he can act on.
 */
@Composable
fun EmptyState(
    title: String,
    body: String,
    action: String = "",
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth().background(Panel, RoundedCornerShape(14.dp)).padding(14.dp)) {
        Text(title, color = Mint, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        Spacer(Modifier.height(6.dp))
        Text(body, color = Dim, fontSize = 12.sp, lineHeight = 19.sp)
        if (action.isNotBlank() && onAction != null) {
            TextButton(onClick = onAction) { Text(action, color = Amber, fontSize = 12.sp) }
        }
    }
}
