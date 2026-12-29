package com.whatsapp;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.util.Log;
import android.widget.TextView;

/** Satu chat di aplikasi uji: menulis judulnya di layar dan di logcat, supaya tesnya tahu chat mana yang benar-benar terbuka. */
public class Obrolan extends Activity {
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        tampil(getIntent());
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        tampil(i);
    }

    private void tampil(Intent i) {
        TextView t = new TextView(this);
        t.setText("Chat uji: " + i.getStringExtra("judul"));
        t.setTextSize(24);
        t.setPadding(60, 200, 60, 60);
        setContentView(t);
        Log.i("UJI", "BUKA|" + i.getStringExtra("judul"));
    }
}
