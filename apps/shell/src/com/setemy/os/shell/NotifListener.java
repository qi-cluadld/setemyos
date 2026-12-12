package com.setemy.os.shell;

import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

/** Publishes the active notification set to the SetemyOS shade. */
public class NotifListener extends NotificationListenerService {

    private static volatile NotifListener instance;

    @Override
    public void onListenerConnected() {
        super.onListenerConnected();
        instance = this;
    }

    @Override
    public void onListenerDisconnected() {
        if (instance == this) instance = null;
        super.onListenerDisconnected();
    }

    @Override
    public void onDestroy() {
        if (instance == this) instance = null;
        super.onDestroy();
    }

    static StatusBarNotification[] snapshot() {
        NotifListener l = instance;
        if (l == null) return null;
        try {
            return l.getActiveNotifications();
        } catch (Exception e) {
            return null;
        }
    }

    static void clearAll() {
        NotifListener l = instance;
        if (l == null) return;
        try {
            l.cancelAllNotifications();
        } catch (Exception ignored) {
        }
    }
}
