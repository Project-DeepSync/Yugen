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
import android.os.SystemClock
import kotlinx.coroutines.delay
import kotlinx.coroutines.job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import org.koitharu.kotatsu.core.logs.breadcrumb
import org.koitharu.kotatsu.core.util.ext.printStackTraceDebug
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
	private val settings: org.koitharu.kotatsu.core.prefs.AppSettings,
) {

	private val mutex = Mutex()
	private var session: Session? = null
	private var owner: Any? = null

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

	private val recovery = RpcRecovery()
	private var worker: Job? = null
	private val _events = MutableStateFlow<List<String>>(emptyList())
	val events = _events.asStateFlow()

	private fun record(event: String) {
		val time = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.ROOT).format(java.util.Date())
		_events.value = (listOf("$time  $event") + _events.value).take(20)
	}

	private fun allowed() = settings.isDiscordRpcEnabled && !settings.inPrivateSpace && !settings.isIncognitoModeEnabled

	/** The caller owns this job. A newer activity supersedes all retries for the old one. */
	suspend fun maintain(owner: Any, activity: JSONObject) {
		val job = currentCoroutineContext().job
		mutex.withLock {
			currentCoroutineContext().ensureActive()
			worker?.cancel()
			worker = job
			this.owner = owner
		}
		while (true) {
			currentCoroutineContext().ensureActive()
			if (!allowed()) {
				clear(owner)
				return
			}
			delay(recovery.next - SystemClock.elapsedRealtime())
			val active = mutex.withLock {
				currentCoroutineContext().ensureActive()
				if (worker !== job) return
				if (!allowed()) {
					closeSession()
					record("Sharing disabled")
					_status.value = null
					return
				}
				try {
					val current = session?.takeIf { it.lost.isActive } ?: connect()
					currentCoroutineContext().ensureActive()
					if (!allowed()) {
						closeSession()
						_status.value = null
						record("Sharing disabled")
						return
					}
					recovery.sent(SystemClock.elapsedRealtime())
					_status.value = Status.SENT
					val started = activity.optJSONObject("timestamps")?.optLong("start") ?: 0L
					val age = if (started > 0) " · timer ${(System.currentTimeMillis() - started).coerceAtLeast(0L) / 1000}s" else ""
					record("Activity sent$age")
					val response = withTimeoutOrNull(20_000L) { current.send(activity) }
						?: throw RpcFailure("No acknowledgement within 20s")
					if (response != "OK") throw RpcFailure(response)
					recovery.acknowledged()
					_status.value = Status.ACKNOWLEDGED
					record("Discord acknowledged · ${current.receipt}")
					current
				} catch (cancel: kotlinx.coroutines.CancellationException) {
					throw cancel
				} catch (failure: Exception) {
					retry((failure as? RpcFailure)?.message ?: "Transport error · ${failure.javaClass.simpleName}")
					null
				}
			} ?: continue
			if (!active.policy.awaitLoss(active.lost, ::allowed)) {
				clear(owner)
				return
			}
			mutex.withLock {
				if (worker !== job) return
				retry(active.failure ?: "Discord connection closed")
			}
		}
	}

	private class RpcFailure(reason: String) : Exception(reason)

	private fun retry(reason: String) {
		closeSession()
		val rejected = reason.startsWith("Rejected")
		_status.value = if (rejected) Status.REJECTED else Status.CONNECTION
		val wait = recovery.failed(SystemClock.elapsedRealtime(), rejected, reason.contains("rate limit"))
		record("$reason · retry in ${(wait + 999) / 1000}s")
	}

	suspend fun clear(owner: Any? = null): Unit = mutex.withLock {
		if (owner == null || this.owner === owner) {
			val running = worker
			this.owner = null
			worker = null
			closeSession()
			_status.value = null
			record("Activity cleared")
			running?.cancel()
		}
	}

	private suspend fun connect(): Session {
		closeSession()
		val services = findServices()
		if (services.isEmpty()) throw RpcFailure("Discord service unavailable")
		for (service in services) {
			val candidate = Session(service.applicationInfo.uid)
			session = candidate
			record("Connecting to Discord")
			val result = try {
				withTimeoutOrNull(READY_TIMEOUT) {
					candidate.open(ComponentName(service.packageName, service.name)) ?: "Service did not open"
				} ?: "Connection timed out"
			} catch (cancel: kotlinx.coroutines.CancellationException) {
				closeSession()
				throw cancel
			}
			if (result == "READY") {
				record("Discord ready")
				return candidate
			}
			closeSession()
			if (result.startsWith("Rejected")) throw RpcFailure(result)
			if (service == services.last()) throw RpcFailure(result)
		}
		throw RpcFailure("No connection")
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

		val policy = RpcSessionPolicy()
		@Volatile var receipt = "receipt only"
			private set
		@Volatile var failure: String? = null
			private set
		@Volatile private var latestNonce: String? = null
		private val service = CompletableDeferred<IBinder?>()
		private val answer = CompletableDeferred<String?>()
		private var connection: IBinder? = null
		@Volatile private var pending: Pair<String, CompletableDeferred<String>>? = null

		suspend fun send(activity: JSONObject): String {
			val result = CompletableDeferred<String>()
			val nonce = UUID.randomUUID().toString()
			latestNonce = nonce
			pending = nonce to result
			try {
				if (!lost.isActive) throw RpcFailure(failure ?: "Disconnected before send")
				setActivity(activity, nonce)
				return result.await()
			} finally {
				pending = null
			}
		}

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

		private fun setActivity(activity: JSONObject?, nonce: String = UUID.randomUUID().toString()) {
			val args = JSONObject().put("pid", Process.myPid()).put("activity", activity ?: JSONObject.NULL)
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
			pending?.second?.complete(failure ?: "Disconnected during update")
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
				val request = pending
				val matches = request != null && message?.optString("nonce") == request.first
				when {
					event == "ERROR" -> {
						val dataObject = message?.optJSONObject("data")
						val code = dataObject?.optInt("code", -1) ?: -1
						val limited = dataObject?.optString("message")?.contains("rate limit", ignoreCase = true) == true
						// Do not keep Discord's raw message. It may echo activity or account data.
						val reason = "Rejected" + (if (code >= 0) " ($code)" else "") +
							(if (limited) " · rate limit" else "")
						if (!answer.isCompleted) answer.complete(reason)
						else if (policy.appliesToSession(if (message.isNull("nonce")) null else message.optString("nonce"), latestNonce)) {
							failure = reason
							onLost()
						}
					}
					event == "READY" -> answer.complete("READY")
					matches && message?.optString("cmd") == "SET_ACTIVITY" -> {
						val result = message.optJSONObject("data")
						receipt = when {
							result == null -> "receipt only"
							result.has("details") || result.has("state") -> "activity returned"
							else -> "no activity fields"
						}
						request?.second?.complete("OK")
					}
				}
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
