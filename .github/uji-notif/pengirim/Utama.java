package com.whatsapp;

import android.app.Activity;
import android.os.Bundle;
import android.util.Log;
import android.widget.TextView;

/** Halaman depan aplikasi uji. */
public class Utama extends Activity {
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        TextView t = new TextView(this);
        t.setText("Daftar chat uji");
        t.setTextSize(24);
        t.setPadding(60, 200, 60, 60);
        setContentView(t);
        Log.i("UJI", "BUKA|daftar");
    }
}
