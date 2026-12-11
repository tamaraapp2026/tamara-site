package com.speedforce.customer;

import android.os.Bundle;
import android.webkit.WebView;

import com.getcapacitor.BridgeActivity;

public class MainActivity extends BridgeActivity {
    private BiometricBridge bioBridge;

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WebView web = getBridge().getWebView();
        bioBridge = new BiometricBridge(this);
        web.addJavascriptInterface(bioBridge, "SFDBio");
        new UpdateChecker(this).check();
    }

    public void evalJs(final String js) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                try {
                    getBridge().getWebView().evaluateJavascript(js, null);
                } catch (Exception ignored) {
                }
            }
        });
    }
}
