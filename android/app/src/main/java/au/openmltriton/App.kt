package au.openmltriton

import android.app.Application
import au.openmltriton.data.Manuals
import au.openmltriton.data.Store
import au.openmltriton.drive.DriveEngine
import org.mapsforge.map.android.graphics.AndroidGraphicFactory

class App : Application() {
    lateinit var store: Store
        private set
    lateinit var engine: DriveEngine
        private set

    lateinit var manuals: Manuals
        private set

    override fun onCreate() {
        super.onCreate()
        AndroidGraphicFactory.createInstance(this)
        store = Store(this)
        manuals = Manuals(this)
        engine = DriveEngine(this, store)
    }
}
