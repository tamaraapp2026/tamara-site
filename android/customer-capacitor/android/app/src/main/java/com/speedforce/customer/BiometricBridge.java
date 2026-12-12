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

import androidx.annotation.NonNull;
import androidx.biometric.BiometricManager;
import androidx.biometric.BiometricPrompt;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.FragmentActivity;

import org.json.JSONObject;

import java.security.KeyStore;
import java.util.concurrent.Executor;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * Native biometric sign-in for the customer app.
 *
 * Security notes:
 *  - Reachable only through a WebMessageListener bound to https://tamaraapp2026.github.io and
 *    only from the main frame (see MainActivity). No addJavascriptInterface is used.
 *  - The only way to obtain the session token is login(), which requires a successful
 *    system biometric authentication first.
 *  - Two storage modes: "crypto" (AES key in the Keystore that needs a strong biometric) and
 *    "authonly" (AES key in the Keystore, released only after a biometric prompt) for phones
 *    with weak-only biometrics.
 */
public class BiometricBridge {

    public interface Reply {
        void send(String json);
    }

    private static final String TAG = "SFDBio";
    private static final String KEY_ALIAS = "sfd_customer_bio_key";
    private static final String KEY_ALIAS_PLAIN = "sfd_customer_bio_key_plain";
    private static final String PREFS = "sfd_bio";
    private static final String PREF_TOKEN = "token";
    private static final String PREF_IV = "iv";
    private static final String PREF_PHONE = "phone";
    private static final String PREF_MODE = "mode";

    private final Activity activity;
    private final Executor executor;

    public BiometricBridge(Activity activity) {
        this.activity = activity;
        this.executor = ContextCompat.getMainExecutor(activity);
    }

    /* ---------------- message dispatch ---------------- */

    public void handle(final String raw, final Reply reply) {
        activity.runOnUiThread(new Runnable() {
            @Override
            public void run() {
                int id = 0;
                String op = "";
                JSONObject args = new JSONObject();
                try {
                    JSONObject msg = new JSONObject(raw == null ? "{}" : raw);
                    id = msg.optInt("id", 0);
                    op = msg.optString("op", "");
                    args = msg.optJSONObject("args");
                    if (args == null) args = new JSONObject();
                } catch (Exception e) {
                    reply.send(errorJson(0, "bad_request"));
                    return;
                }
                try {
                    switch (op) {
                        case "status":
                            reply.send(okJson(id, status()));
                            return;
                        case "statusDetail":
                            reply.send(okJson(id, statusDetail()));
                            return;
                        case "appVersion":
                            reply.send(okJson(id, appVersion()));
                            return;
                        case "hasSaved":
                            reply.send(okJson(id, hasSaved()));
                            return;
                        case "mode":
                            reply.send(okJson(id, mode()));
                            return;
                        case "disable":
                            disable();
                            reply.send(okJson(id, "disabled"));
                            return;
                        case "enable":
                            enable(id, args.optString("token", ""), args.optString("phone", ""), reply);
                            return;
                        case "login":
                            login(id, reply);
                            return;
                        default:
                            reply.send(errorJson(id, "unknown_op"));
                    }
                } catch (Exception e) {
                    Log.w(TAG, "op failed: " + op, e);
                    reply.send(errorJson(id, "internal_error"));
                }
            }
        });
    }

    private static String okJson(int id, Object value) {
        try {
            JSONObject o = new JSONObject();
            o.put("id", id);
            o.put("ok", true);
            o.put("value", value);
            return o.toString();
        } catch (Exception e) {
            return "{\"id\":" + id + ",\"ok\":false,\"error\":\"internal_error\"}";
        }
    }

    private static String errorJson(int id, String code) {
        return "{\"id\":" + id + ",\"ok\":false,\"error\":\"" + code + "\"}";
    }

    /* ---------------- diagnostics ---------------- */

    public String status() {
        if (Build.VERSION.SDK_INT < 23) return "unsupported";
        BiometricManager bm = BiometricManager.from(activity);
        int strong = bm.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG);
        if (strong == BiometricManager.BIOMETRIC_SUCCESS) return "ok_strong";
        int weak = bm.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK);
        if (weak == BiometricManager.BIOMETRIC_SUCCESS) return "ok_weak";
        if (weak == BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED || strong == BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED) return "none_enrolled";
        if (weak == BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE || strong == BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE) return "no_hardware";
        if (weak == BiometricManager.BIOMETRIC_ERROR_SECURITY_UPDATE_REQUIRED || strong == BiometricManager.BIOMETRIC_ERROR_SECURITY_UPDATE_REQUIRED) return "security_update_required";
        return "unsupported";
    }

    public String statusDetail() {
        if (Build.VERSION.SDK_INT < 23) return "sdk<23";
        BiometricManager bm = BiometricManager.from(activity);
        int strong = bm.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG);
        int weak = bm.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK);
        return "strong=" + codeName(strong) + ",weak=" + codeName(weak) + ",sdk=" + Build.VERSION.SDK_INT;
    }

    private static String codeName(int c) {
        switch (c) {
            case BiometricManager.BIOMETRIC_SUCCESS: return "success";
            case BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE: return "no_hardware";
            case BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED: return "none_enrolled";
            case BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE: return "hw_unavailable";
            case BiometricManager.BIOMETRIC_ERROR_SECURITY_UPDATE_REQUIRED: return "security_update_required";
            case BiometricManager.BIOMETRIC_STATUS_UNKNOWN: return "unknown";
            default: return "code" + c;
        }
    }

    public String appVersion() {
        try {
            android.content.pm.PackageInfo pi = activity.getPackageManager().getPackageInfo(activity.getPackageName(), 0);
            long code = Build.VERSION.SDK_INT >= 28 ? pi.getLongVersionCode() : pi.versionCode;
            return pi.versionName + " (" + code + ")";
        } catch (Exception e) {
            return "?";
        }
    }

    public String mode() {
        return activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(PREF_MODE, "");
    }

    public boolean hasSaved() {
        SharedPreferences sp = activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        return sp.contains(PREF_TOKEN) && sp.contains(PREF_IV);
    }

    public void disable() {
        deleteKey(KEY_ALIAS);
        deleteKey(KEY_ALIAS_PLAIN);
        activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply();
    }

    /* ---------------- enable ---------------- */

    private void enable(final int id, final String token, final String phone, final Reply reply) {
        String st = status();
        if (st.equals("none_enrolled")) { reply.send(errorJson(id, "none_enrolled")); return; }
        if (st.equals("no_hardware")) { reply.send(errorJson(id, "no_hardware")); return; }
        if (st.equals("security_update_required")) { reply.send(errorJson(id, "security_update_required")); return; }
        if (st.equals("unsupported")) { reply.send(errorJson(id, "unsupported")); return; }
        if (token == null || token.length() < 8) { reply.send(errorJson(id, "bad_token")); return; }
        if (st.equals("ok_strong")) enableCrypto(id, token, phone, reply);
        else enableAuthOnly(id, token, phone, reply);
    }

    private void enableCrypto(final int id, final String token, final String phone, final Reply reply) {
        try {
            SecretKey key = getOrCreateKey(KEY_ALIAS, true);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key);
            prompt(cipher, "تفعيل البصمة", "أكد بصمتك لتفعيل الدخول السريع", new PromptResult() {
                @Override
                public void onOk(Cipher used) {
                    try {
                        byte[] ct = used.doFinal(token.getBytes("UTF-8"));
                        save(ct, used.getIV(), phone, "crypto");
                        reply.send(okJson(id, "crypto"));
                    } catch (Exception e) {
                        reply.send(errorJson(id, "encrypt_failed"));
                    }
                }

                @Override
                public void onFail(String reason) { reply.send(errorJson(id, reason)); }
            });
        } catch (Exception e) {
            Log.w(TAG, "strong crypto unavailable, falling back to auth-only", e);
            enableAuthOnly(id, token, phone, reply);
        }
    }

    private void enableAuthOnly(final int id, final String token, final String phone, final Reply reply) {
        prompt(null, "تفعيل البصمة", "أكد بصمتك لتفعيل الدخول السريع", new PromptResult() {
            @Override
            public void onOk(Cipher used) {
                try {
                    SecretKey key = getOrCreateKey(KEY_ALIAS_PLAIN, false);
                    Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
                    cipher.init(Cipher.ENCRYPT_MODE, key);
                    byte[] ct = cipher.doFinal(token.getBytes("UTF-8"));
                    save(ct, cipher.getIV(), phone, "authonly");
                    reply.send(okJson(id, "authonly"));
                } catch (Exception e) {
                    Log.w(TAG, "authonly enable failed", e);
                    reply.send(errorJson(id, "encrypt_failed"));
                }
            }

            @Override
            public void onFail(String reason) { reply.send(errorJson(id, reason)); }
        });
    }

    /* ---------------- login ---------------- */

    private void login(final int id, final Reply reply) {
        final SharedPreferences sp = activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        final String b64Token = sp.getString(PREF_TOKEN, null);
        final String b64Iv = sp.getString(PREF_IV, null);
        final String mode = sp.getString(PREF_MODE, "crypto");
        if (b64Token == null || b64Iv == null) { reply.send(errorJson(id, "no_credentials")); return; }

        if ("crypto".equals(mode)) {
            try {
                KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
                ks.load(null);
                if (!ks.containsAlias(KEY_ALIAS)) { reply.send(errorJson(id, "key_missing")); return; }
                SecretKey key = (SecretKey) ks.getKey(KEY_ALIAS, null);
                Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
                cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(128, Base64.decode(b64Iv, Base64.NO_WRAP)));
                prompt(cipher, "الدخول بالبصمة", "أكد بصمتك للدخول", new PromptResult() {
                    @Override
                    public void onOk(Cipher used) {
                        try {
                            byte[] pt = used.doFinal(Base64.decode(b64Token, Base64.NO_WRAP));
                            reply.send(okJson(id, new String(pt, "UTF-8")));
                        } catch (Exception e) {
                            reply.send(errorJson(id, "decrypt_failed"));
                        }
                    }

                    @Override
                    public void onFail(String reason) { reply.send(errorJson(id, reason)); }
                });
            } catch (KeyPermanentlyInvalidatedException e) {
                disable();
                reply.send(errorJson(id, "key_invalidated"));
            } catch (Exception e) {
                Log.w(TAG, "crypto login failed", e);
                reply.send(errorJson(id, "keystore_error"));
            }
            return;
        }

        prompt(null, "الدخول بالبصمة", "أكد بصمتك للدخول", new PromptResult() {
            @Override
            public void onOk(Cipher used) {
                try {
                    KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
                    ks.load(null);
                    if (!ks.containsAlias(KEY_ALIAS_PLAIN)) { reply.send(errorJson(id, "key_missing")); return; }
                    SecretKey key = (SecretKey) ks.getKey(KEY_ALIAS_PLAIN, null);
                    Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
                    cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(128, Base64.decode(b64Iv, Base64.NO_WRAP)));
                    byte[] pt = cipher.doFinal(Base64.decode(b64Token, Base64.NO_WRAP));
                    reply.send(okJson(id, new String(pt, "UTF-8")));
                } catch (Exception e) {
                    reply.send(errorJson(id, "decrypt_failed"));
                }
            }

            @Override
            public void onFail(String reason) { reply.send(errorJson(id, reason)); }
        });
    }

    /* ---------------- internals ---------------- */

    private void save(byte[] ct, byte[] iv, String phone, String mode) {
        activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString(PREF_TOKEN, Base64.encodeToString(ct, Base64.NO_WRAP))
                .putString(PREF_IV, Base64.encodeToString(iv, Base64.NO_WRAP))
                .putString(PREF_PHONE, phone == null ? "" : phone)
                .putString(PREF_MODE, mode)
                .apply();
    }

    private void deleteKey(String alias) {
        try {
            KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
            ks.load(null);
            if (ks.containsAlias(alias)) ks.deleteEntry(alias);
        } catch (Exception e) {
            Log.w(TAG, "delete key failed", e);
        }
    }

    private interface PromptResult {
        void onOk(Cipher used);
        void onFail(String reason);
    }

    private SecretKey getOrCreateKey(String alias, boolean requireAuth) throws Exception {
        KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
        ks.load(null);
        if (ks.containsAlias(alias)) return (SecretKey) ks.getKey(alias, null);
        KeyGenerator kg = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        KeyGenParameterSpec.Builder b = new KeyGenParameterSpec.Builder(alias,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE);
        if (requireAuth) {
            b.setUserAuthenticationRequired(true);
            b.setInvalidatedByBiometricEnrollment(true);
        }
        kg.init(b.build());
        return kg.generateKey();
    }

    private void prompt(Cipher cipher, String title, String subtitle, final PromptResult cb) {
        if (!(activity instanceof FragmentActivity)) { cb.onFail("not_fragment_activity"); return; }
        FragmentActivity fa = (FragmentActivity) activity;
        BiometricPrompt prompt = new BiometricPrompt(fa, executor, new BiometricPrompt.AuthenticationCallback() {
            @Override
            public void onAuthenticationSucceeded(@NonNull BiometricPrompt.AuthenticationResult result) {
                Cipher used = result.getCryptoObject() != null ? result.getCryptoObject().getCipher() : null;
                cb.onOk(used);
            }

            @Override
            public void onAuthenticationError(int code, @NonNull CharSequence msg) {
                cb.onFail("cancelled:" + code);
            }

            @Override
            public void onAuthenticationFailed() {
                // prompt stays open
            }
        });
        BiometricPrompt.PromptInfo info = new BiometricPrompt.PromptInfo.Builder()
                .setTitle(title)
                .setSubtitle(subtitle)
                .setNegativeButtonText("إلغاء")
                .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG | BiometricManager.Authenticators.BIOMETRIC_WEAK)
                .setConfirmationRequired(false)
                .build();
        if (cipher != null) prompt.authenticate(info, new BiometricPrompt.CryptoObject(cipher));
        else prompt.authenticate(info);
    }
}
