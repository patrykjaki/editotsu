package ani.dantotsu.widgets.upcoming

import android.content.Intent
import android.widget.RemoteViewsService

class UpcomingRemoteViewsService : RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory = UpcomingRemoteViewsFactory(applicationContext)
}
