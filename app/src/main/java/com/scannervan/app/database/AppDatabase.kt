package com.scannervan.app.database

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [
        ScanSessionEntity::class,
        ObservationEntity::class,
        SweepRecordEntity::class,
        InspectionNoteEntity::class,
        CalibrationProfileEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun sessionDao(): SessionDao
    abstract fun observationDao(): ObservationDao
    abstract fun sweepRecordDao(): SweepRecordDao
    abstract fun noteDao(): NoteDao
    abstract fun calibrationDao(): CalibrationDao
}
