package com.example.simonikakarsa.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.example.simonikakarsa.network.PresensiItem

class LocalDatabaseHelper(context: Context) :
    SQLiteOpenHelper(context, "simonika_local.db", null, 1) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE riwayat_presensi (
                id INTEGER PRIMARY KEY,
                date TEXT NOT NULL,
                time TEXT NOT NULL,
                type TEXT NOT NULL,
                jarak_meter INTEGER,
                is_in_radius INTEGER,
                is_terlambat INTEGER NOT NULL,
                keterangan TEXT
            )
            """.trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        db.execSQL("DROP TABLE IF EXISTS riwayat_presensi")
        onCreate(db)
    }

    fun simpanCachePresensi(items: List<PresensiItem>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("riwayat_presensi", null, null)
            for (item in items) {
                val values = ContentValues().apply {
                    put("id", item.id)
                    put("date", item.date)
                    put("time", item.time)
                    put("type", item.type)
                    put("jarak_meter", item.jarakMeter)
                    if (item.isInRadius == null) {
                        putNull("is_in_radius")
                    } else {
                        put("is_in_radius", if (item.isInRadius) 1 else 0)
                    }
                    put("is_terlambat", if (item.isTerlambat) 1 else 0)
                    put("keterangan", item.keterangan)
                }
                db.insert("riwayat_presensi", null, values)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun clearCache() {
        writableDatabase.delete("riwayat_presensi", null, null)
    }

    fun getCachePresensi(): List<PresensiItem> {
        val list = mutableListOf<PresensiItem>()
        val cursor = readableDatabase.rawQuery(
            "SELECT * FROM riwayat_presensi ORDER BY date DESC, time DESC",
            null
        )
        cursor.use {
            val idxId = it.getColumnIndexOrThrow("id")
            val idxDate = it.getColumnIndexOrThrow("date")
            val idxTime = it.getColumnIndexOrThrow("time")
            val idxType = it.getColumnIndexOrThrow("type")
            val idxJarak = it.getColumnIndexOrThrow("jarak_meter")
            val idxRadius = it.getColumnIndexOrThrow("is_in_radius")
            val idxTerlambat = it.getColumnIndexOrThrow("is_terlambat")
            val idxKet = it.getColumnIndexOrThrow("keterangan")

            while (it.moveToNext()) {
                list.add(
                    PresensiItem(
                        id = it.getInt(idxId),
                        date = it.getString(idxDate),
                        time = it.getString(idxTime),
                        type = it.getString(idxType),
                        jarakMeter = if (it.isNull(idxJarak)) null else it.getInt(idxJarak),
                        isInRadius = if (it.isNull(idxRadius)) null else it.getInt(idxRadius) == 1,
                        isTerlambat = it.getInt(idxTerlambat) == 1,
                        keterangan = it.getString(idxKet)
                    )
                )
            }
        }
        return list
    }
}