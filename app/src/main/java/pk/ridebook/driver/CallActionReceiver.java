package pk.ridebook.driver;

import android.app.NotificationManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public class CallActionReceiver extends BroadcastReceiver {
    public static final String ACTION_DECLINE_CALL = "pk.ridebook.driver.ACTION_DECLINE_CALL";
    public static final int CALL_NOTIF_ID = 7701;

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null) return;
        String action = intent.getAction();
        if (!ACTION_DECLINE_CALL.equals(action)) return;

        NotificationManager manager = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager != null) {
            manager.cancel(CALL_NOTIF_ID);
        }

        String code = intent.getStringExtra("booking_code");
        if (code == null || code.isEmpty()) return;

        Intent notifyMain = new Intent(context, MainActivity.class);
        notifyMain.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        notifyMain.putExtra("rb_decline_call_code", code);
        try {
            context.startActivity(notifyMain);
        } catch (Exception ignored) {
        }
    }
}
