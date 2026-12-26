package io.github.axon05.gleisbuch.app.autopilot

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.le.AdvertiseCallback
import android.bluetooth.le.AdvertiseData
import android.bluetooth.le.AdvertiseSettings
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.ParcelUuid
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import java.nio.ByteBuffer
import kotlin.random.Random
import kotlin.time.Instant

/**
 * Mitfahrer per Bluetooth Low Energy (docs/DEVELOPERS.md): Jedes Handy mit Autopilot sendet leise,
 * worin es zu sitzen glaubt, und hört, was die anderen senden. Keine Verbindung, kein Server, kein Konto: nur
 * 10 Byte in der Luft, die alle 10 Minuten anders aussehen.
 *
 * Inhalt der Meldung (Service-Daten unter [SERVICE]): Version (1 Byte), zufällige Kennung dieses Handys (4 Byte,
 * neu alle 10 Minuten), Kennung der Fahrt ([RideModel.tripTag], 4 Byte), Sicherheit in Prozent (1 Byte).
 * Sendeleistung niedrig: reicht durch einen Wagen, nicht bis zum Nachbargleis. Meistens.
 */
class BleCoRiders(private val context: Context, private val now: () -> Instant) {
    private val adapter get() = context.getSystemService(BluetoothManager::class.java)?.adapter

    /** Darf und kann dieses Handy senden und hören? */
    fun available(): Boolean {
        val a = adapter ?: return false
        if (!a.isEnabled) return false
        return permissions().all { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
    }

    // Zufällige Kennung, neu alle 10 Minuten mit eigenem Versatz: Niemand kann ein Handy über eine Fahrt hinweg verfolgen.
    private val phase = Random.nextLong(600)
    private var idBucket = -1L
    private var peerId = 0

    private fun myId(t: Instant): Int {
        val b = (t.epochSeconds + phase) / 600
        if (b != idBucket) {
            idBucket = b
            peerId = Random.nextInt()
        }
        return peerId
    }

    private var advertising: AdvertiseCallback? = null
    private var sending: Pair<Int, Int>? = null

    /**
     * Fahrt [tag] mit Sicherheit [confidence] senden; null hört auf. Wiederholt sich Kennung und Inhalt, bleibt
     * die laufende Meldung stehen: Neu starten kostet Akku und lässt den Empfang kurz stocken.
     */
    @SuppressLint("MissingPermission")
    fun advertise(tag: Int?, confidence: Double) {
        if (!available()) return stop()
        val t = now()
        val id = myId(t)
        if (tag == null) return stopAdvertising()
        val key = id to tag
        if (key == sending && advertising != null) return
        stopAdvertising()
        val advertiser = adapter?.bluetoothLeAdvertiser ?: return
        val payload = ByteBuffer.allocate(10).put(VERSION).putInt(id).putInt(tag)
            .put((confidence.coerceIn(0.0, 1.0) * 100).toInt().toByte()).array()
        val settings = AdvertiseSettings.Builder()
            .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_POWER)
            .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_LOW)
            .setConnectable(false)
            .build()
        val data = AdvertiseData.Builder()
            .setIncludeDeviceName(false)
            .setIncludeTxPowerLevel(false)
            .addServiceData(ParcelUuid(SERVICE), payload)
            .build()
        val callback = object : AdvertiseCallback() {
            override fun onStartFailure(errorCode: Int) {
                Trace.event("ble.advertise", "ok" to false, "error" to errorCode)
            }
        }
        runCatching { advertiser.startAdvertising(settings, data, callback) }
            .onSuccess { advertising = callback; sending = key; Trace.event("ble.advertise", "ok" to true, "confidence" to confidence) }
            .onFailure { Trace.event("ble.advertise", "ok" to false, "error" to it.javaClass.simpleName) }
    }

    @SuppressLint("MissingPermission")
    private fun stopAdvertising() {
        val cb = advertising ?: return
        runCatching { adapter?.bluetoothLeAdvertiser?.stopAdvertising(cb) }
        advertising = null
        sending = null
    }

    fun stop() = stopAdvertising()

    /** Meldungen anderer Handys, solange gesammelt wird. Eigene Meldungen hört das Handy nicht. */
    @SuppressLint("MissingPermission")
    fun adverts(): Flow<PeerAdvert> = callbackFlow {
        val scanner = adapter?.bluetoothLeScanner
        if (!available() || scanner == null) {
            Trace.event("ble.scan", "ok" to false, "reason" to "unavailable")
            close()
            return@callbackFlow
        }
        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                parse(result)?.let { trySend(it) }
            }

            override fun onBatchScanResults(results: MutableList<ScanResult>) {
                results.forEach { r -> parse(r)?.let { trySend(it) } }
            }

            override fun onScanFailed(errorCode: Int) {
                Trace.event("ble.scan", "ok" to false, "error" to errorCode)
            }
        }
        val filter = ScanFilter.Builder().setServiceData(ParcelUuid(SERVICE), byteArrayOf(VERSION), byteArrayOf(-1)).build()
        // Sparsam hören: Ein Mitfahrer muss ohnehin 5 Minuten bleiben, da reicht alle paar Sekunden ein Ohr.
        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_POWER).setReportDelay(10_000).build()
        runCatching { scanner.startScan(listOf(filter), settings, callback) }
            .onSuccess { Trace.event("ble.scan", "ok" to true) }
            .onFailure { Trace.event("ble.scan", "ok" to false, "error" to it.javaClass.simpleName); close() }
        awaitClose { runCatching { scanner.stopScan(callback) } }
    }

    private fun parse(result: ScanResult): PeerAdvert? {
        val bytes = result.scanRecord?.getServiceData(ParcelUuid(SERVICE)) ?: return null
        if (bytes.size < 10 || bytes[0] != VERSION) return null
        val b = ByteBuffer.wrap(bytes)
        b.get()
        val id = b.getInt()
        if (id == peerId) return null
        val tag = b.getInt()
        val confidence = (b.get().toInt() and 0xff).coerceAtMost(100) / 100.0
        return PeerAdvert(id, tag, confidence, now())
    }

    companion object {
        /** Eigene Kennung des Dienstes, zufällig erzeugt. Gehört niemandem, nicht einmal der Bahn. */
        val SERVICE: java.util.UUID = java.util.UUID.fromString("5863d291-eae7-4edc-9f10-5a3f053e8b11")
        private const val VERSION: Byte = 1

        /** Laufzeitrechte für Bluetooth: ab Android 12 eigene, davor reicht der Standort, den der Autopilot schon hat. */
        fun permissions(): List<String> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            listOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_ADVERTISE)
        } else {
            listOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }
    }
}
