package ca.stirlingelectrical.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.location.Location;
import android.os.Build;
import android.os.IBinder;
import android.os.Looper;
import androidx.core.app.NotificationCompat;
import com.google.android.gms.location.FusedLocationProviderClient;
import com.google.android.gms.location.LocationCallback;
import com.google.android.gms.location.LocationRequest;
import com.google.android.gms.location.LocationResult;
import com.google.android.gms.location.LocationServices;
import com.google.android.gms.location.Priority;
import java.io.File;
import java.io.FileWriter;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** While clocked in: keeps a route trail (time, lat, lng, accuracy) in a file per day. */
public class TrackService extends Service {
    private FusedLocationProviderClient fc;
    private LocationCallback cb;

    static File dayFile(Context ctx, String day) {
        return new File(ctx.getFilesDir(), "track-" + day + ".csv");
    }

    static String today() {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
    }

    static void append(Context ctx, Location l) {
        try {
            FileWriter w = new FileWriter(dayFile(ctx, today()), true);
            w.write(l.getTime() + "," + l.getLatitude() + "," + l.getLongitude() + "," + Math.round(l.getAccuracy()) + "\n");
            w.close();
        } catch (Exception e) {}
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(new NotificationChannel("track", "Clocked in", NotificationManager.IMPORTANCE_LOW));
        Intent open = new Intent(this, MainActivity.class);
        PendingIntent pi = PendingIntent.getActivity(this, 5, open, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        String label = intent != null ? intent.getStringExtra("label") : null;
        Notification n = new NotificationCompat.Builder(this, "track")
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setContentTitle("⏱ Clocked in" + (label != null && label.length() > 0 ? " — " + label : ""))
            .setContentText("Keeping your route for today's time sheet")
            .setOngoing(true).setContentIntent(pi).build();
        if (Build.VERSION.SDK_INT >= 29) startForeground(42, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION);
        else startForeground(42, n);
        if (fc == null) {
            fc = LocationServices.getFusedLocationProviderClient(this);
            cb = new LocationCallback() {
                @Override
                public void onLocationResult(LocationResult r) {
                    for (Location l : r.getLocations()) append(TrackService.this, l);
                }
            };
            try {
                LocationRequest req = new LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 30000)
                    .setMinUpdateDistanceMeters(25).setMinUpdateIntervalMillis(15000).build();
                fc.requestLocationUpdates(req, cb, Looper.getMainLooper());
            } catch (SecurityException e) {}
        }
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        try { if (fc != null && cb != null) fc.removeLocationUpdates(cb); } catch (Exception e) {}
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent i) { return null; }
}
