package com.uscbrowser.app.feature.browser.presentation

import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.navigation.compose.hiltViewModel
import com.uscbrowser.app.feature.visualizer.presentation.VisualizerViewModel

/**
 * A single stable FrameLayout that re-parents whichever tab's pooled WebView is active, rather
 * than keying the AndroidView on tabId — the latter would dispose/recreate the Compose<->View
 * bridge on every tab switch and fight WebViewPool over who owns each WebView's lifecycle.
 */
@Composable
fun WebViewContainer(
    tabId: String,
    viewModel: BrowserViewModel,
    // (scrollY, dy) in px of the ACTIVE tab's page scroll; BrowserScreen uses it to hide/show the top chrome.
    onScroll: (scrollY: Int, dy: Int) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier,
) {
    val visualizerViewModel: VisualizerViewModel = hiltViewModel()

    AndroidView(
        modifier = modifier.fillMaxSize(),
        factory = { context -> FrameLayout(context) },
        update = { container ->
            val webView = viewModel.webViewFor(tabId)
            if (webView != null) {
                // Every tab's WebView stays attached (inactive ones INVISIBLE) so background tabs keep playing media;
                // detaching it would make Chromium treat the page as hidden and YouTube would pause.
                if (webView.parent !== container) {
                    (webView.parent as? ViewGroup)?.removeView(webView)
                    container.addView(
                        webView,
                        ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT),
                    )
                }
                for (i in 0 until container.childCount) {
                    val child = container.getChildAt(i)
                    child.visibility = if (child === webView) android.view.View.VISIBLE else android.view.View.INVISIBLE
                    // Only the visible tab may drive the chrome; a background tab scrolling itself must not.
                    (child as? android.webkit.WebView)?.setOnScrollChangeListener(
                        if (child === webView) android.view.View.OnScrollChangeListener { _, _, y, _, oldY -> onScroll(y, y - oldY) } else null,
                    )
                }
                webView.bringToFront()
                viewModel.onTabShown(tabId)
                visualizerViewModel.onActiveWebViewChanged(webView)
            }
        },
    )
}
