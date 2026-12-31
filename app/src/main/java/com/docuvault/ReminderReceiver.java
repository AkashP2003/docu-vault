package com.docuvault;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.app.AlarmManager;
import android.app.PendingIntent;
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
        int id=intent.getIntExtra("id",1);
        try { NotificationManagerCompat.from(context).notify(id, notification.build()); }
        catch (SecurityException ignored) { }
        long expiry=intent.getLongExtra("expiry_at",0);int hours=intent.getIntExtra("interval_hours",0);
        if(expiry>System.currentTimeMillis()&&hours>0){
            long next=System.currentTimeMillis()+hours*60L*60L*1000L;
            if(next<=expiry){
                Intent again=new Intent(context,ReminderReceiver.class).putExtra("title",intent.getStringExtra("title")).putExtra("id",id).putExtra("expiry_at",expiry).putExtra("interval_hours",hours);
                PendingIntent pending=PendingIntent.getBroadcast(context,id,again,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
                AlarmManager alarms=(AlarmManager)context.getSystemService(Context.ALARM_SERVICE);
                if(alarms!=null)alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,next,pending);
            }
        }
    }
}
