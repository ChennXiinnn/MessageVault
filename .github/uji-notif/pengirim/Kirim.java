package com.whatsapp;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Person;
import android.app.RemoteInput;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.drawable.Icon;
import android.util.Base64;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Aplikasi uji (lihat AndroidManifest.xml): memunculkan notifikasi bergaya percakapan seperti aplikasi chat pada umumnya.
 * am broadcast -n com.whatsapp/.Kirim --es chat ID --es judul64 .. --es nama64 .. --es teks64 .. [--ez grup true] [--ez baca true]
 * Pesan yang belum "dibaca" menumpuk di notifikasi yang sama, seperti di HP sungguhan.
 */
public class Kirim extends BroadcastReceiver {
    private static String b64(Intent i, String k) {
        String v = i.getStringExtra(k);
        return v == null ? "" : new String(Base64.decode(v, Base64.DEFAULT), java.nio.charset.StandardCharsets.UTF_8);
    }

    @Override
    public void onReceive(Context c, Intent i) {
        try {
            NotificationManager nm = c.getSystemService(NotificationManager.class);
            nm.createNotificationChannel(new NotificationChannel("group_chat", "Notifikasi grup", NotificationManager.IMPORTANCE_HIGH));
            String chat = i.getStringExtra("chat");
            SharedPreferences sp = c.getSharedPreferences("chat", 0);
            if (i.getBooleanExtra("baca", false)) {
                sp.edit().remove(chat).commit();
                nm.cancel(chat, 1);
                return;
            }
            boolean grup = i.getBooleanExtra("grup", true);
            String judul = b64(i, "judul64");
            JSONArray a = new JSONArray(sp.getString(chat, "[]"));
            a.put(new JSONObject().put("n", b64(i, "nama64")).put("t", b64(i, "teks64")).put("w", System.currentTimeMillis()));
            sp.edit().putString(chat, a.toString()).commit();

            Person saya = new Person.Builder().setName("Anda").setKey("saya").build();
            Notification.MessagingStyle s = new Notification.MessagingStyle(saya).setGroupConversation(grup);
            if (grup) s.setConversationTitle(a.length() > 1 ? judul + " (" + a.length() + " pesan)" : judul);
            for (int k = Math.max(0, a.length() - 25); k < a.length(); k++) {
                JSONObject m = a.getJSONObject(k);
                s.addMessage(new Notification.MessagingStyle.Message(m.getString("t"), m.getLong("w"),
                    new Person.Builder().setName(m.getString("n")).setKey(m.getString("n")).build()));
            }
            Intent buka = new Intent(c, Obrolan.class).putExtra("judul", judul).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            PendingIntent ketuk = PendingIntent.getActivity(c, chat.hashCode(), buka, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            PendingIntent daftar = PendingIntent.getActivity(c, 0, new Intent(c, Utama.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE);
            PendingIntent pi = PendingIntent.getBroadcast(c, chat.hashCode(), new Intent(c, Kirim.class), PendingIntent.FLAG_MUTABLE);
            Icon ikon = Icon.createWithResource("android", android.R.drawable.stat_notify_chat);
            Notification n = new Notification.Builder(c, "group_chat")
                .setSmallIcon(android.R.drawable.stat_notify_chat).setStyle(s).setCategory(Notification.CATEGORY_MESSAGE)
                .setGroup("pesan").setShortcutId(chat + (grup ? "@g.us" : "@s.whatsapp.net")).setShowWhen(true).setWhen(System.currentTimeMillis())
                .setContentIntent(ketuk)
                .addAction(new Notification.Action.Builder(ikon, "Balas", pi).addRemoteInput(new RemoteInput.Builder("balas").setLabel("Balas").build()).build())
                .addAction(new Notification.Action.Builder(ikon, "Tandai dibaca", pi).build())
                .build();
            nm.notify(chat, 1, n);
            nm.notify("ringkasan", 2, new Notification.Builder(c, "group_chat").setSmallIcon(android.R.drawable.stat_notify_chat)
                .setGroup("pesan").setGroupSummary(true).setContentIntent(daftar).setContentTitle("Pengirim Uji").setContentText(a.length() + " pesan baru").build());
        } catch (Exception e) {
            android.util.Log.e("UJI", "gagal", e);
        }
    }
}
