package com.icarus.snip

import android.app.Service
import android.content.Intent
import android.os.IBinder

class SnipService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null
}
