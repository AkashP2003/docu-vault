package com.docuvault;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import com.docuvault.data.database.DocuVaultDatabase;
import com.docuvault.reminder.ReminderPlan;
import com.docuvault.reminder.ReminderScheduler;

/** Shows due reminders, and restores alarms after a restart, app update or clock change. */
public class ReminderReceiver extends BroadcastReceiver {
    private static final String CHANNEL_ID = "docuvault_reminders";

    @Override public void onReceive(Context context, Intent intent) {
        Context app = context.getApplicationContext();
        // Alarms carry no action; the system broadcasts declared in the manifest do.
        boolean restore = intent.getAction() != null;
        int code = intent.getIntExtra(ReminderScheduler.EXTRA_CODE, -1);
        PendingResult result = goAsync();
        DocuVaultDatabase.DATABASE_EXECUTOR.execute(() -> {
            try {
                if (restore) ReminderScheduler.sync(app);
                else {
                    ReminderScheduler.Item item = ReminderScheduler.deliver(app, code);
                    if (item != null) show(app, item);
                }
            } catch (RuntimeException error) {
                android.util.Log.w("DocuVaultReminders", "Could not process a reminder", error);
            } finally {
                result.finish();
            }
        });
    }

    private void show(Context context, ReminderScheduler.Item item) {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel channel = new NotificationChannel(CHANNEL_ID, "DocuVault reminders", NotificationManager.IMPORTANCE_DEFAULT);
            channel.setDescription("Expiry dates and reminders you added");
            context.getSystemService(NotificationManager.class).createNotificationChannel(channel);
        }
        int days = ReminderPlan.daysUntil(item.date, System.currentTimeMillis());
        String when = ReminderPlan.relativeDay(days);
        String title, tab;
        if ("document".equals(item.kind)) {
            title = item.title + (days < 0 ? " expired " : " expires ") + when;
            tab = "documents";
        } else if ("warranty".equals(item.kind)) {
            title = item.title + (days < 0 ? " warranty ended " : " warranty ends ") + when;
            tab = "warranties";
        } else {
            title = item.title;
            tab = "reminders";
        }
        String text = "reminder".equals(item.kind) ? "Due " + when : "Tap to check the details";
        Intent open = new Intent(context, MainActivity.class).putExtra(MainActivity.EXTRA_OPEN_TAB, tab)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        NotificationCompat.Builder notification = new NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_vault)
                .setContentTitle(title)
                .setContentText(text)
                .setContentIntent(PendingIntent.getActivity(context, item.code, open,
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE))
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setAutoCancel(true)
                // Document names are not shown on a locked phone.
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE);
        try { NotificationManagerCompat.from(context).notify(item.code, notification.build()); }
        catch (SecurityException ignored) { }
    }
}
