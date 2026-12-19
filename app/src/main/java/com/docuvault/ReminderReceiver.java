package com.docuvault;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;

public class ReminderReceiver extends BroadcastReceiver {
    private static final String CHANNEL_ID = "docuvault_reminders";

    @Override public void onReceive(Context context, Intent intent) {
        NotificationManager manager = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel channel = new NotificationChannel(CHANNEL_ID, "DocuVault reminders", NotificationManager.IMPORTANCE_DEFAULT);
            channel.setDescription("Dates you asked DocuVault to remind you about");
            manager.createNotificationChannel(channel);
        }
        NotificationCompat.Builder notification = new NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_vault)
                .setContentTitle("DocuVault reminder")
                .setContentText(intent.getStringExtra("title"))
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setAutoCancel(true);
        try { NotificationManagerCompat.from(context).notify(intent.getIntExtra("id", 1), notification.build()); }
        catch (SecurityException ignored) { }
    }
}
