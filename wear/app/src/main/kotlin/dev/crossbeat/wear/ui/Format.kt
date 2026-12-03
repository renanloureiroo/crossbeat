package dev.crossbeat.wear.ui

import android.content.Context
import android.text.format.DateFormat
import java.util.Date

/** HH:mm in the user's 12/24 h preference. */
fun formatTime(context: Context, epochMs: Long): String = DateFormat.getTimeFormat(context).format(Date(epochMs))
