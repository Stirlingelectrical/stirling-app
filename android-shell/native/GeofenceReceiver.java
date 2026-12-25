package ca.stirlingelectrical.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import com.google.android.gms.location.Geofence;
import com.google.android.gms.location.GeofencingEvent;
import java.util.List;

public class GeofenceReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context ctx, Intent intent) {
        try {
            GeofencingEvent ev = GeofencingEvent.fromIntent(intent);
            if (ev == null || ev.hasError()) return;
            if (!TruckReceiver.okToday(ctx)) return;
            if (ev.getGeofenceTransition() != Geofence.GEOFENCE_TRANSITION_ENTER) return;
            List<Geofence> L = ev.getTriggeringGeofences();
            if (L == null || L.isEmpty()) return;
            String id = L.get(0).getRequestId();
            SharedPreferences p = ctx.getSharedPreferences("stirling", 0);
            String name = p.getString("site_" + id, id);
            long now = System.currentTimeMillis();
            long last = p.getLong("siteAt_" + id, 0);
            if (now - last < 6L * 3600 * 1000) return;
            p.edit().putLong("siteAt_" + id, now).apply();
            TruckReceiver.notifyQbt(ctx, 10 + (Math.abs(id.hashCode()) % 1000), "📍 At " + name, "Tap to clock in on QuickBooks Time");
        } catch (Exception e) {
        }
    }
}
