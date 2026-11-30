package com.accessibilitygiver

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import rikka.shizuku.Shizuku
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

enum class ShizukuStatus {
    /** Shizuku app not installed or its service isn't started. */
    NOT_RUNNING,
    /** Running, but we haven't been allowed yet. */
    NEEDS_PERMISSION,
    /** User chose "Deny" permanently; must allow from inside the Shizuku app. */
    DENIED,
    /** Shizuku older than v11. */
    OUTDATED,
    READY,
}

class ShizukuManager(private val context: Context) {

    private val _status = MutableStateFlow(computeStatus())
    val status: StateFlow<ShizukuStatus> = _status.asStateFlow()
    val isReady: Boolean get() = _status.value == ShizukuStatus.READY

    private var service: IUserService? = null
    private var connection: ServiceConnection? = null
    private val bindLock = Mutex()

    private val serviceArgs by lazy {
        Shizuku.UserServiceArgs(ComponentName(context.packageName, UserService::class.java.name))
            .daemon(false)
            .processNameSuffix("giver")
            .debuggable(BuildConfig.DEBUG)
            .version(BuildConfig.VERSION_CODE)
    }

    private val onBinderReceived = Shizuku.OnBinderReceivedListener { refresh() }
    private val onBinderDead = Shizuku.OnBinderDeadListener {
        service = null
        refresh()
    }
    private val onPermissionResult = Shizuku.OnRequestPermissionResultListener { code, _ ->
        if (code == REQUEST_CODE) refresh()
    }

    init {
        Shizuku.addBinderReceivedListenerSticky(onBinderReceived)
        Shizuku.addBinderDeadListener(onBinderDead)
        Shizuku.addRequestPermissionResultListener(onPermissionResult)
    }

    fun refresh() {
        _status.value = computeStatus()
    }

    private fun computeStatus(): ShizukuStatus = try {
        when {
            !Shizuku.pingBinder() -> ShizukuStatus.NOT_RUNNING
            Shizuku.isPreV11() -> ShizukuStatus.OUTDATED
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED -> ShizukuStatus.READY
            Shizuku.shouldShowRequestPermissionRationale() -> ShizukuStatus.DENIED
            else -> ShizukuStatus.NEEDS_PERMISSION
        }
    } catch (e: Throwable) {
        ShizukuStatus.NOT_RUNNING
    }

    /** Shows Shizuku's "Allow Accessibility Giver?" dialog. */
    fun requestPermission() {
        refresh()
        if (_status.value == ShizukuStatus.NEEDS_PERMISSION) {
            runCatching { Shizuku.requestPermission(REQUEST_CODE) }
        }
    }

    /** Binds (once) to [UserService] running with shell/root privileges. */
    suspend fun service(): IUserService {
        return bindLock.withLock {
            service?.takeIf { it.asBinder().pingBinder() }?.let { return it }
            refresh()
            check(isReady) { "Shizuku isn't running or hasn't allowed this app" }
            withTimeout(15_000) { bind() }
        }
    }

    private suspend fun bind(): IUserService =
            suspendCancellableCoroutine<IUserService> { cont ->
                val conn = object : ServiceConnection {
                    override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
                        if (binder != null && binder.pingBinder()) {
                            val s = IUserService.Stub.asInterface(binder)
                            service = s
                            if (cont.isActive) cont.resume(s)
                        } else if (cont.isActive) {
                            cont.resumeWithException(IllegalStateException("Shizuku service returned no binder"))
                        }
                    }

                    override fun onServiceDisconnected(name: ComponentName?) {
                        service = null
                    }
                }
                connection = conn
                try {
                    Shizuku.bindUserService(serviceArgs, conn)
                } catch (e: Throwable) {
                    if (cont.isActive) cont.resumeWithException(e)
                }
            }

    fun release() {
        Shizuku.removeBinderReceivedListener(onBinderReceived)
        Shizuku.removeBinderDeadListener(onBinderDead)
        Shizuku.removeRequestPermissionResultListener(onPermissionResult)
        connection?.let { conn ->
            runCatching { if (Shizuku.pingBinder()) Shizuku.unbindUserService(serviceArgs, conn, true) }
        }
        connection = null
        service = null
    }

    companion object {
        const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"
        private const val REQUEST_CODE = 4242
    }
}
