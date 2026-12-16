package dev.caraalink.web

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import org.json.JSONObject

/**
 * A web view for the car's web panel. The car's private virtual display never shows Android's
 * own keyboard, so [CarKeyboardView] types through [typeText]/[backspace]/[enter], and
 * [onEditableFocus] says when a text field in the page gains or loses focus.
 *
 * Typing goes through JavaScript (`execCommand`) rather than synthetic key events: the car
 * screen's window may never get input focus, and the page's own editing commands don't need it.
 */
@SuppressLint("SetJavaScriptEnabled", "ViewConstructor")
class CarWebView(context: Context) : WebView(context) {

    var onEditableFocus: ((Boolean) -> Unit)? = null
    private val main = Handler(Looper.getMainLooper())

    init {
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.mediaPlaybackRequiresUserGesture = false
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
        addJavascriptInterface(Bridge(), "AABridge")
        webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val scheme = request.url.scheme?.lowercase()
                // intent:, market: and other app links would leave the car screen; ignore them.
                return scheme != "http" && scheme != "https"
            }

            override fun onPageFinished(view: WebView, url: String?) {
                evaluateJavascript(FOCUS_WATCH, null)
            }
        }
    }

    fun typeText(text: String) = evaluateJavascript(
        "(function(s){var e=document.activeElement;if(!e)return;" +
            "if(!document.execCommand('insertText',false,s)&&'value' in e){" +
            "var a=e.selectionStart==null?e.value.length:e.selectionStart,b=e.selectionEnd==null?a:e.selectionEnd;" +
            "e.value=e.value.slice(0,a)+s+e.value.slice(b);e.selectionStart=e.selectionEnd=a+s.length;" +
            "e.dispatchEvent(new Event('input',{bubbles:true}));}})(${JSONObject.quote(text)})",
        null,
    )

    fun backspace() = evaluateJavascript(
        "(function(){var e=document.activeElement;if(!e)return;" +
            "if(!document.execCommand('delete',false)&&'value' in e){" +
            "var a=e.selectionStart==null?e.value.length:e.selectionStart,b=e.selectionEnd==null?a:e.selectionEnd;" +
            "if(a===b&&a>0)a--;e.value=e.value.slice(0,a)+e.value.slice(b);e.selectionStart=e.selectionEnd=a;" +
            "e.dispatchEvent(new Event('input',{bubbles:true}));}})()",
        null,
    )

    /** Enter: the key events a page listens for, then submit the field's form if nothing handled it. */
    fun enter() = evaluateJavascript(
        "(function(){var e=document.activeElement;if(!e)return;" +
            "var o={key:'Enter',code:'Enter',keyCode:13,which:13,bubbles:true,cancelable:true};" +
            "var go=e.dispatchEvent(new KeyboardEvent('keydown',o));e.dispatchEvent(new KeyboardEvent('keypress',o));" +
            "e.dispatchEvent(new KeyboardEvent('keyup',o));" +
            "if(go&&e.form&&e.tagName!=='TEXTAREA'){if(e.form.requestSubmit)e.form.requestSubmit();else e.form.submit();}})()",
        null,
    )

    private inner class Bridge {
        @JavascriptInterface
        fun focus(editable: Boolean) {
            main.post { onEditableFocus?.invoke(editable) }
        }
    }

    private companion object {
        /** Reports whether the focused element takes text; installed once per page. */
        const val FOCUS_WATCH = "(function(){if(window.__aab)return;window.__aab=1;" +
            "function ed(e){if(!e)return false;var t=e.tagName;if(t==='TEXTAREA')return true;" +
            "if(t==='INPUT'){var y=(e.type||'text').toLowerCase();" +
            "return ['text','search','email','url','tel','password','number'].indexOf(y)>=0;}" +
            "return !!e.isContentEditable;}" +
            "document.addEventListener('focusin',function(e){AABridge.focus(ed(e.target));},true);" +
            "document.addEventListener('focusout',function(){setTimeout(function(){AABridge.focus(ed(document.activeElement));},50);},true);" +
            "AABridge.focus(ed(document.activeElement));})()"
    }
}
