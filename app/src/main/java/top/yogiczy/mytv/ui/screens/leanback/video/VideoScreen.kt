package top.yogiczy.mytv.ui.screens.leanback.video

import android.view.SurfaceView
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import top.yogiczy.mytv.ui.rememberLeanbackChildPadding
import top.yogiczy.mytv.ui.screens.leanback.video.components.LeanbackVideoPlayerMetadata
import top.yogiczy.mytv.ui.utils.SP

@Composable
fun LeanbackVideoScreen(
    modifier: Modifier = Modifier,
    state: LeanbackVideoPlayerState = rememberLeanbackVideoPlayerState(
        defaultAspectRatioProvider = {
            when (SP.videoPlayerAspectRatio) {
                SP.VideoPlayerAspectRatio.ORIGINAL -> null
                SP.VideoPlayerAspectRatio.SIXTEEN_NINE -> 16f / 9f
                SP.VideoPlayerAspectRatio.FOUR_THREE -> 4f / 3f
                SP.VideoPlayerAspectRatio.AUTO -> null
                SP.VideoPlayerAspectRatio.FILL -> null
                SP.VideoPlayerAspectRatio.TWO_THREE_FIVE -> 2.35f
            }
        },
        fillScreenProvider = {
            SP.videoPlayerAspectRatio == SP.VideoPlayerAspectRatio.FILL
        },
    ),
    showMetadataProvider: () -> Boolean = { false },
) {
    val context = LocalContext.current
    val childPadding = rememberLeanbackChildPadding()
    val currentRatioSetting = SP.videoPlayerAspectRatio

    LaunchedEffect(currentRatioSetting) {
        state.isFill = currentRatioSetting == SP.VideoPlayerAspectRatio.FILL
        when (currentRatioSetting) {
            SP.VideoPlayerAspectRatio.SIXTEEN_NINE -> state.aspectRatio = 16f / 9f
            SP.VideoPlayerAspectRatio.FOUR_THREE -> state.aspectRatio = 4f / 3f
            SP.VideoPlayerAspectRatio.TWO_THREE_FIVE -> state.aspectRatio = 2.35f
            SP.VideoPlayerAspectRatio.ORIGINAL,
            SP.VideoPlayerAspectRatio.AUTO,
            SP.VideoPlayerAspectRatio.FILL -> {
                if (state.videoAspectRatio > 0f) {
                    state.aspectRatio = state.videoAspectRatio
                }
            }
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        val videoModifier = if (state.isFill) {
            // 填充：直接占满全屏容器，不做 graphicsLayer 放大裁切
            Modifier
                .align(Alignment.Center)
                .fillMaxSize()
        } else {
            Modifier
                .align(Alignment.Center)
                .aspectRatio(state.aspectRatio.coerceAtLeast(0.1f))
        }

        AndroidView(
            modifier = videoModifier,
            factory = {
                // PlayerView 切换视频时黑屏闪烁，使用 SurfaceView 代替
                SurfaceView(context)
            },
            update = { surfaceView ->
                state.setVideoSurfaceView(surfaceView)
            },
        )

        LeanbackVideoPlayerErrorScreen(
            errorProvider = { state.error },
        )

        if (showMetadataProvider()) {
            LeanbackVideoPlayerMetadata(
                modifier = Modifier.padding(start = childPadding.start, top = childPadding.top),
                metadata = state.metadata,
            )
        }
    }
}
