package com.messagevault.ujipendengar;

import android.app.Notification;
import android.os.Bundle;
import android.os.Parcelable;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import android.util.Log;

public class Dengar extends NotificationListenerService {
    @Override
    public void onListenerConnected() { Log.i("UJI", "TERSAMBUNG"); }

    @Override
    public void onNotificationPosted(StatusBarNotification s) {
        if (!"com.whatsapp".equals(s.getPackageName())) return;
        Notification n = s.getNotification();
        Bundle x = n.extras;
        StringBuilder b = new StringBuilder("TERIMA|tag=" + s.getTag() + "|judul=" + x.getCharSequence(Notification.EXTRA_TITLE)
            + "|teks=" + x.getCharSequence(Notification.EXTRA_TEXT) + "|percakapan=" + x.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)
            + "|grup=" + x.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION) + "|pintasan=" + n.getShortcutId()
            + "|ringkasan=" + ((n.flags & Notification.FLAG_GROUP_SUMMARY) != 0) + "|kategori=" + n.category);
        Parcelable[] m = x.getParcelableArray(Notification.EXTRA_MESSAGES);
        if (m != null) for (Notification.MessagingStyle.Message q : Notification.MessagingStyle.Message.getMessagesFromBundleArray(m))
            b.append("|pesan=[").append(q.getSenderPerson() == null ? null : q.getSenderPerson().getName()).append("] ").append(q.getText());
        Log.i("UJI", b.toString().replace("\n", "\\n"));
    }
}
