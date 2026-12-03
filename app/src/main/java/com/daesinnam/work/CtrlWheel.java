package com.daesinnam.work;

import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.webkit.WebView;

import java.util.Locale;

/**
 * Ctrl + 마우스 휠 확대 · 축소 (1.0.14).
 *
 * <p>PC에서는 한글 · 엑셀 등에서 Ctrl을 누른 채 휠을 돌려 확대 · 축소하는데, 안드로이드 WebView는 이 입력을 페이지에
 * 넘기지 않고 자체 화면 확대로 처리하려 합니다(덜누름 워크는 그 확대를 꺼 두어 아무 일도 일어나지 않았음).
 * DeX · 마우스에서 Ctrl+휠이 들어오면 가로채, 페이지의 {@code window.__dnCtrlWheel(x, y, 밀도, 휠 값)} 으로 넘겨
 * 마우스 아래 편집기가 Ctrl+휠(확대 · 축소)로 받게 합니다. 함수가 없는 페이지에서는 아무것도 하지 않습니다.</p>
 */
final class CtrlWheel {
    private CtrlWheel() {}

    static void install(WebView web) {
        final float density = web.getResources().getDisplayMetrics().density;
        web.setOnGenericMotionListener((v, e) -> {
            if (e.getAction() != MotionEvent.ACTION_SCROLL) return false;
            if (!e.isFromSource(InputDevice.SOURCE_CLASS_POINTER)) return false;
            if ((e.getMetaState() & KeyEvent.META_CTRL_ON) == 0) return false;
            float vs = e.getAxisValue(MotionEvent.AXIS_VSCROLL);
            if (vs == 0f) return true;   // 가로 휠 등: 확대가 아니므로 먹기만 함
            String js = String.format(Locale.ROOT,
                    "window.__dnCtrlWheel && window.__dnCtrlWheel(%.1f,%.1f,%.4f,%.3f)",
                    e.getX(), e.getY(), density, vs);
            web.evaluateJavascript(js, null);
            return true;
        });
    }
}
