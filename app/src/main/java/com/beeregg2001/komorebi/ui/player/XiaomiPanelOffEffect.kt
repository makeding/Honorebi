package com.beeregg2001.komorebi.ui.player

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Build
import android.os.IBinder
import android.os.Parcel
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalContext

private const val TAG = "XiaomiPanelOff"
private const val RENDER_PACKAGE = "com.mediatek.extservice"
private const val RENDER_SERVICE = "com.mediatek.extservice.RenderService"
private const val RENDER_DESCRIPTOR = "com.mediatek.extservice.IRenderService"
private const val SET_PANEL_POWER = 0x67

internal fun hasXiaomiPanelService(context: Context): Boolean {
    val intent = Intent("RenderService.remote").setComponent(ComponentName(RENDER_PACKAGE, RENDER_SERVICE))
    return Build.MANUFACTURER.equals("Xiaomi", ignoreCase = true) &&
        context.packageManager.resolveService(intent, 0)?.serviceInfo?.exported == true
}

/** Keep the ordinary black overlay as the interaction and unsupported-device surface. */
@Composable
internal fun XiaomiPanelOffEffect() {
    val context = LocalContext.current.applicationContext
    DisposableEffect(context) {
        val intent = Intent("RenderService.remote").setComponent(
            ComponentName(RENDER_PACKAGE, RENDER_SERVICE),
        )
        var panelOff = false
        var panelService: IBinder? = null
        val connection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName, service: IBinder) {
                try {
                    if (service.interfaceDescriptor == RENDER_DESCRIPTOR) {
                        panelOff = setPanelPower(service, false)
                        panelService = service
                    }
                } catch (error: Exception) {
                    Log.w(TAG, "Cannot turn panel off", error)
                }
            }

            override fun onServiceDisconnected(name: ComponentName) {
                panelService = null
            }
        }
        val bound = try {
            hasXiaomiPanelService(context) && context.bindService(intent, connection, Context.BIND_AUTO_CREATE)
        } catch (error: SecurityException) {
            Log.w(TAG, "Cannot bind panel service", error)
            false
        }
        onDispose {
            if (bound) {
                if (panelOff) {
                    try {
                        panelService?.let { setPanelPower(it, true) }
                    } catch (error: Exception) {
                        Log.w(TAG, "Cannot turn panel on", error)
                    }
                }
                context.unbindService(connection)
            }
        }
    }
}

private fun setPanelPower(service: IBinder, on: Boolean): Boolean {
    val data = Parcel.obtain()
    val reply = Parcel.obtain()
    try {
        data.writeInterfaceToken(RENDER_DESCRIPTOR)
        data.writeInt(if (on) 1 else 0)
        if (!service.transact(SET_PANEL_POWER, data, reply, 0)) return false
        reply.readException()
        return reply.readInt() != 0 && reply.readInt() == 0
    } finally {
        reply.recycle()
        data.recycle()
    }
}
