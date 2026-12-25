package ca.stirlingelectrical.app;

import android.Manifest;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.bluetooth.BluetoothDevice;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationManager;
import android.os.Build;
import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public class TruckReceiver extends BroadcastReceiver {
    static final String QBT = "com.tsheets.android.hammerhead";

    @Override
    public void onReceive(Context ctx, Intent intent) {
        try {
            SharedPreferences p = ctx.getSharedPreferences("stirling", 0);
            String truck = p.getString("truck", "");
            if (truck.length() == 0) return;
            if (!okToday(ctx)) return;
            BluetoothDevice d = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
            if (d == null) return;
            String name = "";
            try { name = d.getName(); } catch (SecurityException e) { return; }
            String addr = "";
            try { addr = d.getAddress(); } catch (Exception e) {}
            if (name == null) name = "";
            if (!truck.equals(name) && !truck.equals(addr)) return;
            long now = System.currentTimeMillis();
            String a = intent.getAction();
            if (BluetoothDevice.ACTION_ACL_CONNECTED.equals(a)) {
                long last = p.getLong("lastIn", 0);
                if (now - last < 90L * 60 * 1000) return;
                p.edit().putLong("lastIn", now).apply();
                notifyQbt(ctx, 1, "🚚 In the truck", "Tap to clock in");
            } else if (BluetoothDevice.ACTION_ACL_DISCONNECTED.equals(a)) {
                float hl = p.getFloat("homeLat", 999f), hg = p.getFloat("homeLng", 999f);
                if (hl > 900f) return;
                Location best = lastLocation(ctx);
                if (best == null) return;
                float[] res = new float[1];
                Location.distanceBetween(hl, hg, best.getLatitude(), best.getLongitude(), res);
                if (res[0] > 400f) return;
                long last = p.getLong("lastOut", 0);
                if (now - last < 90L * 60 * 1000) return;
                p.edit().putLong("lastOut", now).apply();
                notifyQbt(ctx, 2, "🏠 You're home", "Tap to clock out");
            }
        } catch (Exception e) {
        }
    }

    static boolean okToday(Context ctx) {
        SharedPreferences p = ctx.getSharedPreferences("stirling", 0);
        String today = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
        String hol = "," + p.getString("holidays", "") + ",";
        if (hol.contains("," + today + ",")) return false;
        if (!p.contains("workdays")) return true;
        String wd = "," + p.getString("workdays", "") + ",";
        return wd.contains("," + today + ",");
    }

    static Location lastLocation(Context ctx) {
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED
            && ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) return null;
        LocationManager lm = (LocationManager) ctx.getSystemService(Context.LOCATION_SERVICE);
        Location best = null;
        for (String pr : new String[] { LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER }) {
            try {
                Location l = lm.getLastKnownLocation(pr);
                if (l != null && (best == null || l.getTime() > best.getTime())) best = l;
            } catch (Exception e) {}
        }
        if (best != null && System.currentTimeMillis() - best.getTime() > 30L * 60 * 1000) return null;
        return best;
    }

    static void notifyQbt(Context ctx, int id, String title, String text) {
        NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel("clock", "Clock in / out", NotificationManager.IMPORTANCE_HIGH);
            nm.createNotificationChannel(ch);
        }
        ctx.getSharedPreferences("stirling", 0).edit().putString("pending", id == 2 ? "clockout" : "clockin").apply();
        Intent open = new Intent(ctx, MainActivity.class);
        open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent pi = PendingIntent.getActivity(ctx, id, open, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        NotificationCompat.Builder b = new NotificationCompat.Builder(ctx, "clock")
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(title)
            .setContentText(text)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pi);
        try { nm.notify(id, b.build()); } catch (SecurityException e) {}
    }
}
