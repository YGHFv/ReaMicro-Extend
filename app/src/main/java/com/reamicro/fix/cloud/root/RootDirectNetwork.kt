package com.reamicro.fix.cloud.root

import android.net.Network
import android.net.NetworkCapabilities
import android.os.IBinder
import android.os.Process
import com.reamicro.fix.reload.TaskCancellation
import java.io.EOFException
import java.io.IOException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.security.GeneralSecurityException
import javax.net.ssl.SSLPeerUnverifiedException

internal data class RootDirectNetworkCandidate(
    val handle: Long,
    val internet: Boolean,
    val notVpn: Boolean,
    val unrestricted: Boolean,
    val vpn: Boolean,
    val active: Boolean,
    val validated: Boolean,
    val localTransport: Boolean,
)

/** 沿用系统物理默认网络；VPN 为默认时优先已验证的 Wi-Fi/以太网，排除 IMS 等专用网络。 */
internal fun rootDirectNetworkOrder(candidates: List<RootDirectNetworkCandidate>): List<Long> =
    candidates.filter { it.handle > 0 && it.internet && it.notVpn && it.unrestricted && !it.vpn }
        .sortedWith(
            compareByDescending<RootDirectNetworkCandidate> { it.active }
                .thenByDescending { it.validated }
                .thenByDescending { it.localTransport }
                .thenBy { it.handle },
        ).map { it.handle }

internal class RootNetworkInterruption(
    message: String, val routeChanged: Boolean, cause: IOException? = null,
) : IOException(message, cause)

/** 同一任务可能跨过深睡恢复或 Wi-Fi/移动网络切换。只在发出业务请求之前重选网络。 */
internal class RootRequestNetwork(
    private val ensureReady: () -> RootDnsProbeResult?,
    private val available: () -> List<Network>,
) {
    private var prepared: Network? = null
    private var preferredHandle = 0L
    var requestCount = 0
        private set

    fun prepare(): Network {
        requestCount = 0
        return selectNetwork()
    }

    private fun selectNetwork(): Network {
        prepared = null
        // 子进程 DNS 回执返回期间也可能切网。仅允许再探测一次，禁止回退到未经验证的路由。
        repeat(2) {
            val result = ensureReady()
            check(result?.ready == true) { "Root 直连 DNS 尚未就绪，已保留任务进度" }
            val handle = result.networkHandle ?: throw IOException("Root 直连网络回执缺失，已保留任务进度")
            val networks = available()
            val preferred = networks.firstOrNull()?.networkHandle
            val selected = networks.firstOrNull { it.networkHandle == handle }
            // 区分探测时的主动回退与探测后才发生的切网，旧网络可能暂时仍在列表里。
            if (selected != null && preferred != null && (preferred == handle || preferred == result.fallbackFromHandle)) {
                preferredHandle = preferred
                prepared = selected
                return selected
            }
            RootTaskLog.networkChanged(handle, preferred)
        }
        val message = "直连网络仍在切换，已保留任务进度"
        if (requestCount == 0) throw RootNetworkInterruption(message, routeChanged = true)
        throw IOException(message)
    }

    fun forRequest(): Network {
        val network = prepared ?: throw IOException("Root 直连网络尚未就绪，已保留任务进度")
        val selected = if (routeChanged(network)) selectNetwork() else network
        requestCount++
        return selected
    }

    // 旧网络消失和新网络出现之间可能有空档。DNS 选中的备用线路升为首选时，出站网络仍是同一条。
    fun routeChanged(network: Network): Boolean {
        val networks = available()
        val preferred = networks.firstOrNull()?.networkHandle
        if (preferred == network.networkHandle) {
            preferredHandle = preferred
            return false
        }
        if (preferred == preferredHandle && networks.any { it.networkHandle == network.networkHandle }) return false
        RootTaskLog.networkChanged(network.networkHandle, preferred)
        return true
    }
}

/** 只在 Root 运行器内保存本轮 DNS 验证过的网络，不绑定宿主进程或更改 VPN/系统代理设置。 */
internal object RootDirectNetwork {
    @Volatile private var current: RootRequestNetwork? = null

    fun begin(preparation: RootNetworkPreparation): RootRequestNetwork {
        check(Process.myUid() == 0)
        return RootRequestNetwork(preparation::ensureReady) { available().first }.also { current = it }
    }

    fun forRequest(): Network? = current?.forRequest()

    fun merchantQueryFailure(network: Network, error: IOException): IOException {
        TaskCancellation.rethrowIfCancelled(error)
        // 出发后的确认也使用行商查询接口，只有本轮开头的只读请求可以提前重试。
        val route = current ?: return error
        if (route.requestCount != 1) return error
        val causes = generateSequence<Throwable>(error) { it.cause }.take(8).toList()
        if (causes.any { it is GeneralSecurityException || it is SSLPeerUnverifiedException }) return error
        val transient = causes.any {
            it is EOFException || it is SocketException || it is SocketTimeoutException || it is UnknownHostException
        }
        if (!transient) return error
        // 在耗时的故障采样之前，直接与本次 HTTP 使用的网络对比。
        val changed = try {
            route.routeChanged(network)
        } catch (failure: Exception) {
            TaskCancellation.rethrowIfCancelled(failure)
            false
        }
        val message = if (changed) "查询行商时网络发生变化，连接中断" else "查询行商时连接中断，未收到完整回复"
        return RootNetworkInterruption(message, changed, error)
    }

    fun clear() {
        current = null
    }

    /** app_process 没有 Application；直接读取 Connectivity Binder，避免初始化宿主。 */
    fun available(): Pair<List<Network>, Boolean> {
        check(Process.myUid() == 0)
        val binder = Class.forName("android.os.ServiceManager")
            .getMethod("checkService", String::class.java).invoke(null, "connectivity") as? IBinder
            ?: throw IOException("ConnectivityServiceUnavailable")
        val api = Class.forName("android.net.IConnectivityManager")
        val service = Class.forName(api.name + "\$Stub").getMethod("asInterface", IBinder::class.java)
            .invoke(null, binder) ?: throw IOException("ConnectivityServiceUnavailable")
        val capabilityMethod = api.methods.singleOrNull { method ->
            method.name == "getNetworkCapabilities" && method.returnType == NetworkCapabilities::class.java &&
                method.parameterTypes.size in 1..3 && method.parameterTypes.first() == Network::class.java &&
                method.parameterTypes.drop(1).all { it == String::class.java }
        } ?: throw NoSuchMethodException("ConnectivityCapabilitiesAbi")
        val active = api.getMethod("getActiveNetwork").invoke(service) as? Network
        val networks = (api.getMethod("getAllNetworks").invoke(service) as Array<*>).filterIsInstance<Network>()
        val networksByHandle = networks.associateBy { it.networkHandle }
        val candidates = networks.mapNotNull { network ->
            val caps = capabilities(service, capabilityMethod, network) ?: return@mapNotNull null
            RootDirectNetworkCandidate(
                handle = network.networkHandle,
                internet = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET),
                notVpn = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN),
                unrestricted = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_RESTRICTED),
                vpn = caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN),
                active = network == active,
                validated = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED),
                localTransport = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET),
            )
        }
        return rootDirectNetworkOrder(candidates).mapNotNull(networksByHandle::get) to candidates.any { it.vpn }
    }

    private fun capabilities(
        service: Any, method: java.lang.reflect.Method, network: Network,
    ): NetworkCapabilities? {
        val arguments = arrayOfNulls<Any>(method.parameterCount)
        arguments[0] = network
        // 新固件要求包归属非空，UID 0 使用系统包，附加 attributionTag 保持为空。
        if (arguments.size > 1) arguments[1] = "android"
        return method.invoke(service, *arguments) as? NetworkCapabilities
    }
}
