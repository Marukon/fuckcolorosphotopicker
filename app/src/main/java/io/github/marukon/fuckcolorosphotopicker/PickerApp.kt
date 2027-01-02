package io.github.marukon.fuckcolorosphotopicker

import android.app.Application
import android.content.Context
import android.os.Handler
import android.os.Looper
import io.github.libxposed.service.XposedService
import io.github.libxposed.service.XposedServiceHelper
import io.github.marukon.fuckcolorosphotopicker.data.ConfigSyncRepository
import io.github.marukon.fuckcolorosphotopicker.data.SharedPreferencesLocalConfigStore
import io.github.marukon.fuckcolorosphotopicker.data.XposedRemoteConfigStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import java.util.concurrent.CopyOnWriteArraySet

class PickerApp : Application() {

    override fun onCreate() {
        super.onCreate()
        getConfigRepository(this)
        registerServiceListener()
    }

    companion object {
        private val mainHandler = Handler(Looper.getMainLooper())
        private val listeners = CopyOnWriteArraySet<(XposedService?) -> Unit>()
        private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        @Volatile
        private var currentService: XposedService? = null

        @Volatile
        private var listenerRegistered = false

        @Volatile
        private var configRepository: ConfigSyncRepository? = null

        fun getConfigRepository(context: Context): ConfigSyncRepository {
            configRepository?.let { return it }
            return synchronized(this) {
                configRepository ?: ConfigSyncRepository(
                    localStore = SharedPreferencesLocalConfigStore(context.applicationContext),
                    remoteStore = XposedRemoteConfigStore { currentService },
                    ioDispatcher = Dispatchers.IO,
                    scope = appScope
                ).also { configRepository = it }
            }
        }

        fun getService(): XposedService? = currentService

        fun isServiceConnected(): Boolean = currentService != null

        fun registerServiceListener() {
            if (listenerRegistered) return
            listenerRegistered = true
            try {
                XposedServiceHelper.registerListener(object : XposedServiceHelper.OnServiceListener {
                    override fun onServiceBind(service: XposedService) {
                        currentService = service
                        configRepository?.syncNow()
                        dispatch(service)
                    }

                    override fun onServiceDied(service: XposedService) {
                        if (currentService === service) {
                            currentService = null
                            configRepository?.syncNow()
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
