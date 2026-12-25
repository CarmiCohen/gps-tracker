package com.jd.core.ui

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build

/**
 * The flag [registerSystemReceiver] registers with on [sdkInt], or null for a registration without one
 * (ISSUE-DEC25.8-O320).
 */
internal fun systemReceiverFlag(sdkInt: Int): Int? =
    if (sdkInt >= Build.VERSION_CODES.TIRAMISU) Context.RECEIVER_NOT_EXPORTED else null

/**
 * Registers [receiver] for protected system broadcasts only, and returns the sticky one if any (ISSUE-DEC25.8-O320).
 * Android 13+ delivers them to an unexported receiver. Below 13, ContextCompat's unexported flag makes the receiver
 * require the app's own permission from the sender, which the phone process lacks: its SIM_STATE_CHANGED is dropped.
 * There the receiver is registered without a flag, which is safe as only the system may send a protected broadcast.
 */
@SuppressLint("UnspecifiedRegisterReceiverFlag")
fun registerSystemReceiver(context: Context, receiver: BroadcastReceiver, filter: IntentFilter): Intent? {
    val flag = systemReceiverFlag(Build.VERSION.SDK_INT)
    return if (flag == null) context.registerReceiver(receiver, filter) else context.registerReceiver(receiver, filter, flag)
}
