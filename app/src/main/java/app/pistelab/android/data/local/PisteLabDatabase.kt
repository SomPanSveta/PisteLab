package app.pistelab.android.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import app.pistelab.android.data.local.dao.OsmAreaCacheDao
import app.pistelab.android.data.local.dao.SessionSegmentDao
import app.pistelab.android.data.local.dao.SkiSessionDao
import app.pistelab.android.data.local.dao.TrackPointDao
import app.pistelab.android.data.local.entity.OsmAreaCacheEntity
import app.pistelab.android.data.local.entity.SessionSegmentEntity
import app.pistelab.android.data.local.entity.SkiSessionEntity
import app.pistelab.android.data.local.entity.TrackPointEntity

@Database(
    entities = [
        SkiSessionEntity::class,
        TrackPointEntity::class,
        SessionSegmentEntity::class,
        OsmAreaCacheEntity::class
    ],
    version = 1,
    exportSchema = true
)
abstract class PisteLabDatabase : RoomDatabase() {

    abstract fun skiSessionDao(): SkiSessionDao

    abstract fun trackPointDao(): TrackPointDao

    abstract fun sessionSegmentDao(): SessionSegmentDao

    abstract fun osmAreaCacheDao(): OsmAreaCacheDao

    companion object {
        const val DATABASE_NAME = "pistelab.db"
    }
}
