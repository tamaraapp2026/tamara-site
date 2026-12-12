package com.speedforce.customer;

import android.net.Uri;
import android.os.Bundle;
import android.util.Log;

import androidx.webkit.JavaScriptReplyProxy;
import androidx.webkit.WebMessageCompat;
import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;

import com.getcapacitor.BridgeActivity;

import java.util.Collections;

/**
 * Customer app shell.
 *
 * The biometric bridge is exposed with WebMessageListener (not addJavascriptInterface) so that:
 *  - only pages from https://tamaraapp2026.github.io can talk to it,
 *  - only the main frame is accepted (iframes are rejected),
 *  - the API is a small request/response message channel.
 */
public class MainActivity extends BridgeActivity {

    private static final String ALLOWED_ORIGIN = "https://tamaraapp2026.github.io";
    private static final String TAG = "SFDMain";

    private BiometricBridge bioBridge;

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        bioBridge = new BiometricBridge(this);

        if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
            WebViewCompat.addWebMessageListener(
                    getBridge().getWebView(),
                    "SFDBio",
                    Collections.singleton(ALLOWED_ORIGIN),
                    new WebViewCompat.WebMessageListener() {
                        @Override
                        public void onPostMessage(android.webkit.WebView view, WebMessageCompat message,
                                                  Uri sourceOrigin, boolean isMainFrame,
                                                  JavaScriptReplyProxy replyProxy) {
                            if (!isMainFrame) return;                       // iframes rejected
                            String origin = sourceOrigin != null ? sourceOrigin.toString() : "";
                            if (!origin.startsWith(ALLOWED_ORIGIN)) return; // wrong origin rejected
                            final JavaScriptReplyProxy proxy = replyProxy;
                            bioBridge.handle(message.getData(), new BiometricBridge.Reply() {
                                @Override
                                public void send(String json) {
                                    proxy.postMessage(json);
                                }
                            });
                        }
                    });
        } else {
            Log.w(TAG, "WEB_MESSAGE_LISTENER unsupported: biometric bridge disabled");
        }

        new UpdateChecker(this).check();
    }
}
