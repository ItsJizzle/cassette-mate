package app.cassettemate.media

import android.service.notification.NotificationListenerService

/**
 * Exists only so Android lets us read other apps' media sessions (viewer mode).
 * Notification contents are never read or stored.
 */
class MediaListenerService : NotificationListenerService()
