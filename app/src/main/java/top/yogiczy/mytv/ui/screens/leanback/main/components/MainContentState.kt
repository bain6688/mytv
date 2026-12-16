package top.yogiczy.mytv.ui.screens.leanback.main.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import top.yogiczy.mytv.data.entities.Iptv
import top.yogiczy.mytv.data.entities.IptvGroupList
import top.yogiczy.mytv.data.entities.IptvGroupList.Companion.iptvIdx
import top.yogiczy.mytv.data.entities.IptvGroupList.Companion.iptvList
import top.yogiczy.mytv.data.utils.Constants
import top.yogiczy.mytv.ui.screens.leanback.video.LeanbackVideoPlayerState
import top.yogiczy.mytv.ui.screens.leanback.video.rememberLeanbackVideoPlayerState
import top.yogiczy.mytv.ui.utils.SP
import top.yogiczy.mytv.utils.Loggable
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.max

@Stable
class LeanbackMainContentState(
    private val coroutineScope: CoroutineScope,
    private val videoPlayerState: LeanbackVideoPlayerState,
    private val iptvGroupList: IptvGroupList,
) : Loggable() {
    private var _currentIptv by mutableStateOf(Iptv())
    val currentIptv get() = _currentIptv

    private var _currentIptvUrlIdx by mutableIntStateOf(0)
    val currentIptvUrlIdx get() = _currentIptvUrlIdx

    private var _isPanelVisible by mutableStateOf(false)
    var isPanelVisible
        get() = _isPanelVisible
        set(value) {
            _isPanelVisible = value
        }

    private var _isSettingsVisible by mutableStateOf(false)
    var isSettingsVisible
        get() = _isSettingsVisible
        set(value) {
            _isSettingsVisible = value
        }

    private var _isTempPanelVisible by mutableStateOf(false)
    var isTempPanelVisible
        get() = _isTempPanelVisible
        set(value) {
            _isTempPanelVisible = value
        }

    private var _isQuickPanelVisible by mutableStateOf(false)
    var isQuickPanelVisible
        get() = _isQuickPanelVisible
        set(value) {
            _isQuickPanelVisible = value
        }

    private var probeJob: Job? = null

    init {
        changeCurrentIptv(
            iptvGroupList.iptvList.getOrElse(SP.iptvLastIptvIdx) {
                iptvGroupList.firstOrNull()?.iptvList?.firstOrNull() ?: Iptv()
            },
            enableFastProbe = false,
        )

        videoPlayerState.onReady {
            coroutineScope.launch {
                val name = _currentIptv.name
                val urlIdx = _currentIptvUrlIdx
                delay(Constants.UI_TEMP_PANEL_SCREEN_SHOW_DURATION)
                if (name == _currentIptv.name && urlIdx == _currentIptvUrlIdx) {
                    _isTempPanelVisible = false
                }
            }

            // 记忆可播放的域名
            if (_currentIptv.urlList.isNotEmpty()) {
                SP.iptvPlayableHostList += getUrlHost(_currentIptv.urlList[_currentIptvUrlIdx])
            }
        }

        videoPlayerState.onError {
            if (_currentIptvUrlIdx < _currentIptv.urlList.size - 1) {
                changeCurrentIptv(_currentIptv, _currentIptvUrlIdx + 1, enableFastProbe = false)
            }

            // 从记忆中删除不可播放的域名
            if (_currentIptv.urlList.isNotEmpty()) {
                SP.iptvPlayableHostList -= getUrlHost(_currentIptv.urlList[_currentIptvUrlIdx])
            }
        }

        videoPlayerState.onCutoff {
            changeCurrentIptv(_currentIptv, _currentIptvUrlIdx, enableFastProbe = false)
        }
    }

    private fun getPrevIptv(): Iptv {
        val currentIndex = iptvGroupList.iptvIdx(_currentIptv)
        return iptvGroupList.iptvList.getOrElse(currentIndex - 1) {
            iptvGroupList.lastOrNull()?.iptvList?.lastOrNull() ?: Iptv()
        }
    }

    private fun getNextIptv(): Iptv {
        val currentIndex = iptvGroupList.iptvIdx(_currentIptv)
        return iptvGroupList.iptvList.getOrElse(currentIndex + 1) {
            iptvGroupList.firstOrNull()?.iptvList?.firstOrNull() ?: Iptv()
        }
    }

    fun changeCurrentIptv(
        iptv: Iptv,
        urlIdx: Int? = null,
        enableFastProbe: Boolean = true,
    ) {
        _isPanelVisible = false

        if (iptv == _currentIptv && urlIdx == null) return

        probeJob?.cancel()

        if (iptv == _currentIptv && urlIdx != null && urlIdx != _currentIptvUrlIdx) {
            SP.iptvPlayableHostList -= getUrlHost(_currentIptv.urlList[_currentIptvUrlIdx])
        }

        _isTempPanelVisible = true

        _currentIptv = iptv
        SP.iptvLastIptvIdx = iptvGroupList.iptvIdx(_currentIptv)

        if (iptv.urlList.isEmpty()) return

        val initialIdx = if (urlIdx == null) {
            max(
                0,
                _currentIptv.urlList.indexOfFirst {
                    SP.iptvPlayableHostList.contains(getUrlHost(it))
                },
            )
        } else {
            (urlIdx + _currentIptv.urlList.size) % _currentIptv.urlList.size
        }

        playUrlAtIndex(iptv, initialIdx)

        if (urlIdx == null && enableFastProbe && iptv.urlList.size > 1) {
            probeJob = coroutineScope.launch {
                val fastestIdx = findFastestUrlIndex(iptv.urlList, timeoutMs = 1200L)
                if (fastestIdx != null && fastestIdx != _currentIptvUrlIdx && _currentIptv == iptv) {
                    log.d("并发测速选出最快线路: ${fastestIdx + 1}/${iptv.urlList.size}")
                    playUrlAtIndex(iptv, fastestIdx)
                }
            }
        }
    }

    private fun playUrlAtIndex(iptv: Iptv, idx: Int) {
        _currentIptvUrlIdx = idx
        val url = iptv.urlList[_currentIptvUrlIdx]
        log.d("播放${iptv.name}（${_currentIptvUrlIdx + 1}/${_currentIptv.urlList.size}）: $url")
        videoPlayerState.prepare(url)
    }

    private suspend fun findFastestUrlIndex(urls: List<String>, timeoutMs: Long): Int? {
        return withTimeoutOrNull(timeoutMs) {
            withContext(Dispatchers.IO) {
                val deferreds = urls.mapIndexed { index, rawUrl ->
                    async {
                        if (isUrlReachable(rawUrl, connectTimeoutMs = 900)) index else null
                    }
                }
                try {
                    select {
                        deferreds.forEach { deferred ->
                            deferred.onAwait { winnerIdx ->
                                if (winnerIdx != null) winnerIdx else select<Int?> {
                                    deferreds.filter { it != deferred && !it.isCompleted }.forEach { other ->
                                        other.onAwait { it }
                                    }
                                }
                            }
                        }
                    }
                } finally {
                    deferreds.forEach { it.cancel() }
                }
            }
        }
    }

    private fun isUrlReachable(rawUrl: String, connectTimeoutMs: Int): Boolean {
        if (!rawUrl.startsWith("http://") && !rawUrl.startsWith("https://")) return false
        return try {
            val connection = (URL(rawUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = connectTimeoutMs
                readTimeout = connectTimeoutMs
                instanceFollowRedirects = true
                setRequestProperty("Range", "bytes=0-1023")
            }
            connection.connect()
            val code = connection.responseCode
            connection.disconnect()
            code in 200..299 || code == 206 || code == 301 || code == 302
        } catch (_: Exception) {
            false
        }
    }

    fun changeCurrentIptvToPrev() {
        changeCurrentIptv(getPrevIptv())
    }

    fun changeCurrentIptvToNext() {
        changeCurrentIptv(getNextIptv())
    }
}

@Composable
fun rememberLeanbackMainContentState(
    coroutineScope: CoroutineScope = rememberCoroutineScope(),
    videoPlayerState: LeanbackVideoPlayerState = rememberLeanbackVideoPlayerState(),
    iptvGroupList: IptvGroupList = IptvGroupList(),
) = remember {
    LeanbackMainContentState(
        coroutineScope = coroutineScope,
        videoPlayerState = videoPlayerState,
        iptvGroupList = iptvGroupList,
    )
}

private fun getUrlHost(url: String): String {
    return url.split("://").getOrElse(1) { "" }.split("/").firstOrNull() ?: url
}
