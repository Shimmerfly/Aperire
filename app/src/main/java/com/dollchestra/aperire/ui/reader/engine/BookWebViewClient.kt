package com.dollchestra.aperire.ui.reader.engine

import android.view.ViewGroup
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import com.dollchestra.aperire.data.diagnostics.AppLog
import com.dollchestra.aperire.domain.book.Chapter
import com.dollchestra.aperire.domain.reader.ReaderPathMath

private const val TAG = "BookWebViewClient"

class BookWebViewClient(
    private val bookVirtualBase: String,
    private val chaptersProvider: () -> List<Chapter>,
    private val assetProviderProvider: () -> BookAssetProvider,
    private val onSelectChapter: ((Int) -> Unit)? = null,
    private val onSelectChapterWithAnchor: ((Int, String?) -> Unit)? = null,
    private val onPageFinished: ((view: WebView?, url: String?) -> Unit)? = null,
    private val onMainFrameError: ((url: String?) -> Unit)? = null,
    private val onRenderProcessCrashed: ((view: WebView?, didCrash: Boolean) -> Unit)? = null
) : WebViewClient() {

    override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean {
        val didCrash = detail?.didCrash() ?: true
        ReaderEngineWarmup.recordRenderProcessCrash()
        AppLog.e(TAG, "Chromium render process gone (didCrash=$didCrash), self-healing initiated")
        (view as? ReaderWebView)?.closeInboundMessagePort()
        (view?.parent as? ViewGroup)?.removeView(view)
        runCatching { view?.destroy() }
        EngineMainLooper.post {
            onRenderProcessCrashed?.invoke(view, didCrash)
        }
        return true
    }

    override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
        val url = request?.url?.toString() ?: return true
        if (url.startsWith(bookVirtualBase, ignoreCase = true)) {
            val rawPath = url.substring(bookVirtualBase.length)
            val matchedChapter = ReaderPathMath.findChapterByPathOrAnchor(chaptersProvider(), rawPath)
            val anchor = rawPath.substringAfter('#', "")
                .substringBefore('?')
                .let { ReaderPathMath.safeDecodeUrl(it).trim() }
                .ifEmpty { null }

            if (matchedChapter != null) {
                EngineMainLooper.post {
                    val anchorCallback = onSelectChapterWithAnchor
                    if (anchorCallback != null) {
                        anchorCallback.invoke(matchedChapter.index, anchor)
                    } else {
                        onSelectChapter?.invoke(matchedChapter.index)
                    }
                }
            }
        }
        return true
    }

    override fun shouldInterceptRequest(
        view: WebView?,
        request: WebResourceRequest?
    ): WebResourceResponse {
        return assetProviderProvider().provideAsset(
            url = request?.url?.toString(),
            requestHeaders = request?.requestHeaders
        ) ?: ReaderAssetCache.createForbiddenResponse()
    }

    override fun onPageFinished(view: WebView?, url: String?) {
        super.onPageFinished(view, url)
        onPageFinished?.invoke(view, url)
    }

    override fun onReceivedError(
        view: WebView?,
        request: WebResourceRequest?,
        error: WebResourceError?
    ) {
        super.onReceivedError(view, request, error)
        if (request?.isForMainFrame == true) {
            AppLog.w(TAG, "Main frame error code=${error?.errorCode} desc=${error?.description} url=${request.url}")
            onMainFrameError?.invoke(request.url?.toString())
        }
    }

    override fun onReceivedHttpError(
        view: WebView?,
        request: WebResourceRequest?,
        errorResponse: WebResourceResponse?
    ) {
        super.onReceivedHttpError(view, request, errorResponse)
        if (request?.isForMainFrame == true && (errorResponse?.statusCode ?: 0) >= 400) {
            AppLog.w(TAG, "Main frame HTTP error status=${errorResponse?.statusCode} url=${request.url}")
            onMainFrameError?.invoke(request.url?.toString())
        }
    }
}
