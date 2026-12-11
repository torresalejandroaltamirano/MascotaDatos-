package cl.mascotadatos.app;

import android.app.AlarmManager;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;

import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.Map;

public final class PetReminderReceiver extends BroadcastReceiver {
    public static final String ACTION_PREFIX = "cl.mascotadatos.app.PET_REMINDER.";
    private static final String PREFS = "pet_health_reminders";
    private static final String ENTRY_PREFIX = "reminder_";
    private static final String CHANNEL_ID = "pet_health_reminders";
    private static final String CHANNEL_NAME = "Salud de mascotas";

    public static void schedule(Context context, int id, long atMillis, String title, String body) {
        if (id <= 0) return;
        if (atMillis <= System.currentTimeMillis()) {
            cancel(context, id);
            return;
        }

        JSONObject saved = new JSONObject();
        try {
            saved.put("at", atMillis);
            saved.put("title", safe(title, 120));
            saved.put("body", safe(body, 240));
        } catch (JSONException ignored) {
            return;
        }

        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        prefs.edit().putString(ENTRY_PREFIX + id, saved.toString()).apply();
        setAlarm(context, id, atMillis, title, body);
    }

    public static void cancel(Context context, int id) {
        if (id <= 0) return;
        AlarmManager manager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (manager != null) manager.cancel(pendingIntent(context, id, 0, "", ""));
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().remove(ENTRY_PREFIX + id).apply();
    }

    private static void setAlarm(Context context, int id, long atMillis, String title, String body) {
        AlarmManager manager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (manager == null) return;
        PendingIntent pending = pendingIntent(context, id, atMillis, title, body);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, pending);
        } else {
            manager.set(AlarmManager.RTC_WAKEUP, atMillis, pending);
        }
    }

    private static PendingIntent pendingIntent(Context context, int id, long atMillis, String title, String body) {
        Intent intent = new Intent(context, PetReminderReceiver.class)
                .setAction(ACTION_PREFIX + id)
                .putExtra("id", id)
                .putExtra("title", safe(title, 120))
                .putExtra("body", safe(body, 240));
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) flags |= PendingIntent.FLAG_IMMUTABLE;
        return PendingIntent.getBroadcast(context, id, intent, flags);
    }

    @Override public void onReceive(Context context, Intent intent) {
        if (intent == null) return;
        String action = intent.getAction();
        if (Intent.ACTION_BOOT_COMPLETED.equals(action)
                || Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)) {
            restore(context);
            return;
        }
        if (action == null || !action.startsWith(ACTION_PREFIX)) return;

        int id = intent.getIntExtra("id", 0);
        String title = safe(intent.getStringExtra("title"), 120);
        String body = safe(intent.getStringExtra("body"), 240);
        if (id <= 0) return;

        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().remove(ENTRY_PREFIX + id).apply();
        showNotification(context, id, title, body);
    }

    private static void restore(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        for (Map.Entry<String, ?> entry : prefs.getAll().entrySet()) {
            if (!entry.getKey().startsWith(ENTRY_PREFIX) || !(entry.getValue() instanceof String)) continue;
            int id;
            try {
                id = Integer.parseInt(entry.getKey().substring(ENTRY_PREFIX.length()));
                JSONObject data = new JSONObject((String) entry.getValue());
                long at = data.optLong("at", 0L);
                String title = safe(data.optString("title"), 120);
                String body = safe(data.optString("body"), 240);
                if (at > System.currentTimeMillis()) setAlarm(context, id, at, title, body);
                else prefs.edit().remove(entry.getKey()).apply();
            } catch (Exception ignored) {
                prefs.edit().remove(entry.getKey()).apply();
            }
        }
    }

    private static void showNotification(Context context, int id, String title, String body) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                != android.content.pm.PackageManager.PERMISSION_GRANTED) return;

        NotificationManager manager = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager == null) return;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID, CHANNEL_NAME, NotificationManager.IMPORTANCE_DEFAULT);
            channel.setDescription("Avisos de vacunas y controles de salud");
            manager.createNotificationChannel(channel);
        }

        Intent open = new Intent(context, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) flags |= PendingIntent.FLAG_IMMUTABLE;
        PendingIntent tap = PendingIntent.getActivity(context, id, open, flags);

        NotificationCompat.Builder notification = new NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_launcher)
                .setContentTitle(title.isEmpty() ? "Recordatorio de salud" : title)
                .setContentText(body.isEmpty() ? "Revisa el registro de tu mascota." : body)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(body))
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setAutoCancel(true)
                .setContentIntent(tap);

        try {
            NotificationManagerCompat.from(context).notify(id, notification.build());
        } catch (SecurityException ignored) {
            // La persona puede revocar el permiso después de programar el aviso.
        }
    }

    private static String safe(String value, int maxLength) {
        if (value == null) return "";
        String clean = value.trim();
        return clean.length() <= maxLength ? clean : clean.substring(0, maxLength);
    }
}
