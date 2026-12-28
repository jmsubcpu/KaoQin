package com.work.kaoqin.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

class DbHelper(context: Context) : SQLiteOpenHelper(context, "kaoqin.db", null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE punches(id INTEGER PRIMARY KEY AUTOINCREMENT, date TEXT NOT NULL, slot INTEGER NOT NULL, time INTEGER NOT NULL, photo TEXT, source TEXT NOT NULL DEFAULT 'NORMAL')")
        db.execSQL("CREATE INDEX idx_punches_date ON punches(date)")
        db.execSQL("CREATE TABLE day_meta(date TEXT PRIMARY KEY, shift TEXT NOT NULL, season TEXT NOT NULL, times TEXT NOT NULL)")
        db.execSQL("CREATE TABLE absences(date TEXT NOT NULL, segment INTEGER NOT NULL, reason TEXT NOT NULL, note TEXT NOT NULL DEFAULT '', PRIMARY KEY(date, segment))")
        db.execSQL("CREATE TABLE holidays(date TEXT PRIMARY KEY, name TEXT NOT NULL, is_off INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE overrides(date TEXT PRIMARY KEY, is_workday INTEGER NOT NULL)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
    }
}