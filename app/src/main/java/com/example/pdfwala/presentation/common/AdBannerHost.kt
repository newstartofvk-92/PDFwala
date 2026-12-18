package com.example.pdfwala.presentation.common

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.android.gms.ads.AdListener
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.LoadAdError

@Composable
fun AdBannerHost(
    adUnitId: String,
    modifier: Modifier = Modifier,
    onBannerVisibilityChanged: (Boolean) -> Unit = {}
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val adWidthDp = maxWidth.value.toInt().coerceAtLeast(320)

        key(adUnitId, adWidthDp) {
            val adaptiveSize = remember(context, adWidthDp) {
                AdSize.getCurrentOrientationAnchoredAdaptiveBannerAdSize(context, adWidthDp)
            }
            val adaptiveMinHeightDp = remember(adaptiveSize) {
                adaptiveSize.height.coerceAtLeast(50).dp
            }

            var hasLoadedAd by remember { mutableStateOf(false) }
            var isHiddenDueToFailure by remember { mutableStateOf(false) }

            LaunchedEffect(isHiddenDueToFailure) {
                onBannerVisibilityChanged(!isHiddenDueToFailure)
            }

            val adView = remember {
                AdView(context).apply {
                    setAdUnitId(adUnitId)
                    setAdSize(adaptiveSize)
                    adListener = object : AdListener() {
                        override fun onAdLoaded() {
                            hasLoadedAd = true
                            isHiddenDueToFailure = false
                        }

                        override fun onAdFailedToLoad(error: LoadAdError) {
                            if (!hasLoadedAd) {
                                isHiddenDueToFailure = true
                            }
                        }
                    }
                    runCatching { loadAd(AdRequest.Builder().build()) }
                }
            }

            DisposableEffect(lifecycleOwner, adView) {
                val observer = LifecycleEventObserver { _, event ->
                    when (event) {
                        Lifecycle.Event.ON_RESUME -> {
                            adView.resume()
                            if (!hasLoadedAd && isHiddenDueToFailure) {
                                isHiddenDueToFailure = false
                                runCatching { adView.loadAd(AdRequest.Builder().build()) }
                            }
                        }
                        Lifecycle.Event.ON_PAUSE -> adView.pause()
                        else -> Unit
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose {
                    lifecycleOwner.lifecycle.removeObserver(observer)
                    runCatching { adView.destroy() }
                }
            }

            val containerModifier = if (isHiddenDueToFailure) {
                Modifier
                    .fillMaxWidth()
                    .height(0.dp)
            } else {
                Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(
                        WindowInsets.navigationBars
                            .exclude(WindowInsets.ime)
                            .only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)
                    )
                    .heightIn(min = adaptiveMinHeightDp)
            }

            Box(
                contentAlignment = Alignment.Center,
                modifier = containerModifier
            ) {
                AndroidView(
                    factory = { adView },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}
