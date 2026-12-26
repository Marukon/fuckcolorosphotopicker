package io.github.marukon.fuckcolorosphotopicker

import android.app.Application
import android.os.Handler
import android.os.Looper
import io.github.libxposed.service.XposedService
import io.github.libxposed.service.XposedServiceHelper
import java.util.concurrent.CopyOnWriteArraySet

class PickerApp : Application() {

    override fun onCreate() {
        super.onCreate()
        registerServiceListener()
    }

    companion object {
        private val mainHandler = Handler(Looper.getMainLooper())
        private val listeners = CopyOnWriteArraySet<(XposedService?) -> Unit>()

        @Volatile
        private var currentService: XposedService? = null

        @Volatile
        private var listenerRegistered = false

        fun getService(): XposedService? = currentService

        fun isServiceConnected(): Boolean = currentService != null

        fun registerServiceListener() {
            if (listenerRegistered) return
            listenerRegistered = true
            try {
                XposedServiceHelper.registerListener(object : XposedServiceHelper.OnServiceListener {
                    override fun onServiceBind(service: XposedService) {
                        currentService = service
                        dispatch(service)
                    }

                    override fun onServiceDied(service: XposedService) {
                        if (currentService === service) {
                            currentService = null
                            dispatch(null)
                        }
                    }
                })
            } catch (_: Throwable) {
                listenerRegistered = false
            }
        }

        fun addServiceObserver(observer: (XposedService?) -> Unit) {
            listeners.add(observer)
            observer(currentService)
        }

        fun removeServiceObserver(observer: (XposedService?) -> Unit) {
            listeners.remove(observer)
        }

        private fun dispatch(service: XposedService?) {
            mainHandler.post {
                for (observer in listeners) {
                    observer(service)
                }
            }
        }
    }
}
