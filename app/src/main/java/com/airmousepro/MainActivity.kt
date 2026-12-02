package com.airmousepro

import android.Manifest
import android.app.Activity
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHidDevice
import android.bluetooth.BluetoothHidDeviceAppSdpSettings
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.ArrayAdapter
import android.widget.TextView
import android.widget.Toast
import java.util.concurrent.Executor

class MainActivity : Activity() {
    private var adapter: BluetoothAdapter? = null
    private var hid: BluetoothHidDevice? = null
    private var connected: BluetoothDevice? = null
    private lateinit var status: TextView
    private lateinit var devices: Spinner
    private lateinit var pad: TouchPad
    private var sensitivity = 1.6f
    private val mainExecutor = Executor { it.run() }

    private val descriptor = byteArrayOf(
        0x05,0x01,0x09,0x02,0xA1.toByte(),0x01,0x09,0x01,0xA1.toByte(),0x00,
        0x05,0x09,0x19,0x01,0x29,0x03,0x15,0x00,0x25,0x01,0x95.toByte(),0x03,0x75,0x01,0x81.toByte(),0x02,
        0x95.toByte(),0x01,0x75,0x05,0x81.toByte(),0x03,0x05,0x01,0x09,0x30,0x09,0x31,0x09,0x38,
        0x15,0x81.toByte(),0x25,0x7F,0x75,0x08,0x95.toByte(),0x03,0x81.toByte(),0x06,0xC0.toByte(),0xC0.toByte()
    )

    private val hidCallback = object : BluetoothHidDevice.Callback() {
        override fun onAppStatusChanged(device: BluetoothDevice?, registered: Boolean) {
            runOnUiThread {
                status.text = if (registered) "جاهز — افتح البلوتوث في التابلت وابحث عن AirMouse Pro" else "لم يتم تفعيل ملف الماوس"
                if (registered) refreshDevices()
            }
        }
        override fun onConnectionStateChanged(device: BluetoothDevice?, state: Int) {
            runOnUiThread {
                if (state == BluetoothProfile.STATE_CONNECTED) {
                    connected = device
                    status.text = "متصل بالتابلت ✓"
                } else if (state == BluetoothProfile.STATE_DISCONNECTED) {
                    connected = null
                    status.text = "غير متصل — اقترن من إعدادات التابلت"
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        adapter = BluetoothAdapter.getDefaultAdapter()
        buildUi()
        if (adapter == null) status.text = "هذا الهاتف لا يحتوي على Bluetooth"
        else if (!hasBluetoothPermissions()) requestBluetoothPermissions()
        else initializeBluetooth()
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(22, 24, 22, 18)
            setBackgroundColor(Color.rgb(8, 13, 24))
        }
        fun label(value: String, size: Float = 15f): TextView = TextView(this).apply {
            text = value; textSize = size; setTextColor(Color.WHITE); gravity = Gravity.CENTER
        }
        root.addView(label("AirMouse Pro", 27f))
        root.addView(label("حوّل هاتفك إلى ماوس بلوتوث حقيقي", 14f))
        status = label("جارٍ تهيئة البلوتوث…")
        status.setPadding(4, 18, 4, 14)
        root.addView(status)
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        val discover = Button(this).apply { text = "إظهار للهاتف/التابلت"; setOnClickListener { makeDiscoverable() } }
        val refresh = Button(this).apply { text = "تحديث الأجهزة"; setOnClickListener { refreshDevices() } }
        row.addView(discover, LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(refresh, LinearLayout.LayoutParams(0, -2, 1f))
        root.addView(row)
        devices = Spinner(this)
        root.addView(devices)
        root.addView(Button(this).apply {
            text = "اتصال بالجهاز المحدد"
            setOnClickListener { connectSelected() }
        })
        root.addView(label("حساسية المؤشر", 14f))
        val seek = SeekBar(this).apply {
            max = 30; progress = 16
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) { sensitivity = (p.coerceAtLeast(2) / 10f) }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        }
        root.addView(seek)
        pad = TouchPad(this)
        root.addView(pad, LinearLayout.LayoutParams(-1, 0, 1f).apply { setMargins(0, 14, 0, 12) })
        val buttons = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        buttons.addView(Button(this).apply { text = "يسار"; setOnClickListener { click(1) } }, LinearLayout.LayoutParams(0, -2, 1f))
        buttons.addView(Button(this).apply { text = "يمين"; setOnClickListener { click(2) } }, LinearLayout.LayoutParams(0, -2, 1f))
        buttons.addView(Button(this).apply { text = "وسط"; setOnClickListener { click(4) } }, LinearLayout.LayoutParams(0, -2, 1f))
        root.addView(buttons)
        root.addView(label("المس للتحريك • اسحب بإصبعك • إصبعان للتمرير • اضغط للأيسر", 12f))
        setContentView(root)
    }

    private fun hasBluetoothPermissions(): Boolean {
        if (Build.VERSION.SDK_INT < 31) return true
        return checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED &&
            checkSelfPermission(Manifest.permission.BLUETOOTH_ADVERTISE) == PackageManager.PERMISSION_GRANTED
    }

    private fun requestBluetoothPermissions() {
        if (Build.VERSION.SDK_INT >= 31) requestPermissions(
            arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_ADVERTISE), 41
        )
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 41 && hasBluetoothPermissions()) initializeBluetooth()
        else status.text = "امنح صلاحيات البلوتوث حتى يعمل الماوس"
    }

    private fun initializeBluetooth() {
        val a = adapter ?: return
        if (!a.isEnabled) {
            startActivityForResult(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE), 42)
            return
        }
        try {
            a.getProfileProxy(this, object : BluetoothProfile.ServiceListener {
                override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
                    if (profile != BluetoothProfile.HID_DEVICE) return
                    hid = proxy as BluetoothHidDevice
                    val sdp = BluetoothHidDeviceAppSdpSettings(
                        "AirMouse Pro", "Bluetooth Mouse", "AirMouse Pro",
                        BluetoothHidDevice.SUBCLASS1_MOUSE, descriptor
                    )
                    val ok = hid?.registerApp(sdp, null, null, mainExecutor, hidCallback) ?: false
                    runOnUiThread { status.text = if (ok) "جارٍ تسجيل ماوس البلوتوث…" else "تعذّر تسجيل Bluetooth HID على هذا الهاتف" }
                }
                override fun onServiceDisconnected(profile: Int) { hid = null }
            }, BluetoothProfile.HID_DEVICE)
        } catch (e: SecurityException) {
            status.text = "صلاحية البلوتوث مرفوضة"
        } catch (e: Exception) {
            status.text = "الهاتف لا يوفّر خدمة Bluetooth HID Device"
        }
    }

    private fun makeDiscoverable() {
        try {
            startActivity(Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE).putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 300))
        } catch (_: Exception) { status.text = "تعذّر جعل الهاتف قابلاً للاكتشاف" }
    }

    private fun refreshDevices() {
        try {
            val bonded = adapter?.bondedDevices?.toList().orEmpty()
            val names = if (bonded.isEmpty()) listOf("لا توجد أجهزة مقترنة بعد") else bonded.map { "${it.name ?: "Bluetooth"} — ${it.address}" }
            devices.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, names)
        } catch (_: SecurityException) { status.text = "اسمح بالوصول إلى أجهزة البلوتوث" }
    }

    private fun connectSelected() {
        try {
            val list = adapter?.bondedDevices?.toList().orEmpty()
            val index = devices.selectedItemPosition
            if (index !in list.indices) { status.text = "اقرن الهاتف بالتابلت أولاً من إعدادات البلوتوث"; return }
            val target = list[index]
            val ok = hid?.connect(target) ?: false
            status.text = if (ok) "جارٍ الاتصال…" else "تعذّر الاتصال — تأكد من اقتران التابلت"
        } catch (_: SecurityException) { status.text = "صلاحية البلوتوث غير متاحة" }
    }

    private fun report(buttons: Int, dx: Int = 0, dy: Int = 0, wheel: Int = 0) {
        val device = connected ?: return
        val h = hid ?: return
        try {
            h.sendReport(device, 1, byteArrayOf(buttons.toByte(), dx.coerceIn(-127,127).toByte(), dy.coerceIn(-127,127).toByte(), wheel.coerceIn(-127,127).toByte()))
        } catch (_: Exception) { }
    }

    private fun click(button: Int) {
        report(button); pad.postDelayed({ report(0) }, 70)
    }

    private inner class TouchPad(ctx: Context) : View(ctx) {
        private val paint = Paint(3)
        private var lastX = 0f
        private var lastY = 0f
        private var downX = 0f
        private var downY = 0f
        private var moved = false
        private var pressed = false
        init { isFocusable = true }
        override fun onDraw(c: Canvas) {
            super.onDraw(c)
            paint.color = Color.rgb(20, 31, 49); paint.style = Paint.Style.FILL
            c.drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), 28f, 28f, paint)
            paint.color = Color.rgb(56, 189, 248); paint.style = Paint.Style.STROKE; paint.strokeWidth = 2f
            c.drawRoundRect(3f, 3f, width-3f, height-3f, 26f, 26f, paint)
            paint.style = Paint.Style.FILL; paint.textAlign = Paint.Align.CENTER; paint.textSize = 18f
            c.drawText("منطقة التحكم بالماوس", width/2f, height/2f, paint)
            paint.textSize = 12f
            c.drawText("حرك إصبعك هنا للتحكم بمؤشر التابلت", width/2f, height/2f+28f, paint)
        }
        override fun onTouchEvent(e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    lastX=e.x; lastY=e.y; downX=e.x; downY=e.y; moved=false; pressed=true; report(1); return true
                }
                MotionEvent.ACTION_POINTER_DOWN -> { moved=true; report(0); return true }
                MotionEvent.ACTION_MOVE -> {
                    if (e.pointerCount >= 2) {
                        val dy = (e.getY(0)-lastY).toInt()
                        report(0, 0, 0, (-dy * sensitivity / 5).toInt())
                        lastY=e.getY(0)
                    } else {
                        val dx=((e.x-lastX)*sensitivity).toInt()
                        val dy=((e.y-lastY)*sensitivity).toInt()
                        if (kotlin.math.abs(e.x-downX)+kotlin.math.abs(e.y-downY)>8) moved=true
                        report(if (pressed) 1 else 0, dx, dy)
                        lastX=e.x; lastY=e.y
                    }
                    return true
                }
                MotionEvent.ACTION_POINTER_UP -> { report(0); return true }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (!moved && e.actionMasked == MotionEvent.ACTION_UP) { report(1); postDelayed({ report(0) }, 60) }
                    else report(0)
                    pressed=false; performClick(); return true
                }
            }
            return true
        }
        override fun performClick(): Boolean { super.performClick(); return true }
    }

    override fun onDestroy() {
        try { hid?.unregisterApp() } catch (_: Exception) {}
        try { adapter?.closeProfileProxy(BluetoothProfile.HID_DEVICE, hid) } catch (_: Exception) {}
        super.onDestroy()
    }
}
