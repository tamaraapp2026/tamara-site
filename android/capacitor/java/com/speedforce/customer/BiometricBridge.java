package com.speedforce.customer;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyPermanentlyInvalidatedException;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import android.util.Log;
import android.webkit.JavascriptInterface;

import androidx.annotation.NonNull;
import androidx.biometric.BiometricManager;
import androidx.biometric.BiometricPrompt;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.FragmentActivity;

import java.security.KeyStore;
import java.util.concurrent.Executor;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * Native biometric sign-in, exposed to the web app as window.SFDBio.
 * The session token is encrypted with an AES key that lives in the Android Keystore
 * and can only be used after a successful biometric authentication.
 */
public class BiometricBridge {

    private static final String KEY_ALIAS = "sfd_customer_bio_key";
    private static final String PREFS = "sfd_bio";
    private static final String PREF_TOKEN = "token";
    private static final String PREF_IV = "iv";
    private static final String PREF_PHONE = "phone";
    private static final String TAG = "SFDBio";

    private final Activity activity;
    private final Executor executor;

    public BiometricBridge(Activity activity) {
        this.activity = activity;
        this.executor = ContextCompat.getMainExecutor(activity);
    }

    /* ---------------- JS API ---------------- */

    /** "ok" | "none_enrolled" | "no_hardware" | "unsupported" */
    @JavascriptInterface
    public String status() {
        if (Build.VERSION.SDK_INT < 23) return "unsupported";
        int allowed = BiometricManager.Authenticators.BIOMETRIC_STRONG | BiometricManager.Authenticators.BIOMETRIC_WEAK;
        BiometricManager bm = BiometricManager.from(activity);
        int res = bm.canAuthenticate(allowed);
        if (res == BiometricManager.BIOMETRIC_SUCCESS) return "ok";
        if (res == BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED) return "none_enrolled";
        if (res == BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE) return "no_hardware";
        return "unsupported";
    }

    @JavascriptInterface
    public boolean hasSaved() {
        SharedPreferences sp = activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        return sp.contains(PREF_TOKEN) && sp.contains(PREF_IV);
    }

    @JavascriptInterface
    public void disable() {
        try {
            KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
            ks.load(null);
            if (ks.containsAlias(KEY_ALIAS)) ks.deleteEntry(KEY_ALIAS);
        } catch (Exception e) {
            Log.w(TAG, "keystore delete failed", e);
        }
        activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply();
        callJs("disabled", "");
    }

    /** Encrypts the session token behind a biometric prompt. */
    @JavascriptInterface
    public void enable(final String token, final String phone) {
        activity.runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (status().equals("none_enrolled")) { callJs("error", "none_enrolled"); return; }
                if (!status().equals("ok")) { callJs("error", "no_hardware"); return; }
                try {
                    SecretKey key = getOrCreateKey();
                    Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
                    cipher.init(Cipher.ENCRYPT_MODE, key);
                    prompt(cipher, "تفعيل البصمة", "أكد بصمتك لتفعيل الدخول السريع", new PromptResult() {
                        @Override
                        public void onOk(BiometricPrompt.AuthenticationResult result, Cipher cipher) {
                            try {
                                byte[] iv = cipher.getIV();
                                byte[] ct = cipher.doFinal(token.getBytes("UTF-8"));
                                activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                                        .putString(PREF_TOKEN, Base64.encodeToString(ct, Base64.NO_WRAP))
                                        .putString(PREF_IV, Base64.encodeToString(iv, Base64.NO_WRAP))
                                        .putString(PREF_PHONE, phone == null ? "" : phone)
                                        .apply();
                                callJs("enabled", "");
                            } catch (Exception e) {
                                callJs("error", "encrypt_failed");
                            }
                        }

                        @Override
                        public void onFail(String reason) { callJs("error", reason); }
                    });
                } catch (Exception e) {
                    Log.w(TAG, "enable failed", e);
                    callJs("error", "keystore_error");
                }
            }
        });
    }

    /** Prompts for the fingerprint and returns the stored session token to JS. */
    @JavascriptInterface
    public void login() {
        activity.runOnUiThread(new Runnable() {
            @Override
            public void run() {
                SharedPreferences sp = activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
                String b64Token = sp.getString(PREF_TOKEN, null);
                String b64Iv = sp.getString(PREF_IV, null);
                if (b64Token == null || b64Iv == null) { callJs("error", "no_credentials"); return; }
                try {
                    KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
                    ks.load(null);
                    if (!ks.containsAlias(KEY_ALIAS)) { callJs("error", "key_missing"); return; }
                    SecretKey key = (SecretKey) ks.getKey(KEY_ALIAS, null);
                    Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
                    byte[] iv = Base64.decode(b64Iv, Base64.NO_WRAP);
                    cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(128, iv));
                    prompt(cipher, "الدخول بالبصمة", "أكد بصمتك للدخول", new PromptResult() {
                        @Override
                        public void onOk(BiometricPrompt.AuthenticationResult result, Cipher cipher) {
                            try {
                                byte[] pt = cipher.doFinal(Base64.decode(b64Token, Base64.NO_WRAP));
                                callJs("token", new String(pt, "UTF-8"));
                            } catch (Exception e) {
                                callJs("error", "decrypt_failed");
                            }
                        }

                        @Override
                        public void onFail(String reason) { callJs("error", reason); }
                    });
                } catch (KeyPermanentlyInvalidatedException e) {
                    disable();
                    callJs("error", "key_invalidated");
                } catch (Exception e) {
                    Log.w(TAG, "login failed", e);
                    callJs("error", "keystore_error");
                }
            }
        });
    }

    /* ---------------- internals ---------------- */

    private interface PromptResult {
        void onOk(BiometricPrompt.AuthenticationResult result, Cipher cipher);
        void onFail(String reason);
    }

    private SecretKey getOrCreateKey() throws Exception {
        KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
        ks.load(null);
        if (ks.containsAlias(KEY_ALIAS)) return (SecretKey) ks.getKey(KEY_ALIAS, null);
        KeyGenerator kg = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        KeyGenParameterSpec spec = new KeyGenParameterSpec.Builder(KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setUserAuthenticationRequired(true)
                .setInvalidatedByBiometricEnrollment(true)
                .build();
        kg.init(spec);
        return kg.generateKey();
    }

    private void prompt(final Cipher cipher, String title, String subtitle, final PromptResult cb) {
        FragmentActivity fa;
        if (!(activity instanceof FragmentActivity)) { cb.onFail("not_fragment_activity"); return; }
        fa = (FragmentActivity) activity;
        BiometricPrompt prompt = new BiometricPrompt(fa, executor, new BiometricPrompt.AuthenticationCallback() {
            @Override
            public void onAuthenticationSucceeded(@NonNull BiometricPrompt.AuthenticationResult result) {
                Cipher used = result.getCryptoObject() != null ? result.getCryptoObject().getCipher() : cipher;
                cb.onOk(result, used);
            }

            @Override
            public void onAuthenticationError(int code, @NonNull CharSequence msg) {
                cb.onFail("cancelled:" + code);
            }

            @Override
            public void onAuthenticationFailed() {
                // keep the prompt open, user can retry
            }
        });
        BiometricPrompt.PromptInfo info = new BiometricPrompt.PromptInfo.Builder()
                .setTitle(title)
                .setSubtitle(subtitle)
                .setNegativeButtonText("إلغاء")
                .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG | BiometricManager.Authenticators.BIOMETRIC_WEAK)
                .setConfirmationRequired(false)
                .build();
        prompt.authenticate(info, new BiometricPrompt.CryptoObject(cipher));
    }

    private void callJs(final String kind, final String payload) {
        activity.runOnUiThread(new Runnable() {
            @Override
            public void run() {
                try {
                    if (activity instanceof MainActivity) {
                        ((MainActivity) activity).evalJs("window.__sfdBioCb && window.__sfdBioCb(" + jsStr(kind) + "," + jsStr(payload) + ");");
                    }
                } catch (Exception e) {
                    Log.w(TAG, "callJs failed", e);
                }
            }
        });
    }

    private static String jsStr(String s) {
        if (s == null) return "''";
        return "'" + s.replace("\\", "\\\\").replace("'", "\\'") + "'";
    }
}
