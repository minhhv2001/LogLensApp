package vn.loglens.app.monitor;

import android.content.Context;

/**
 * Server read state is personal; local acknowledgements cover a temporarily disconnected request.
 */
public final class IncidentReadState {
    private IncidentReadState() {
    }

    public static boolean read(Context context, Incident incident) {
        String scope = ServerConfig.notificationScope(context);
        return incident.read && scope.equals(incident.readScope)
                || NotificationReadQueue.wasViewed(context, scope,
                incident.remoteId.isEmpty() ? incident.id : incident.remoteId);
    }
}
