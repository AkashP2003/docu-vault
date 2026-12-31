package com.docuvault.reminder;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import androidx.core.app.NotificationManagerCompat;
import com.docuvault.ReminderReceiver;
import com.docuvault.data.database.DocuVaultDatabase;
import com.docuvault.data.entity.Document;
import com.docuvault.data.entity.Product;
import com.docuvault.data.entity.Reminder;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Keeps Android's alarms in step with the database. Each item has at most one pending
 * alarm, for its next stage. All methods read the database: call them off the main thread.
 */
public final class ReminderScheduler {
    public static final String EXTRA_CODE = "id";
    private static final String STATE = "reminder_schedule";
    private static final String KNOWN = "known_codes";

    /** Something with a date that the user wants to hear about. */
    public static final class Item {
        public final int code;
        public final String kind, title, date, time;
        private final int[] stages;

        Item(int code, String kind, String title, String date, String time, int[] stages) {
            this.code = code; this.kind = kind; this.title = title;
            this.date = date; this.time = time; this.stages = stages;
        }
    }

    private ReminderScheduler() { }

    /** Schedules new and changed items and cancels deleted or completed ones. */
    public static synchronized void sync(Context context) {
        SharedPreferences state = context.getSharedPreferences(STATE, Context.MODE_PRIVATE);
        Set<String> removed = new HashSet<>(state.getStringSet(KNOWN, new HashSet<>()));
        Set<String> known = new HashSet<>();
        SharedPreferences.Editor editor = state.edit();
        long now = System.currentTimeMillis();
        for (Item item : items(context)) {
            String code = String.valueOf(item.code);
            known.add(code);
            removed.remove(code);
            long at = ReminderPlan.chooseTrigger(item.date, item.time, item.stages, state.getLong(code, 0), now);
            if (at < 0) { cancelAlarm(context, item.code); editor.remove(code); }
            else { setAlarm(context, item.code, Math.max(at, now)); editor.putLong(code, at); }
        }
        for (String code : removed) {
            int value = Integer.parseInt(code);
            cancelAlarm(context, value);
            NotificationManagerCompat.from(context).cancel(value);
            editor.remove(code);
        }
        editor.putStringSet(KNOWN, known).apply();
    }

    /** Called when an alarm fires: returns the item if it still exists, and plans its next stage. */
    public static synchronized Item deliver(Context context, int code) {
        for (Item item : items(context)) {
            if (item.code != code) continue;
            SharedPreferences.Editor editor = context.getSharedPreferences(STATE, Context.MODE_PRIVATE).edit();
            long next = ReminderPlan.nextTrigger(item.date, item.time, item.stages, System.currentTimeMillis());
            String key = String.valueOf(code);
            if (next < 0) editor.remove(key);
            else { setAlarm(context, code, next); editor.putLong(key, next); }
            editor.apply();
            return item;
        }
        return null;
    }

    private static List<Item> items(Context context) {
        DocuVaultDatabase database = DocuVaultDatabase.getInstance(context);
        // MainActivity.getPreferences() stores the Settings choice under the class name.
        int[] expiry = ReminderPlan.expiryStages(context.getSharedPreferences("MainActivity", Context.MODE_PRIVATE)
                .getInt("expiry_stage_option", 0));
        List<Item> items = new ArrayList<>();
        for (Document document : database.documentDao().getAll())
            if (hasText(document.expiryDate))
                items.add(new Item(200000 + (int) document.id * 10, "document", document.title,
                        document.expiryDate, "09:00", expiry));
        for (Product product : database.productDao().getAll())
            if (hasText(product.warrantyExpiry))
                items.add(new Item(500000 + (int) product.id * 10, "warranty", product.name,
                        product.warrantyExpiry, product.warrantyReminderTime, expiry));
        for (Reminder reminder : database.reminderDao().getAll())
            if (!reminder.completed)
                items.add(new Item((int) reminder.id, "reminder", reminder.title,
                        reminder.reminderDate, reminder.reminderTime, ReminderPlan.reminderStages()));
        return items;
    }

    private static boolean hasText(String value) { return value != null && !value.isEmpty(); }

    private static void setAlarm(Context context, int code, long at) {
        AlarmManager alarms = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (alarms == null) return;
        Intent intent = new Intent(context, ReminderReceiver.class).putExtra(EXTRA_CODE, code);
        alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, PendingIntent.getBroadcast(context, code, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
    }

    private static void cancelAlarm(Context context, int code) {
        PendingIntent pending = PendingIntent.getBroadcast(context, code, new Intent(context, ReminderReceiver.class),
                PendingIntent.FLAG_NO_CREATE | PendingIntent.FLAG_IMMUTABLE);
        if (pending == null) return;
        AlarmManager alarms = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (alarms != null) alarms.cancel(pending);
        pending.cancel();
    }
}
