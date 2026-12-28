package io.github.burnout293.launcher.ui

import androidx.compose.foundation.Indication
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role

@Composable
fun Modifier.pressable(label: String, onClick: () -> Unit, onLongClick: (() -> Unit)?, touches: MutableInteractionSource? = null, shown: Indication? = LocalIndication.current): Modifier =
    combinedClickable(touches, shown, onClickLabel = label, role = Role.Button, onLongClick = onLongClick, onClick = onClick)
