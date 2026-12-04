package com.daesinnam.sagwa;

import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

/** 알림 센터: 알림 목록을 덜누름 사과 런처 알림 패널에 보여 주기 위해서만 씁니다 (저장 · 전송 없음). */
public class DexNotiService extends NotificationListenerService {
    static volatile DexNotiService instance;
    static volatile Runnable onChange;

    @Override public void onListenerConnected() { instance = this; fire(); }
    @Override public void onListenerDisconnected() { instance = null; fire(); }
    @Override public void onNotificationPosted(StatusBarNotification sbn) { fire(); }
    @Override public void onNotificationRemoved(StatusBarNotification sbn) { fire(); }
    @Override public void onInterruptionFilterChanged(int f) { fire(); }

    private static void fire() { Runnable r = onChange; if (r != null) r.run(); }
}
