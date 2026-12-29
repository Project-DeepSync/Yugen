// Adapted for Yugen from HuzaifaKhalid1311/DropSauce (GPL-3.0), scrobbling/discord/.
package org.koitharu.kotatsu.scrobbling.discord.data

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.ServiceInfo
import android.os.Binder
import android.os.IBinder
import android.os.Parcel
import android.os.Process
import android.os.RemoteException
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import org.koitharu.kotatsu.core.logs.breadcrumb
import org.koitharu.kotatsu.core.util.ext.printStackTraceDebug
import org.koitharu.kotatsu.parsers.util.runCatchingCancellable
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "Discord"
private const val DISCORD_PACKAGE = "com.discord"
private const val SERVICE = "com.discord.socialsdk.rpc.IDiscordRpcService"
private const val CONNECTION = "com.discord.socialsdk.rpc.IDiscordRpcConnection"
private const val CALLBACK = "com.discord.socialsdk.rpc.IDiscordRpcCallback"

// Each interface numbers its calls in order: openConnection; send, close; onMessage, onClosed
private const val FIRST_CALL = IBinder.FIRST_CALL_TRANSACTION
private const val SECOND_CALL = IBinder.FIRST_CALL_TRANSACTION + 1

private const val READY_TIMEOUT = 20_000L // the Discord app may have to start first

/**
 * Shows the status through the Discord app on this device, on the account it is signed in to, so
 * there is no sign-in or token here. Discord supports this through its Social SDK (1.10+), but that
 * adds megabytes, so this makes the SDK's calls to the Discord app itself. They aren't documented;
 * worked out by Morphe (MorpheApp/morphe-patches#5671) and rcdri (DropSauce#227).
 */
@Singleton
class DiscordAppClient @Inject constructor(
	@ApplicationContext private val context: Context,
) {

	private val mutex = Mutex()
	private var session: Session? = null
	private var owner: Any? = null
	private var isRefused = false

	enum class Status { CONNECTION, REJECTED, SENT, ACKNOWLEDGED }
	private val _status = MutableStateFlow<Status?>(null)

	/** The last attempt didn't get through, e.g. nobody is signed in to the Discord app. */
	val status: StateFlow<Status?> = _status.asStateFlow()

	/** False without a Discord app, or with one from before it could do this. */
	val isAvailable: Boolean
		get() = findServices().isNotEmpty()

	/** Whether the official app is there at all: 325 can't do this yet, 357 can. */
	val isInstalled: Boolean
		get() = runCatching { context.packageManager.getPackageInfo(DISCORD_PACKAGE, 0) }.isSuccess

	/**
	 * Shows [activity] until the same [owner] calls [clear] or another one takes over. Returns a job
	 * that ends when the Discord app drops the status, or null if it couldn't be shown.
	 */
	suspend fun setActivity(owner: Any, activity: JSONObject): Job? = mutex.withLock {
		if (this.owner !== owner) {
			this.owner = owner
			isRefused = false
		}
		// a new chapter cancels the update before it, which must not start a slow connection over
		withContext(NonCancellable) { connect() }
		currentCoroutineContext().ensureActive()
		session?.run {
			setActivity(activity)
			breadcrumb(TAG) { "Status sent to the Discord app" }
			lost
		}
	}

	suspend fun clear(owner: Any): Unit = mutex.withLock {
		if (this.owner === owner) {
			this.owner = null
			closeSession()
		}
	}


	private suspend fun connect() {
		if (session?.lost?.isActive == true || isRefused) return
		closeSession()
		val answers = findServices().map { service ->
			val newSession = Session(service.applicationInfo.uid)
			session = newSession
			val answer = runCatchingCancellable {
				withTimeoutOrNull(READY_TIMEOUT) { newSession.open(ComponentName(service.packageName, service.name)) }
			}.onFailure { it.printStackTraceDebug() }.getOrNull()
			breadcrumb(TAG) { "${service.packageName} answered: $answer" }
			if (answer == "READY") {
				_status.value = null
				return
			}
			closeSession()
			answer
		}
		_status.value = if ("ERROR" in answers) Status.REJECTED else Status.CONNECTION
		// asking again gets the same answer until the reader is reopened
		isRefused = answers.isNotEmpty() && answers.all { it == "ERROR" }
	}

	private fun closeSession() {
		session?.close()
		session = null
	}

	/** Only disclose reading activity to the official Discord package. */
	private fun findServices(): List<ServiceInfo> = context.packageManager
		.queryIntentServices(Intent(SERVICE).setPackage(DISCORD_PACKAGE), 0)
		.mapNotNull { info -> info.serviceInfo?.takeIf { it.exported && it.packageName == DISCORD_PACKAGE } }

	private inner class Session(private val discordUid: Int) : Binder(), ServiceConnection {

		private val service = CompletableDeferred<IBinder?>()
		private val answer = CompletableDeferred<String?>()
		private var connection: IBinder? = null
		@Volatile private var activityNonce: String? = null

		/** Ends when the connection does. */
		val lost = Job()

		/** Returns the Discord app's first event, READY or ERROR, or null if it went away. */
		suspend fun open(component: ComponentName): String? {
			// the service only answers an intent that carries its action
			if (!context.bindService(Intent(SERVICE).setComponent(component), this, Context.BIND_AUTO_CREATE)) {
				return null
			}
			connection = service.await()?.call(SERVICE, FIRST_CALL, { it.readStrongBinder() }) {
				writeLong(org.koitharu.kotatsu.BuildConfig.DISCORD_APP_ID.toLong())
				writeString("1") // RPC version
				writeStrongBinder(this@Session)
			} ?: return null
			return answer.await()
		}

		fun setActivity(activity: JSONObject?) {
			val args = JSONObject().put("pid", Process.myPid()).put("activity", activity ?: JSONObject.NULL)
			val nonce = UUID.randomUUID().toString()
			if (activity != null) {
				activityNonce = nonce
				_status.value = Status.SENT
			}
			val frame = JSONObject().put("cmd", "SET_ACTIVITY").put("args", args).put("nonce", nonce)
			connection?.call(CONNECTION, FIRST_CALL) { writeString(frame.toString()) }
		}

		fun close() {
			// the Discord app may already be gone
			runCatching {
				if (lost.isActive) setActivity(null)
				connection?.call(CONNECTION, SECOND_CALL)
			}.onFailure { it.printStackTraceDebug() }
			onLost()
			runCatching { context.unbindService(this) }
		}

		private fun onLost() {
			lost.complete()
			service.complete(null)
			answer.complete(null)
		}

		override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
			service.complete(binder)
		}

		override fun onServiceDisconnected(name: ComponentName?) = onLost()

		override fun onBindingDied(name: ComponentName?) = onLost()

		override fun onNullBinding(name: ComponentName?) = onLost()

		override fun getInterfaceDescriptor(): String = CALLBACK

		/** What the Discord app calls back on. */
		override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
			if (code != FIRST_CALL && code != SECOND_CALL) return super.onTransact(code, data, reply, flags)
			if (getCallingUid() != discordUid) throw SecurityException()
			data.enforceInterface(CALLBACK)
			if (code == FIRST_CALL) {
				val message = runCatching { JSONObject(data.readString().orEmpty()) }.getOrNull()
				val event = message?.optString("evt")
				val isUpdate = message != null && message.optString("nonce") == activityNonce
				if (org.koitharu.kotatsu.BuildConfig.DEBUG) {
					// Never log the payload, user identity or reading history.
					val status = when {
						event == "ERROR" -> "RPC rejected"
						event == "READY" -> "RPC ready"
						isUpdate && message?.optString("cmd") == "SET_ACTIVITY" -> "Activity acknowledged"
						else -> "RPC event"
					}
					android.util.Log.d("YugenRPC", status)
				}
				if (event == "ERROR" && (isUpdate || !answer.isCompleted)) {
					_status.value = Status.REJECTED
				} else if (isUpdate && message?.optString("cmd") == "SET_ACTIVITY") {
					_status.value = Status.ACKNOWLEDGED
				}
				if (event == "READY" || event == "ERROR") answer.complete(event)
			} else {
				breadcrumb(TAG) { "Discord app closed the connection" }
				onLost()
			}
			reply?.writeNoException()
			return true
		}
	}
}

private fun IBinder.call(interfaceName: String, code: Int, write: Parcel.() -> Unit = {}) =
	call(interfaceName, code, {}, write)

private fun <T> IBinder.call(interfaceName: String, code: Int, read: (Parcel) -> T, write: Parcel.() -> Unit): T {
	val data = Parcel.obtain()
	val reply = Parcel.obtain()
	try {
		data.writeInterfaceToken(interfaceName)
		data.write()
		if (!transact(code, data, reply, 0)) throw RemoteException()
		reply.readException()
		return read(reply)
	} finally {
		reply.recycle()
		data.recycle()
	}
}
