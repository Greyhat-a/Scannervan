package com.scannervan.app.di

import android.content.Context
import androidx.room.Room
import com.scannervan.app.bluetooth.BluetoothScanner
import com.scannervan.app.database.AppDatabase
import com.scannervan.app.database.CalibrationDao
import com.scannervan.app.database.NoteDao
import com.scannervan.app.database.ObservationDao
import com.scannervan.app.database.SessionDao
import com.scannervan.app.database.SweepRecordDao
import com.scannervan.app.domain.BleSource
import com.scannervan.app.domain.WifiSource
import com.scannervan.app.wifi.WifiScanner
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): AppDatabase =
        Room.databaseBuilder(context, AppDatabase::class.java, "scanner_van.db")
            .fallbackToDestructiveMigration()
            .build()

    @Provides fun sessionDao(db: AppDatabase): SessionDao = db.sessionDao()
    @Provides fun observationDao(db: AppDatabase): ObservationDao = db.observationDao()
    @Provides fun sweepRecordDao(db: AppDatabase): SweepRecordDao = db.sweepRecordDao()
    @Provides fun noteDao(db: AppDatabase): NoteDao = db.noteDao()
    @Provides fun calibrationDao(db: AppDatabase): CalibrationDao = db.calibrationDao()
}

@Module
@InstallIn(SingletonComponent::class)
abstract class SourceModule {
    @Binds abstract fun bindBle(impl: BluetoothScanner): BleSource
    @Binds abstract fun bindWifi(impl: WifiScanner): WifiSource
}
