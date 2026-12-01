package com.daesinnam.dex;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Path;
import android.graphics.Point;
import android.graphics.Rect;
import android.os.Build;
import android.provider.Settings;
import android.util.Log;
import android.view.InputDevice;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;

import java.util.ArrayDeque;
import java.util.Locale;

/**
 * 실물 키보드(포고핀 키보드 덮개 · 블루투스 · USB) 관련 기능.
 *  1) 키보드가 붙으면 모든 앱에서 화면 자판을 숨김 (사용자가 '화면 자판도 보이기'를 켜지 않는 한)
 *  2) Alt 키만 눌렀다 떼면 한/영 전환
 */
final class Kbd {
    static final String TAG = "DexKbd";
    /** 키보드가 있어도 화면 자판을 띄울지 (기본: 안 띄움) */
    static final String PREF_SHOW = "imeShow";
    /** Alt 키로 한/영 바꾸기 (기본: 켜짐) */
    static final String PREF_ALT = "altHan";
    /** 메신저에서 Enter로 보내기 (기본: 켜짐) */
    static final String PREF_ENTER = "enterSend";
    /** Enter로 보내기를 적용할 메신저 */
    private static final java.util.Set<String> CHAT = new java.util.HashSet<>(java.util.Arrays.asList("com.kakao.talk"));
    private static final String KEY = "show_ime_with_hard_keyboard";
    private static final String PERM = "android.permission.WRITE_SECURE_SETTINGS";

    private Kbd() { }

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("dex", Context.MODE_PRIVATE); }

    /** 실물 키보드가 연결돼 있나 — 포고핀 키보드는 '외부' 장치로 안 잡히는 경우가 있어 내장 여부는 따지지 않음 */
    static boolean hasKeyboard(Context c) {
        Configuration cf = c.getResources().getConfiguration();
        if (cf.keyboard == Configuration.KEYBOARD_QWERTY && cf.hardKeyboardHidden == Configuration.HARDKEYBOARDHIDDEN_NO) return true;
        for (int id : InputDevice.getDeviceIds()) {
            InputDevice d = InputDevice.getDevice(id);
            if (d != null && !d.isVirtual() && d.getKeyboardType() == InputDevice.KEYBOARD_TYPE_ALPHABETIC
                    && (d.getSources() & InputDevice.SOURCE_KEYBOARD) == InputDevice.SOURCE_KEYBOARD) return true;
        }
        return false;
    }

    static boolean canWriteSecure(Context c) {
        return c.checkSelfPermission(PERM) == PackageManager.PERMISSION_GRANTED;
    }

    /** 지금 시스템 설정: 키보드가 있어도 화면 자판을 띄우나 */
    static boolean imeShownNow(Context c) {
        return Settings.Secure.getInt(c.getContentResolver(), KEY, 0) == 1;
    }

    /**
     * 사용자 설정대로 '키보드 연결 시 화면 자판 표시'를 맞춤. 셸 명령을 부를 수 있으니 백그라운드에서 부를 것.
     * @return "ok" 맞춰짐 · "noperm" 바꿀 권한이 없음(Shizuku도 없음)
     */
    static synchronized String apply(Context c) {
        int want = prefs(c).getBoolean(PREF_SHOW, false) ? 1 : 0;
        try { if (Settings.Secure.getInt(c.getContentResolver(), KEY, 0) == want) return "ok"; } catch (Exception ignored) { }
        // 1) 한 번 허락받은 뒤로는 Shizuku 없이 직접
        if (canWriteSecure(c)) {
            try { Settings.Secure.putInt(c.getContentResolver(), KEY, want); return "ok"; }
            catch (Exception e) { Log.w(TAG, "putInt " + e); }
        }
        // 2) Shizuku: 값을 바꾸고, 다음부터는 Shizuku 없이도 되게 권한을 줌
        if (Shizu.granted()) {
            String out = Shizu.run("settings put secure " + KEY + " " + want + "; pm grant " + c.getPackageName() + " " + PERM + "; echo done", 3000);
            if (out != null && out.contains("done")) return "ok";
        }
        return "noperm";
    }

    static void applyAsync(Context c) {
        Context app = c.getApplicationContext();
        new Thread(() -> { try { apply(app); } catch (Throwable t) { Log.w(TAG, "apply " + t); } }, "dex-kbd").start();
    }

    // ───────── Alt 한/영 ─────────

    /** Alt를 혼자 눌렀다 뗐을 때 — 화면의 한/영 단추를 대신 누르거나, Shizuku로 언어 전환 키를 보냄 */
    static void toggleLang(AccessibilityService s) {
        if (clickLangButton(s)) return;
        if (Shizu.granted()) {
            new Thread(() -> Shizu.run("input keyevent KEYCODE_LANGUAGE_SWITCH", 1500), "dex-lang").start();
            return;
        }
        Log.i(TAG, "한/영 단추를 못 찾았고 Shizuku도 없음");
    }

    /** 삼성 키보드 등이 실물 키보드 연결 때 띄우는 작은 막대(⌨ · 😊 · 한/A)에서 언어 단추를 찾아 누름 */
    static boolean clickLangButton(AccessibilityService s) {
        try {
            Point real = new Point();
            s.getSystemService(WindowManager.class).getDefaultDisplay().getRealSize(real);
            for (AccessibilityWindowInfo w : s.getWindows()) {
                if (w.getType() != AccessibilityWindowInfo.TYPE_INPUT_METHOD) continue;
                Rect wr = new Rect();
                w.getBoundsInScreen(wr);
                // 화면 자판 전체가 떠 있으면 'A' 같은 글자 키를 잘못 누를 수 있어, 좁은 막대일 때만
                boolean small = wr.width() < real.x * 0.3f || wr.height() < real.y * 0.12f;
                AccessibilityNodeInfo root = w.getRoot();
                if (root == null) continue;
                AccessibilityNodeInfo hit = find(root, small);
                if (hit == null) continue;
                if (click(s, hit)) return true;
            }
        } catch (Throwable t) { Log.w(TAG, "lang button " + t); }
        return false;
    }

    private static AccessibilityNodeInfo find(AccessibilityNodeInfo root, boolean small) {
        AccessibilityNodeInfo byText = null;
        ArrayDeque<AccessibilityNodeInfo> q = new ArrayDeque<>();
        q.add(root);
        int n = 0;
        while (!q.isEmpty() && n++ < 400) {
            AccessibilityNodeInfo x = q.poll();
            if (x == null) continue;
            String d = x.getContentDescription() == null ? "" : x.getContentDescription().toString().toLowerCase(Locale.ROOT);
            String t = x.getText() == null ? "" : x.getText().toString().trim();
            String id = x.getViewIdResourceName() == null ? "" : x.getViewIdResourceName().toLowerCase(Locale.ROOT);
            if (d.contains("언어") || d.contains("한/영") || d.contains("language") || id.contains("lang")) return x;
            if (small && byText == null && (d.equals("한국어") || d.equals("영어") || d.equals("english") || d.equals("korean")
                    || t.equals("한") || t.equals("가") || t.equals("A") || t.equals("EN") || t.equals("En") || t.equals("영") || t.equals("KO") || t.equals("한/영")))
                byText = x;
            for (int i = 0; i < x.getChildCount(); i++) q.add(x.getChild(i));
        }
        return byText;
    }

    private static boolean click(AccessibilityService s, AccessibilityNodeInfo n) {
        for (AccessibilityNodeInfo x = n; x != null; x = x.getParent()) {
            if (x.isClickable()) return x.performAction(AccessibilityNodeInfo.ACTION_CLICK);
        }
        // 누를 수 있다고 표시가 안 된 단추 — 가운데를 톡 누름
        Rect r = new Rect();
        n.getBoundsInScreen(r);
        if (r.isEmpty()) return false;
        Path p = new Path();
        p.moveTo(r.exactCenterX(), r.exactCenterY());
        return s.dispatchGesture(new GestureDescription.Builder().addStroke(new GestureDescription.StrokeDescription(p, 0, 40)).build(), null, null);
    }

    // ───────── 메신저 Enter 보내기 ─────────

    /** 지금 글을 쓰는 곳이 카카오톡 입력창이고 글자가 있으면 그 화면의 '전송' 단추. 아니면 null(= Enter는 원래대로) */
    static AccessibilityNodeInfo chatSendButton(AccessibilityService s) {
        try {
            AccessibilityNodeInfo f = s.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
            if (f == null || f.getPackageName() == null || !CHAT.contains(f.getPackageName().toString()) || !f.isEditable()) return null;
            CharSequence t = f.getText();
            if (t == null || t.toString().trim().isEmpty()) return null;
            if (Build.VERSION.SDK_INT >= 26 && f.getHintText() != null && t.toString().contentEquals(f.getHintText())) return null; // 빈 칸의 안내 글
            AccessibilityNodeInfo root = f.getWindow() != null ? f.getWindow().getRoot() : s.getRootInActiveWindow();
            if (root == null) return null;
            AccessibilityNodeInfo byDesc = null;
            ArrayDeque<AccessibilityNodeInfo> q = new ArrayDeque<>();
            q.add(root);
            int n = 0;
            while (!q.isEmpty() && n++ < 1500) {
                AccessibilityNodeInfo x = q.poll();
                if (x == null) continue;
                String id = x.getViewIdResourceName() == null ? "" : x.getViewIdResourceName().toLowerCase(Locale.ROOT);
                String d = x.getContentDescription() == null ? "" : x.getContentDescription().toString().trim();
                if (x.isVisibleToUser() && x.isEnabled()) {
                    if (id.endsWith("id/send") || id.endsWith("send_button") || id.endsWith("btn_send") || id.endsWith("send_btn")) return x;
                    if (byDesc == null && (d.equals("전송") || d.equals("보내기") || d.equals("Send") || d.equals("메시지 전송"))) byDesc = x;
                }
                for (int i = 0; i < x.getChildCount(); i++) q.add(x.getChild(i));
            }
            return byDesc;
        } catch (Throwable t) { Log.w(TAG, "chat send " + t); return null; }
    }

    static void send(AccessibilityNodeInfo btn) {
        for (AccessibilityNodeInfo x = btn; x != null; x = x.getParent()) {
            if (x.isClickable()) { x.performAction(AccessibilityNodeInfo.ACTION_CLICK); return; }
        }
    }
}
