package com.freerdp.freerdpcore.services;

import android.content.Context;
import android.graphics.Bitmap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The Remote Desktop engine, FreeRDP. Its libraries are in jniLibs, built by .github/workflows/freerdp-trial.yml.
 *
 * <p>They look for this exact package, class and set of methods, so none of them can be renamed. This replaces the class of
 * the same name in FreeRDP's own app and leaves out what PC Hub does not use. Everything named "On..." is called by the
 * engine, on its own threads.
 */
public final class LibFreeRDP {
    /** What the engine tells the app about a session. */
    public interface Listener {
        void onConnected(int width, int height);

        /** The engine has finished with this session. The error is empty if it ended normally. */
        void onEnded(String error);

        void onReconnecting();

        void onResized(int width, int height);

        void onPainted(int x, int y, int width, int height);

        /** Pixels is null for the ordinary arrow, or empty when the PC hides its pointer. */
        void onPointer(int[] pixels, int width, int height, int hotX, int hotY);

        /** Fills in the sign-in. Returns false to give up. */
        boolean onSignIn(StringBuilder username, StringBuilder domain, StringBuilder password);

        /** Waits for the answer. Returns whether to carry on. */
        boolean onCertificate(String fingerprint);
    }

    private static final Map<Long, Listener> listeners = new ConcurrentHashMap<>();

    static {
        System.loadLibrary("freerdp-android");
        // Loading these too lets each one set itself up for Java.
        System.loadLibrary("freerdp-client3");
        System.loadLibrary("freerdp3");
        System.loadLibrary("winpr3");
    }

    private LibFreeRDP() {}

    /** Prepares a session. Returns 0 if the engine refuses the options. */
    public static long open(Context context, String[] options, Listener to) {
        long session = freerdp_new(context);
        if (session == 0) return 0;
        if (!freerdp_parse_arguments(session, options)) {
            freerdp_free(session);
            return 0;
        }
        listeners.put(session, to);
        return session;
    }

    public static boolean connect(long session) {
        return freerdp_connect(session);
    }

    public static void disconnect(long session) {
        freerdp_disconnect(session);
    }

    /** Call only after {@link Listener#onEnded}. */
    public static void free(long session) {
        listeners.remove(session);
        freerdp_free(session);
    }

    public static void setForeground(long session, boolean foreground) {
        freerdp_set_foreground(session, foreground);
    }

    /** Copies part of the desktop into the bitmap. Call only from {@link Listener#onPainted}. */
    public static void copyPicture(long session, Bitmap to, int x, int y, int width, int height) {
        freerdp_update_graphics(session, to, x, y, width, height);
    }

    /** Asks Windows for a desktop of another size. Returns false until the session is ready for that. */
    public static boolean askForSize(long session, int width, int height) {
        return freerdp_send_monitor_layout(session, width, height);
    }

    public static void sendMouse(long session, int x, int y, int flags) {
        freerdp_send_cursor_event(session, x, y, flags);
    }

    /** Sends a key by its Windows virtual key code. Add 0x100 for keys such as the arrows and Delete. */
    public static void sendKey(long session, int key, boolean down) {
        freerdp_send_key_event(session, key, down);
    }

    public static void sendCharacter(long session, char character) {
        freerdp_send_unicodekey_event(session, character, true);
        freerdp_send_unicodekey_event(session, character, false);
    }

    private static native long freerdp_new(Context context);

    private static native void freerdp_free(long inst);

    private static native boolean freerdp_parse_arguments(long inst, String[] args);

    private static native boolean freerdp_connect(long inst);

    private static native boolean freerdp_disconnect(long inst);

    private static native void freerdp_set_foreground(long inst, boolean foreground);

    private static native boolean freerdp_update_graphics(long inst, Bitmap bitmap, int x, int y, int width, int height);

    private static native boolean freerdp_send_cursor_event(long inst, int x, int y, int flags);

    private static native boolean freerdp_send_key_event(long inst, int keycode, boolean down);

    private static native boolean freerdp_send_unicodekey_event(long inst, int keycode, boolean down);

    private static native boolean freerdp_send_monitor_layout(long inst, int width, int height);

    private static native String freerdp_get_last_error_string(long inst);

    private static Listener listenerFor(long inst) {
        return listeners.get(inst);
    }

    private static void ended(long inst, String error) {
        Listener to = listenerFor(inst);
        if (to != null) to.onEnded(error);
    }

    private static void OnPreConnect(long inst) {}

    private static void OnConnectionSuccess(long inst) {}

    private static void OnSettingsChanged(long inst, int width, int height, int bpp) {
        Listener to = listenerFor(inst);
        if (to != null) to.onConnected(width, height);
    }

    private static void OnConnectionFailure(long inst) {
        String error = freerdp_get_last_error_string(inst);
        ended(inst, error.isEmpty() ? "Unknown" : error);
    }

    private static void OnDisconnecting(long inst) {}

    private static void OnDisconnected(long inst) {
        ended(inst, "");
    }

    private static void OnReconnecting(long inst) {
        Listener to = listenerFor(inst);
        if (to != null) to.onReconnecting();
    }

    private static boolean OnAuthenticate(long inst, StringBuilder username, StringBuilder domain, StringBuilder password) {
        Listener to = listenerFor(inst);
        return to != null && to.onSignIn(username, domain, password);
    }

    private static boolean OnGatewayAuthenticate(long inst, StringBuilder username, StringBuilder domain, StringBuilder password) {
        return false;
    }

    /** 2 accepts the certificate for this session only, so the engine keeps no list of its own. 0 refuses it. */
    private static int OnVerifyCertificateEx(
            long inst, String host, long port, String commonName, String subject, String issuer, String fingerprint, long flags) {
        Listener to = listenerFor(inst);
        return to != null && to.onCertificate(fingerprint) ? 2 : 0;
    }

    private static int OnVerifyChangedCertificateEx(
            long inst, String host, long port, String commonName, String subject, String issuer, String fingerprint,
            String oldSubject, String oldIssuer, String oldFingerprint, long flags) {
        return OnVerifyCertificateEx(inst, host, port, commonName, subject, issuer, fingerprint, flags);
    }

    private static void OnGraphicsUpdate(long inst, int x, int y, int width, int height) {
        Listener to = listenerFor(inst);
        if (to != null) to.onPainted(x, y, width, height);
    }

    private static void OnGraphicsResize(long inst, int width, int height, int bpp) {
        Listener to = listenerFor(inst);
        if (to != null) to.onResized(width, height);
    }

    private static void OnPointerSet(long inst, int[] pixels, int width, int height, int hotX, int hotY) {
        Listener to = listenerFor(inst);
        if (to != null) to.onPointer(pixels, width, height, hotX, hotY);
    }

    private static void OnPointerSetNull(long inst) {
        Listener to = listenerFor(inst);
        if (to != null) to.onPointer(new int[0], 0, 0, 0, 0);
    }

    private static void OnPointerSetDefault(long inst) {
        Listener to = listenerFor(inst);
        if (to != null) to.onPointer(null, 0, 0, 0, 0);
    }

    // The rest belongs to features PC Hub leaves off: copy and paste, camera, and single-app windows.
    private static boolean OnExperimentalFeature(long inst, int feature) {
        return false;
    }

    private static void OnRemoteClipboardChanged(long inst, String data) {}

    private static void OnRemoteClipboardHtmlChanged(long inst, String text, String html) {}

    private static void OnRemoteClipboardImageChanged(long inst, byte[] data) {}

    private static void OnRailWindowUpdate(long inst, long windowId, int width, int height, int[] pixels) {}

    private static void OnRailWindowMove(long inst, long windowId, int x, int y, int w, int h) {}

    private static void OnRailWindowHide(long inst, long windowId) {}

    private static void OnRailWindowDestroy(long inst, long windowId) {}

    private static void OnRailSessionEnd(long inst) {}

    private static void OnRailMonitoredDesktop(long inst, long[] windowIds, long activeWindowId) {}
}
